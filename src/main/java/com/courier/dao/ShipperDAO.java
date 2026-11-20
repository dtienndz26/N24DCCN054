package com.courier.dao;

import com.courier.model.Shipper;
import com.courier.model.ShipperActiveShipment;
import com.courier.model.enums.ShipmentStatus;
import com.courier.model.enums.ShipperWorkStatus;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** SQL access for dbo.shippers. The caller owns the Connection and transaction. */
public final class ShipperDAO {

    /** Reads ACTIVE assignments only; the caller owns the Connection. */
    public List<ShipperActiveShipment> findActiveShipments(Connection conn, int shipperId)
            throws SQLException {
        String sql = """
                SELECT a.assignment_id, s.shipment_id, s.tracking_code, s.recipient_name,
                       s.delivery_address, s.weight_kg, s.status, a.vehicle_id, a.assigned_at
                FROM dbo.assignments a
                JOIN dbo.shipments s ON s.shipment_id = a.shipment_id
                WHERE a.shipper_id = ? AND a.status = 'ACTIVE'
                ORDER BY a.assigned_at, a.assignment_id
                """;
        List<ShipperActiveShipment> result = new ArrayList<>();
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipperId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    result.add(new ShipperActiveShipment(rs.getInt("assignment_id"),
                            rs.getInt("shipment_id"), rs.getString("tracking_code"),
                            rs.getNString("recipient_name"), rs.getNString("delivery_address"),
                            rs.getBigDecimal("weight_kg"), ShipmentStatus.valueOf(rs.getString("status")),
                            rs.getInt("vehicle_id"), rs.getTimestamp("assigned_at").toLocalDateTime()));
                }
            }
        } catch (SQLException e) {
            throw dbError("Không thể đọc danh sách đơn đang nhận từ SQL Server.", e);
        }
        return List.copyOf(result);
    }

    public List<Shipper> search(Connection conn, String keyword, ShipperWorkStatus status)
            throws SQLException {
        String term = keyword == null ? "" : keyword.trim();
        boolean hasTerm = !term.isEmpty();
        String sql = """
                SELECT s.shipper_id, s.name, s.phone, s.service_area, s.work_status,
                       s.max_active_shipments, s.vehicle_id,
                       (SELECT COUNT(*) FROM dbo.assignments a
                        WHERE a.shipper_id = s.shipper_id AND a.status = 'ACTIVE') AS active_count
                FROM dbo.shippers s
                """ + (hasTerm ? """
                WHERE (CHARINDEX(?, 'SP' + CONVERT(VARCHAR(11), s.shipper_id)) > 0
                    OR CHARINDEX(?, s.phone) > 0
                    OR CHARINDEX(?, REPLACE(REPLACE(s.name, N'Đ', N'D'), N'đ', N'd')
                        COLLATE Vietnamese_CI_AI) > 0)
                """ : "") + (status == null ? "" : (hasTerm ? " AND" : " WHERE") + " s.work_status = ?")
                + " ORDER BY s.shipper_id";

        List<Shipper> result = new ArrayList<>();
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            int index = 1;
            if (hasTerm) {
                statement.setString(index++, term.toUpperCase(java.util.Locale.ROOT));
                statement.setString(index++, term);
                statement.setString(index++, normalizeD(term));
            }
            if (status != null) statement.setString(index, status.name());
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) result.add(read(rs));
            }
        } catch (SQLException e) {
            throw dbError("Không thể tìm kiếm danh sách shipper trong SQL Server.", e);
        }
        return result;
    }

    public Optional<Shipper> findById(Connection conn, int shipperId) throws SQLException {
        return readById(conn, shipperId, false);
    }

    /** Locks the shipper row until the caller commits/rolls back. */
    public Optional<Shipper> lockById(Connection conn, int shipperId) throws SQLException {
        return readById(conn, shipperId, true);
    }

    /** Dispatch locks only the parent row here; it counts ACTIVE assignments after all parent locks. */
    public Optional<Shipper> lockDispatchProfileById(Connection conn, int shipperId) throws SQLException {
        String sql = """
                SELECT shipper_id, name, phone, service_area, work_status,
                       max_active_shipments, vehicle_id
                FROM dbo.shippers WITH (UPDLOCK, HOLDLOCK) WHERE shipper_id = ?
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipperId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                return Optional.of(new Shipper(rs.getInt("shipper_id"), rs.getNString("name"),
                        rs.getString("phone"), rs.getNString("service_area"),
                        ShipperWorkStatus.valueOf(rs.getString("work_status")),
                        rs.getInt("max_active_shipments"), nullableInt(rs, "vehicle_id"), 0));
            }
        } catch (SQLException e) {
            throw dbError("Không thể khóa hồ sơ shipper cho điều phối.", e);
        }
    }

    /** Locks only the shipper row, without reading assignments before their turn in the lock order. */
    public Optional<Integer> lockVehicleIdById(Connection conn, int shipperId) throws SQLException {
        String sql = "SELECT vehicle_id FROM dbo.shippers WITH (UPDLOCK, HOLDLOCK) WHERE shipper_id = ?";
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipperId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                int vehicleId = rs.getInt(1);
                return rs.wasNull() ? Optional.empty() : Optional.of(vehicleId);
            }
        }
    }

    private Optional<Shipper> readById(Connection conn, int shipperId, boolean lock)
            throws SQLException {
        String sql = """
                SELECT s.shipper_id, s.name, s.phone, s.service_area, s.work_status,
                       s.max_active_shipments, s.vehicle_id,
                       (SELECT COUNT(*) FROM dbo.assignments a
                        WHERE a.shipper_id = s.shipper_id AND a.status = 'ACTIVE') AS active_count
                FROM dbo.shippers s
                """ + (lock ? " WITH (UPDLOCK, HOLDLOCK)" : "") + " WHERE s.shipper_id = ?";
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipperId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(read(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw dbError("Không thể đọc hồ sơ shipper từ SQL Server.", e);
        }
    }

    public Shipper insert(Connection conn, String name, String phone, String serviceArea,
                          int maxActiveShipments) throws SQLException {
        String sql = """
                INSERT INTO dbo.shippers (name, phone, service_area, work_status, max_active_shipments)
                OUTPUT INSERTED.shipper_id, INSERTED.name, INSERTED.phone, INSERTED.service_area,
                       INSERTED.work_status, INSERTED.max_active_shipments, INSERTED.vehicle_id
                VALUES (?, ?, ?, 'ACTIVE', ?)
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setNString(1, name);
            statement.setString(2, phone);
            if (serviceArea == null) statement.setNull(3, java.sql.Types.NVARCHAR);
            else statement.setNString(3, serviceArea);
            statement.setInt(4, maxActiveShipments);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) throw new SQLException("INSERT shipper không trả về bản ghi.", "HY000");
                return new Shipper(rs.getInt("shipper_id"), rs.getNString("name"),
                        rs.getString("phone"), rs.getNString("service_area"),
                        ShipperWorkStatus.valueOf(rs.getString("work_status")),
                        rs.getInt("max_active_shipments"), nullableInt(rs, "vehicle_id"), 0);
            }
        } catch (SQLException e) {
            throw dbError("Không thể thêm shipper vào SQL Server.", e);
        }
    }

    public int updateProfile(Connection conn, int shipperId, String name, String phone,
                             String serviceArea, int maxActiveShipments) throws SQLException {
        String sql = """
                UPDATE dbo.shippers
                SET name = ?, phone = ?, service_area = ?, max_active_shipments = ?
                WHERE shipper_id = ?
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setNString(1, name);
            statement.setString(2, phone);
            if (serviceArea == null) statement.setNull(3, java.sql.Types.NVARCHAR);
            else statement.setNString(3, serviceArea);
            statement.setInt(4, maxActiveShipments);
            statement.setInt(5, shipperId);
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw dbError("Không thể cập nhật hồ sơ shipper trong SQL Server.", e);
        }
    }

    public int setWorkStatus(Connection conn, int shipperId, ShipperWorkStatus status)
            throws SQLException {
        String sql = "UPDATE dbo.shippers SET work_status = ? WHERE shipper_id = ?";
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setString(1, status.name());
            statement.setInt(2, shipperId);
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw dbError("Không thể thay đổi trạng thái shipper trong SQL Server.", e);
        }
    }

    /** C05 changes only the current link; historical assignment vehicles are never updated. */
    public int setCurrentVehicle(Connection conn, int shipperId, Integer vehicleId) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement(
                "UPDATE dbo.shippers SET vehicle_id = ? WHERE shipper_id = ?")) {
            if (vehicleId == null) statement.setNull(1, java.sql.Types.INTEGER);
            else statement.setInt(1, vehicleId);
            statement.setInt(2, shipperId);
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw dbError("Không thể cập nhật phương tiện hiện tại của Shipper.", e);
        }
    }

    private static Shipper read(ResultSet rs) throws SQLException {
        return new Shipper(rs.getInt("shipper_id"), rs.getNString("name"), rs.getString("phone"),
                rs.getNString("service_area"), ShipperWorkStatus.valueOf(rs.getString("work_status")),
                rs.getInt("max_active_shipments"), nullableInt(rs, "vehicle_id"),
                rs.getInt("active_count"));
    }

    private static Integer nullableInt(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }

    private static String normalizeD(String value) {
        return value.replace('Đ', 'D').replace('đ', 'd');
    }

    private static SQLException dbError(String message, SQLException cause) {
        return new SQLException(message, cause.getSQLState(), cause.getErrorCode(), cause);
    }
}
