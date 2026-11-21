package com.courier.dao;

import com.courier.model.ShipmentDetail.TrackingRow;
import com.courier.model.enums.ShipmentStatus;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** SQL writes for tracking history; the caller owns the connection and transaction. */
public final class TrackingLogDAO {
    public int countDeliveryFailures(Connection conn, int shipmentId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM dbo.tracking_logs WHERE shipment_id = ? "
                + "AND new_status = 'GIAO_THAT_BAI'";
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipmentId);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getInt(1);
            }
        }
    }

    public int latestId(Connection conn, int shipmentId) throws SQLException {
        String sql = "SELECT TOP (1) tracking_id FROM dbo.tracking_logs WHERE shipment_id = ? "
                + "ORDER BY changed_at DESC, tracking_id DESC";
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipmentId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getInt(1) : 0;
            }
        }
    }

    public void insertTransition(Connection conn, int shipmentId, ShipmentStatus oldStatus,
                                 ShipmentStatus newStatus, int adminId, String note) throws SQLException {
        if (conn.getAutoCommit()) throw new SQLException("Tracking transition requires a transaction.", "25000");
        String sql = """
                INSERT INTO dbo.tracking_logs (shipment_id, old_status, new_status, note, admin_id)
                VALUES (?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipmentId);
            statement.setString(2, oldStatus.name());
            statement.setString(3, newStatus.name());
            statement.setNString(4, note);
            statement.setInt(5, adminId);
            if (statement.executeUpdate() != 1) throw new SQLException("Tracking transition was not inserted.", "HY000");
        }
    }
    /** All events, including the initial NULL old status. */
    public List<TrackingRow> findByShipmentId(Connection conn, int shipmentId) throws SQLException {
        String sql = """
                SELECT tracking_id, old_status, new_status, note, changed_at, admin_id
                FROM dbo.tracking_logs WHERE shipment_id = ?
                ORDER BY changed_at, tracking_id
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipmentId);
            try (ResultSet result = statement.executeQuery()) {
                List<TrackingRow> rows = new ArrayList<>();
                while (result.next()) {
                    String old = result.getString("old_status");
                    rows.add(new TrackingRow(result.getInt("tracking_id"),
                            old == null ? null : ShipmentStatus.valueOf(old),
                            ShipmentStatus.valueOf(result.getString("new_status")),
                            result.getNString("note"),
                            result.getTimestamp("changed_at").toLocalDateTime(),
                            result.getInt("admin_id")));
                }
                return List.copyOf(rows);
            }
        } catch (SQLException e) {
            throw new SQLException("Cannot read shipment tracking history from SQL Server.",
                    e.getSQLState(), e.getErrorCode(), e);
        }
    }

    private static final String INSERT_INITIAL_SQL = """
            INSERT INTO dbo.tracking_logs
                (shipment_id, old_status, new_status, note, admin_id)
            VALUES (?, NULL, ?, ?, ?)
            """;

    /**
     * Appends the first status log for a newly created shipment. The database supplies changed_at.
     * This write must share the caller's transaction with the shipment insert.
     */
    public void insertInitial(Connection conn, int shipmentId, int adminId, String note)
            throws SQLException {
        Objects.requireNonNull(conn, "conn");
        if (conn.getAutoCommit()) {
            throw new SQLException("Initial tracking log requires a caller-owned transaction.", "25000");
        }

        try (PreparedStatement statement = conn.prepareStatement(INSERT_INITIAL_SQL)) {
            statement.setInt(1, shipmentId);
            statement.setString(2, ShipmentStatus.CHO_PHAN_CONG.name());
            if (note == null) {
                statement.setNull(3, Types.NVARCHAR);
            } else {
                statement.setNString(3, note);
            }
            statement.setInt(4, adminId);

            int affectedRows = statement.executeUpdate();
            if (affectedRows != 1) {
                throw new SQLException("Expected one initial tracking log row; got " + affectedRows + ".", "HY000");
            }
        } catch (SQLException e) {
            throw new SQLException("Cannot insert the initial tracking log in SQL Server.",
                    e.getSQLState(), e.getErrorCode(), e);
        }
    }
}
