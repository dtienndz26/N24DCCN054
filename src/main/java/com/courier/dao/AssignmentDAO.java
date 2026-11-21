package com.courier.dao;

import com.courier.model.enums.AssignmentEndReason;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * S05.2: Đọc lịch sử phân công của vận đơn.
 * Caller owns the Connection — không tự commit/rollback/close.
 */
public final class AssignmentDAO {

    public record ActiveAssignment(int assignmentId, int shipperId, int vehicleId) { }

    public int insertActive(Connection conn, int shipmentId, int shipperId, int vehicleId)
            throws SQLException {
        if (conn.getAutoCommit()) throw new SQLException("Assignment insert requires a transaction.", "25000");
        String sql = """
                INSERT INTO dbo.assignments (shipment_id, shipper_id, vehicle_id, status)
                OUTPUT INSERTED.assignment_id
                VALUES (?, ?, ?, 'ACTIVE')
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, shipmentId);
            ps.setInt(2, shipperId);
            ps.setInt(3, vehicleId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        }
        throw new SQLException("Assignment insert returned no ID.", "HY000");
    }

    public int closeUnassigned(Connection conn, int assignmentId) throws SQLException {
        if (conn.getAutoCommit()) throw new SQLException("Assignment close requires a transaction.", "25000");
        String sql = """
                UPDATE dbo.assignments SET status = 'CLOSED', end_reason = 'UNASSIGNED',
                    ended_at = SYSDATETIME()
                WHERE assignment_id = ? AND status = 'ACTIVE'
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, assignmentId);
            return ps.executeUpdate();
        }
    }

    /** Call only after the writer holds the shipper parent lock. */
    public int countActiveByShipper(Connection conn, int shipperId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM dbo.assignments WHERE shipper_id = ? AND status = 'ACTIVE'";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, shipperId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public int countActiveByShipment(Connection conn, int shipmentId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM dbo.assignments WHERE shipment_id = ? AND status = 'ACTIVE'";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, shipmentId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public Optional<ActiveAssignment> findActiveByShipmentId(Connection conn, int shipmentId)
            throws SQLException {
        return active(conn, shipmentId, false);
    }

    public Optional<ActiveAssignment> lockActiveByShipmentId(Connection conn, int shipmentId)
            throws SQLException {
        return active(conn, shipmentId, true);
    }

    private Optional<ActiveAssignment> active(Connection conn, int shipmentId, boolean lock)
            throws SQLException {
        String sql = "SELECT assignment_id, shipper_id, vehicle_id FROM dbo.assignments "
                + (lock ? "WITH (UPDLOCK, HOLDLOCK) " : "")
                + "WHERE shipment_id = ? AND status = 'ACTIVE'";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, shipmentId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(new ActiveAssignment(rs.getInt(1), rs.getInt(2), rs.getInt(3)))
                        : Optional.empty();
            }
        }
    }

    public int closeCanceled(Connection conn, int assignmentId) throws SQLException {
        if (conn.getAutoCommit()) throw new SQLException("Assignment close requires a transaction.", "25000");
        String sql = """
                UPDATE dbo.assignments SET status = 'CLOSED', end_reason = 'CANCELED',
                    ended_at = SYSDATETIME()
                WHERE assignment_id = ? AND status = 'ACTIVE'
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, assignmentId);
            return ps.executeUpdate();
        }
    }

    /** Complete the single ACTIVE assignment inside the caller's transaction. */
    public int complete(Connection conn, int assignmentId, AssignmentEndReason reason) throws SQLException {
        if (conn.getAutoCommit()) throw new SQLException("Assignment completion requires a transaction.", "25000");
        if (reason != AssignmentEndReason.DELIVERED && reason != AssignmentEndReason.RETURNED) {
            throw new SQLException("Invalid assignment completion reason.", "22023");
        }
        String sql = """
                UPDATE dbo.assignments SET status = 'COMPLETED', end_reason = ?,
                    ended_at = SYSDATETIME()
                WHERE assignment_id = ? AND status = 'ACTIVE'
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, reason.name());
            ps.setInt(2, assignmentId);
            return ps.executeUpdate();
        }
    }

    private static final String HISTORY_SQL = """
            SELECT
                a.assignment_id,
                a.shipper_id,
                s.name        AS shipper_name,
                a.vehicle_id,
                v.plate_number,
                a.assigned_at,
                a.ended_at,
                a.status      AS assignment_status,
                a.end_reason
            FROM dbo.assignments AS a
            JOIN dbo.shippers    AS s ON a.shipper_id = s.shipper_id
            JOIN dbo.vehicles    AS v ON a.vehicle_id = v.vehicle_id
            WHERE a.shipment_id = ?
            ORDER BY a.assigned_at ASC, a.assignment_id ASC
            """;

    /**
     * Trả toàn bộ lịch sử phân công của một vận đơn, kể cả ACTIVE/CLOSED/COMPLETED.
     * Xe lịch sử lấy từ assignments.vehicle_id — không dùng shippers.vehicle_id.
     *
     * @param conn       Connection của caller (không đóng bên trong)
     * @param shipmentId ID vận đơn cần truy vấn
     * @return           Danh sách lịch sử, rỗng nếu chưa có phân công
     * @throws SQLException nếu lỗi DB
     */
    public List<AssignmentHistoryRow> findHistoryByShipmentId(Connection conn, int shipmentId)
            throws SQLException {
        List<AssignmentHistoryRow> rows = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(HISTORY_SQL)) {
            ps.setInt(1, shipmentId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    var endedAtTs  = rs.getTimestamp("ended_at");
                    LocalDateTime endedAt = endedAtTs == null ? null : endedAtTs.toLocalDateTime();
                    rows.add(new AssignmentHistoryRow(
                        rs.getInt("assignment_id"),
                        rs.getInt("shipper_id"),
                        rs.getNString("shipper_name"),
                        rs.getInt("vehicle_id"),
                        rs.getString("plate_number"),
                        rs.getTimestamp("assigned_at").toLocalDateTime(),
                        endedAt,
                        rs.getString("assignment_status"),
                        rs.getString("end_reason")   // nullable
                    ));
                }
            }
        } catch (SQLException e) {
            throw new SQLException(
                "Cannot read assignment history from SQL Server.", e.getSQLState(), e.getErrorCode(), e);
        }
        return List.copyOf(rows);
    }

    /**
     * Dữ liệu một lần phân công — dùng chung với tab Phân công trong ShipmentDetailDialog.
     * endedAt và endReason có thể null (assignment đang ACTIVE).
     */
    public record AssignmentHistoryRow(
            int           assignmentId,
            int           shipperId,
            String        shipperName,
            int           vehicleId,
            String        plateNumber,
            LocalDateTime assignedAt,
            LocalDateTime endedAt,     // null nếu ACTIVE
            String        status,
            String        endReason    // null nếu ACTIVE
    ) {}
}
