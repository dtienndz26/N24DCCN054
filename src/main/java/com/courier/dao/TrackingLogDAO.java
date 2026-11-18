package com.courier.dao;

import com.courier.model.enums.ShipmentStatus;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Objects;

/** SQL writes for tracking history; the caller owns the connection and transaction. */
public final class TrackingLogDAO {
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
