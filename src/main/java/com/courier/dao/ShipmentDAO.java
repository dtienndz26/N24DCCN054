package com.courier.dao;

import com.courier.model.Shipment;
import com.courier.model.enums.ShipmentStatus;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** SQL for shipments only. The caller owns the Connection and any write transaction. */
public final class ShipmentDAO {
    private static final String COLUMNS = "shipment_id, tracking_code, sender_customer_id, "
            + "recipient_name, recipient_phone, pickup_address, delivery_address, goods_description, "
            + "weight_kg, service_type_id, shipping_fee, cod_amount, status, notes, created_at";

    public List<Shipment> findAll(Connection conn) throws SQLException {
        return search(conn, null, null, null, null, null, null);
    }

    /** Exact ID/code, recipient substring, status and inclusive creation dates. */
    public List<Shipment> search(Connection conn, Integer shipmentId, String trackingCode,
                                 String recipientName, ShipmentStatus status,
                                 LocalDate fromDate, LocalDate toDate) throws SQLException {
        StringBuilder sql = new StringBuilder("SELECT ").append(COLUMNS).append(" FROM dbo.shipments WHERE 1=1");
        if (shipmentId != null) sql.append(" AND shipment_id = ?");
        if (trackingCode != null) sql.append(" AND tracking_code = ?");
        if (recipientName != null) sql.append(" AND CHARINDEX(?, ")
                .append("REPLACE(REPLACE(recipient_name, N'Đ', N'D'), N'đ', N'd') ")
                .append("COLLATE Vietnamese_CI_AI) > 0");
        if (status != null) sql.append(" AND status = ?");
        if (fromDate != null) sql.append(" AND created_at >= ?");
        // DATETIME2 cannot represent the day after 9999-12-31; no upper bound is needed then.
        boolean hasUpperBound = toDate != null && !toDate.equals(LocalDate.of(9999, 12, 31));
        if (hasUpperBound) sql.append(" AND created_at < ?");
        sql.append(" ORDER BY created_at DESC, shipment_id DESC");

        try (PreparedStatement statement = conn.prepareStatement(sql.toString())) {
            int parameter = 1;
            if (shipmentId != null) statement.setInt(parameter++, shipmentId);
            if (trackingCode != null) statement.setString(parameter++, trackingCode);
            if (recipientName != null) statement.setNString(parameter++, normalizeD(recipientName));
            if (status != null) statement.setString(parameter++, status.name());
            if (fromDate != null) statement.setTimestamp(parameter++, Timestamp.valueOf(fromDate.atStartOfDay()));
            if (hasUpperBound) statement.setTimestamp(parameter, Timestamp.valueOf(toDate.plusDays(1).atStartOfDay()));
            try (ResultSet result = statement.executeQuery()) {
                List<Shipment> shipments = new ArrayList<>();
                while (result.next()) shipments.add(read(result));
                return List.copyOf(shipments);
            }
        } catch (SQLException e) {
            throw dbError("Cannot search shipments in SQL Server.", e);
        }
    }

