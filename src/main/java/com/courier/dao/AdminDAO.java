package com.courier.dao;

import com.courier.model.Admin;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

/** Reads application accounts. Caller owns the connection and transaction. */
public final class AdminDAO {
    /** Checks the current database state without loading password_hash. */
    public boolean isActiveById(Connection conn, int adminId) throws SQLException {
        String sql = "SELECT is_active FROM dbo.admins WHERE admin_id = ?";
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, adminId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() && result.getBoolean("is_active");
            }
        } catch (SQLException e) {
            throw new SQLException("Cannot read the admin status from SQL Server.",
                    e.getSQLState(), e.getErrorCode(), e);
        }
    }

    public Optional<Admin> findByUsername(Connection conn, String username) throws SQLException {
        String sql = """
                SELECT admin_id, username, password_hash, is_active
                FROM dbo.admins
                WHERE username = ?
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setString(1, username);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return Optional.of(new Admin(result.getInt("admin_id"), result.getString("username"),
                            result.getString("password_hash"), result.getBoolean("is_active")));
                }
                return Optional.empty();
            }
        } catch (SQLException e) {
            throw new SQLException("Cannot read the admin account from SQL Server.",
                    e.getSQLState(), e.getErrorCode(), e);
        }
    }
}
