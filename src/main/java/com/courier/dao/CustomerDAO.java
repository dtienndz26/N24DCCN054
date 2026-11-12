package com.courier.dao;

import com.courier.model.Customer;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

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
}
