package com.courier.dao;

import com.courier.model.ShipmentDetail.PaymentRow;
import com.courier.model.enums.PaymentMethodCode;
import com.courier.model.enums.ShipmentStatus;
import com.courier.model.enums.TransactionType;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Payment queries and writes; the caller owns the Connection and its transaction. */
public final class PaymentDAO {
    public record ShippingFeeRow(int shipmentId, String trackingCode, String senderName,
                                 ShipmentStatus status, BigDecimal shippingFee,
                                 Integer paymentId, PaymentMethodCode method,
                                 String referenceCode, LocalDateTime recordedAt) {
        public boolean alreadyRecorded() { return paymentId != null; }
    }

    public record CodRow(int shipmentId, String trackingCode, ShipmentStatus status,
                         BigDecimal codAmount, int deliveredAssignmentCount,
                         Integer deliveredAssignmentId, String deliveredShipperName,
                         Integer paymentId, PaymentMethodCode method,
                         String referenceCode, LocalDateTime recordedAt) {
        public boolean alreadyCollected() { return paymentId != null; }
    }

    /** One row per shipment; only the SHIPPING_FEE payment is joined. */
    public List<ShippingFeeRow> listShippingFeeRows(Connection conn) throws SQLException {
        String sql = """
                SELECT s.shipment_id, s.tracking_code, c.name AS sender_name, s.status,
                       s.shipping_fee, p.payment_id, p.payment_method, p.reference_code, p.recorded_at
                FROM dbo.shipments AS s
                JOIN dbo.customers AS c ON c.customer_id = s.sender_customer_id
                LEFT JOIN dbo.payments AS p
                  ON p.shipment_id = s.shipment_id AND p.transaction_type = 'SHIPPING_FEE'
                ORDER BY s.created_at DESC, s.shipment_id DESC
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            List<ShippingFeeRow> rows = new ArrayList<>();
            while (result.next()) {
                int paymentId = result.getInt("payment_id");
                Integer existingId = result.wasNull() ? null : paymentId;
                String method = result.getString("payment_method");
                Timestamp recorded = result.getTimestamp("recorded_at");
                rows.add(new ShippingFeeRow(result.getInt("shipment_id"), result.getString("tracking_code"),
                        result.getNString("sender_name"), ShipmentStatus.valueOf(result.getString("status")),
                        result.getBigDecimal("shipping_fee"), existingId,
                        method == null ? null : PaymentMethodCode.valueOf(method),
                        result.getNString("reference_code"), recorded == null ? null : recorded.toLocalDateTime()));
            }
            return List.copyOf(rows);
        } catch (SQLException e) {
            throw new SQLException("Cannot read shipping fee rows from SQL Server.",
                    e.getSQLState(), e.getErrorCode(), e);
        }
    }

    /** One row per shipment; exposes a delivered assignment only when exactly one exists. */
    public List<CodRow> listCodRows(Connection conn) throws SQLException {
        String sql = """
                WITH delivered AS (
                    SELECT a.shipment_id, COUNT(*) AS delivered_count,
                           MIN(a.assignment_id) AS assignment_id, MIN(sp.name) AS shipper_name
                    FROM dbo.assignments AS a
                    JOIN dbo.shippers AS sp ON sp.shipper_id = a.shipper_id
                    WHERE a.status = 'COMPLETED' AND a.end_reason = 'DELIVERED'
                    GROUP BY a.shipment_id
                )
                SELECT s.shipment_id, s.tracking_code, s.status, s.cod_amount,
                       COALESCE(d.delivered_count, 0) AS delivered_count,
                       CASE WHEN d.delivered_count = 1 THEN d.assignment_id END AS delivered_assignment_id,
                       CASE WHEN d.delivered_count = 1 THEN d.shipper_name END AS delivered_shipper_name,
                       p.payment_id, p.payment_method, p.reference_code, p.recorded_at
                FROM dbo.shipments AS s
                LEFT JOIN delivered AS d ON d.shipment_id = s.shipment_id
                LEFT JOIN dbo.payments AS p
                  ON p.shipment_id = s.shipment_id AND p.transaction_type = 'COD_COLLECTED'
                ORDER BY s.created_at DESC, s.shipment_id DESC
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            List<CodRow> rows = new ArrayList<>();
            while (result.next()) {
                int deliveredId = result.getInt("delivered_assignment_id");
                Integer assignmentId = result.wasNull() ? null : deliveredId;
                int paymentId = result.getInt("payment_id");
                Integer existingPaymentId = result.wasNull() ? null : paymentId;
                String method = result.getString("payment_method");
                Timestamp recorded = result.getTimestamp("recorded_at");
                rows.add(new CodRow(result.getInt("shipment_id"), result.getString("tracking_code"),
                        ShipmentStatus.valueOf(result.getString("status")), result.getBigDecimal("cod_amount"),
                        result.getInt("delivered_count"), assignmentId,
                        result.getNString("delivered_shipper_name"), existingPaymentId,
                        method == null ? null : PaymentMethodCode.valueOf(method),
                        result.getNString("reference_code"), recorded == null ? null : recorded.toLocalDateTime()));
            }
            return List.copyOf(rows);
        } catch (SQLException e) {
            throw new SQLException("Cannot read COD collection rows from SQL Server.",
                    e.getSQLState(), e.getErrorCode(), e);
        }
    }

    public boolean existsByShipmentAndType(Connection conn, int shipmentId, TransactionType type)
            throws SQLException {
        String sql = "SELECT 1 FROM dbo.payments WITH (UPDLOCK, HOLDLOCK) "
                + "WHERE shipment_id = ? AND transaction_type = ?";
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipmentId);
            statement.setString(2, type.name());
            try (ResultSet result = statement.executeQuery()) { return result.next(); }
        }
    }

    public int insertShippingFee(Connection conn, int shipmentId, BigDecimal amount,
                                 PaymentMethodCode method, String referenceCode, int adminId)
            throws SQLException {
        if (conn.getAutoCommit()) throw new SQLException("Payment insert requires a transaction.", "25000");
        String sql = """
                INSERT INTO dbo.payments
                    (shipment_id, assignment_id, transaction_type, amount, payment_method, reference_code, admin_id)
                OUTPUT INSERTED.payment_id
                VALUES (?, NULL, 'SHIPPING_FEE', ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipmentId);
            statement.setBigDecimal(2, amount);
            statement.setString(3, method.name());
            if (referenceCode == null) statement.setNull(4, Types.NVARCHAR);
            else statement.setNString(4, referenceCode);
            statement.setInt(5, adminId);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) return result.getInt(1);
            }
        } catch (SQLException e) {
            throw new SQLException("Cannot record the shipping fee in SQL Server.",
                    e.getSQLState(), e.getErrorCode(), e);
        }
        throw new SQLException("Payment insert returned no ID.", "HY000");
    }

    public int insertCodCollected(Connection conn, int shipmentId, int assignmentId, BigDecimal amount,
                                  PaymentMethodCode method, String referenceCode, int adminId)
            throws SQLException {
        if (conn.getAutoCommit()) throw new SQLException("Payment insert requires a transaction.", "25000");
        String sql = """
                INSERT INTO dbo.payments
                    (shipment_id, assignment_id, transaction_type, amount, payment_method, reference_code, admin_id)
                OUTPUT INSERTED.payment_id
                VALUES (?, ?, 'COD_COLLECTED', ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipmentId);
            statement.setInt(2, assignmentId);
            statement.setBigDecimal(3, amount);
            statement.setString(4, method.name());
            if (referenceCode == null) statement.setNull(5, Types.NVARCHAR);
            else statement.setNString(5, referenceCode);
            statement.setInt(6, adminId);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) return result.getInt(1);
            }
        } catch (SQLException e) {
            throw new SQLException("Cannot record COD collection in SQL Server.",
                    e.getSQLState(), e.getErrorCode(), e);
        }
        throw new SQLException("Payment insert returned no ID.", "HY000");
    }

    public List<PaymentRow> findByShipmentId(Connection conn, int shipmentId) throws SQLException {
        String sql = """
                SELECT payment_id, transaction_type, amount, payment_method,
                       reference_code, recorded_at, assignment_id, admin_id
                FROM dbo.payments WHERE shipment_id = ?
                ORDER BY recorded_at, payment_id
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipmentId);
            try (ResultSet result = statement.executeQuery()) {
                List<PaymentRow> rows = new ArrayList<>();
                while (result.next()) {
                    int assignmentId = result.getInt("assignment_id");
                    Integer historicalAssignmentId = result.wasNull() ? null : assignmentId;
                    rows.add(new PaymentRow(result.getInt("payment_id"),
                            TransactionType.valueOf(result.getString("transaction_type")),
                            result.getBigDecimal("amount"),
                            PaymentMethodCode.valueOf(result.getString("payment_method")),
                            result.getNString("reference_code"),
                            result.getTimestamp("recorded_at").toLocalDateTime(),
                            historicalAssignmentId, result.getInt("admin_id")));
                }
                return List.copyOf(rows);
            }
        } catch (SQLException e) {
            throw new SQLException("Cannot read shipment payments from SQL Server.",
                    e.getSQLState(), e.getErrorCode(), e);
        }
    }
}