    public Optional<Shipment> findById(Connection conn, int shipmentId) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM dbo.shipments WHERE shipment_id = ?";
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipmentId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(read(result)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw dbError("Cannot read the shipment from SQL Server.", e);
        }
    }

    public Optional<Shipment> lockById(Connection conn, int shipmentId) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM dbo.shipments WITH (UPDLOCK, HOLDLOCK) WHERE shipment_id = ?";
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipmentId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(read(result)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw dbError("Cannot lock the shipment in SQL Server.", e);
        }
    }

    public int updateEditableFields(Connection conn, Shipment updated) throws SQLException {
        if (conn.getAutoCommit()) throw new SQLException("Shipment update requires a transaction.", "25000");
        String sql = """
                UPDATE dbo.shipments SET recipient_name = ?, recipient_phone = ?, pickup_address = ?,
                    delivery_address = ?, goods_description = ?, weight_kg = ?, service_type_id = ?,
                    shipping_fee = ?, cod_amount = ?, notes = ?
                WHERE shipment_id = ? AND status = 'CHO_PHAN_CONG'
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setNString(1, updated.recipientName());
            statement.setString(2, updated.recipientPhone());
            statement.setNString(3, updated.pickupAddress());
            statement.setNString(4, updated.deliveryAddress());
            statement.setNString(5, updated.goodsDescription());
            statement.setBigDecimal(6, updated.weightKg());
            statement.setInt(7, updated.serviceTypeId());
            statement.setBigDecimal(8, updated.shippingFee());
            statement.setBigDecimal(9, updated.codAmount());
            if (updated.notes() == null) statement.setNull(10, Types.NVARCHAR);
            else statement.setNString(10, updated.notes());
            statement.setInt(11, updated.shipmentId());
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw dbError("Cannot update the shipment in SQL Server.", e);
        }
    }

    public int updateStatusIfExpected(Connection conn, int shipmentId, ShipmentStatus expected,
                                      ShipmentStatus next) throws SQLException {
        if (conn.getAutoCommit()) throw new SQLException("Shipment status update requires a transaction.", "25000");
        String sql = "UPDATE dbo.shipments SET status = ? WHERE shipment_id = ? AND status = ?";
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setString(1, next.name());
            statement.setInt(2, shipmentId);
            statement.setString(3, expected.name());
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw dbError("Cannot update shipment status in SQL Server.", e);
        }
    }

    /**
     * S04 will call this inside its transaction, then add the initial tracking log before commit.
     * This DAO deliberately does not expose a standalone create operation through ShipmentService.
     */
    public Shipment insert(Connection conn, int senderCustomerId, String recipientName,
                           String recipientPhone, String pickupAddress, String deliveryAddress,
                           String goodsDescription, BigDecimal weightKg, int serviceTypeId,
                           BigDecimal shippingFee, BigDecimal codAmount, String notes) throws SQLException {
        if (conn.getAutoCommit()) {
            throw new SQLException("Shipment insert requires a caller-owned transaction.", "25000");
        }
        String sql = """
                INSERT INTO dbo.shipments (sender_customer_id, recipient_name, recipient_phone,
                    pickup_address, delivery_address, goods_description, weight_kg,
                    service_type_id, shipping_fee, cod_amount, notes)
                OUTPUT INSERTED.shipment_id
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        int shipmentId;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, senderCustomerId);
            statement.setNString(2, recipientName);
            statement.setString(3, recipientPhone);
            statement.setNString(4, pickupAddress);
            statement.setNString(5, deliveryAddress);
            statement.setNString(6, goodsDescription);
            statement.setBigDecimal(7, weightKg);
            statement.setInt(8, serviceTypeId);
            statement.setBigDecimal(9, shippingFee);
            statement.setBigDecimal(10, codAmount);
            if (notes == null) statement.setNull(11, Types.NVARCHAR);
            else statement.setNString(11, notes);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) throw new SQLException("Shipment insert returned no ID.", "HY000");
                shipmentId = result.getInt(1);
            }
        } catch (SQLException e) {
            throw dbError("Cannot insert the shipment in SQL Server.", e);
        }
        return findById(conn, shipmentId)
                .orElseThrow(() -> new SQLException("Inserted shipment is missing.", "HY000"));
    }

    private static Shipment read(ResultSet result) throws SQLException {
        return new Shipment(result.getInt("shipment_id"), result.getString("tracking_code"),
                result.getInt("sender_customer_id"), result.getNString("recipient_name"),
                result.getString("recipient_phone"), result.getNString("pickup_address"),
                result.getNString("delivery_address"), result.getNString("goods_description"),
                result.getBigDecimal("weight_kg"), result.getInt("service_type_id"),
                result.getBigDecimal("shipping_fee"), result.getBigDecimal("cod_amount"),
                ShipmentStatus.valueOf(result.getString("status")), result.getNString("notes"),
                result.getTimestamp("created_at").toLocalDateTime());
    }

    private static String normalizeD(String text) {
        return text.replace('Đ', 'D').replace('đ', 'd');
    }

    private static SQLException dbError(String message, SQLException cause) {
        return new SQLException(message, cause.getSQLState(), cause.getErrorCode(), cause);
    }
}
