package com.courier.dao;

import com.courier.model.Customer;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** B05 read example. Caller owns the connection and transaction. */
public final class CustomerDAO {
    public List<Customer> findAll(Connection conn) throws SQLException {
        String sql = """
                SELECT customer_id, name, phone, email, address, is_active, created_at
                FROM dbo.customers
                ORDER BY customer_id
                """;
        List<Customer> customers = new ArrayList<>();
        try (PreparedStatement statement = conn.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                customers.add(new Customer(result.getInt("customer_id"), result.getNString("name"),
                        result.getString("phone"), result.getString("email"), result.getNString("address"),
                        result.getBoolean("is_active"), result.getTimestamp("created_at").toLocalDateTime()));
            }
        } catch (SQLException e) {
            throw new SQLException("Cannot read the customer list from SQL Server.",
                    e.getSQLState(), e.getErrorCode(), e);
        }
        return customers;
    }

    /** The caller supplies a trimmed keyword; null/blank matches all, active=null includes both statuses. */
    public List<Customer> search(Connection conn, String keyword, Boolean active) throws SQLException {
        // Vietnamese_CI_AI ignores accents but keeps Đ distinct from D. Normalize both sides.
        String term = keyword == null ? "" : keyword;
        boolean hasKeyword = !term.isEmpty();
        String sql = """
                SELECT customer_id, name, phone, email, address, is_active, created_at
                FROM dbo.customers
                """ + (hasKeyword ? """
                WHERE (CHARINDEX(?, 'KH' + CONVERT(VARCHAR(11), customer_id)) > 0
                    OR CHARINDEX(?, phone) > 0
                    OR CHARINDEX(?, REPLACE(REPLACE(name, N'Đ', N'D'), N'đ', N'd')
                        COLLATE Vietnamese_CI_AI) > 0)
                """ : "") + (active == null ? "" : (hasKeyword ? " AND" : " WHERE") + " is_active = ?")
                + " ORDER BY customer_id";
        List<Customer> customers = new ArrayList<>();
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            int parameter = 1;
            if (hasKeyword) {
                statement.setString(parameter++, term);
                statement.setString(parameter++, term);
                statement.setNString(parameter++, normalizeD(term));
            }
            if (active != null) statement.setBoolean(parameter, active);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) customers.add(read(result));
            }
        } catch (SQLException e) {
            throw dbError("Cannot search customers in SQL Server.", e);
        }
        return customers;
    }

    public Optional<Customer> findById(Connection conn, int customerId) throws SQLException {
        return readById(conn, customerId, false);
    }

    /** Acquires an update lock held by the caller's transaction for expectedOriginal checks. */
    public Optional<Customer> lockById(Connection conn, int customerId) throws SQLException {
        return readById(conn, customerId, true);
    }

    private Optional<Customer> readById(Connection conn, int customerId, boolean lock) throws SQLException {
        String sql = """
                SELECT customer_id, name, phone, email, address, is_active, created_at
                FROM dbo.customers
                """ + (lock ? " WITH (UPDLOCK, HOLDLOCK)" : "") + " WHERE customer_id = ?";
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, customerId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(read(result)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw dbError("Cannot read the customer from SQL Server.", e);
        }
    }

    /** Lets SQL Server assign customer_id, is_active and created_at. */
    public Customer insert(Connection conn, String name, String phone, String email, String address)
            throws SQLException {
        String sql = """
                INSERT INTO dbo.customers (name, phone, email, address)
                OUTPUT INSERTED.customer_id, INSERTED.name, INSERTED.phone, INSERTED.email,
                    INSERTED.address, INSERTED.is_active, INSERTED.created_at
                VALUES (?, ?, ?, ?)
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setNString(1, name);
            statement.setString(2, phone);
            setEmail(statement, 3, email);
            statement.setNString(4, address);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) return read(result);
                throw new SQLException("Customer insert returned no row.", "HY000");
            }
        } catch (SQLException e) {
            throw dbError("Cannot create the customer in SQL Server.", e);
        }
    }

    public int updateProfile(Connection conn, int customerId, String name, String phone,
                             String email, String address) throws SQLException {
        String sql = """
                UPDATE dbo.customers
                SET name = ?, phone = ?, email = ?, address = ?
                WHERE customer_id = ?
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setNString(1, name);
            statement.setString(2, phone);
            setEmail(statement, 3, email);
            statement.setNString(4, address);
            statement.setInt(5, customerId);
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw dbError("Cannot update the customer in SQL Server.", e);
        }
    }

    public int setActive(Connection conn, int customerId, boolean active) throws SQLException {
        String sql = "UPDATE dbo.customers SET is_active = ? WHERE customer_id = ?";
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setBoolean(1, active);
            statement.setInt(2, customerId);
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw dbError("Cannot change the customer status in SQL Server.", e);
        }
    }

    private static void setEmail(PreparedStatement statement, int index, String email) throws SQLException {
        if (email == null) statement.setNull(index, Types.VARCHAR);
        else statement.setString(index, email);
    }

    private static String normalizeD(String keyword) {
        return keyword.replace('Đ', 'D').replace('đ', 'd');
    }

    private static Customer read(ResultSet result) throws SQLException {
        return new Customer(result.getInt("customer_id"), result.getNString("name"),
                result.getString("phone"), result.getString("email"), result.getNString("address"),
                result.getBoolean("is_active"), result.getTimestamp("created_at").toLocalDateTime());
    }

    private static SQLException dbError(String message, SQLException cause) {
        return new SQLException(message, cause.getSQLState(), cause.getErrorCode(), cause);
    }
}
