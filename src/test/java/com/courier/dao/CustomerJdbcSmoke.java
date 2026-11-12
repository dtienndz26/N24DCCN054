package com.courier.dao;

import com.courier.config.ConnectionFactory;
import com.courier.model.Customer;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** Manual integration smoke: requires a B04 database; never runs during Maven verify. */
public final class CustomerJdbcSmoke {
    public static void main(String[] args) {
        if (args.length != 1) {
            System.err.println("Usage: CustomerJdbcSmoke <expected-B04-database>");
            System.exit(2);
        }
        try {
            run(args[0]);
        } catch (SQLException e) {
            System.err.printf("B05 FAIL: %s SQLState=%s errorCode=%d%n",
                    e.getMessage(), e.getSQLState(), e.getErrorCode());
            System.exit(1);
        } catch (IllegalStateException e) {
            System.err.println("B05 FAIL: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void run(String expectedDatabase) throws SQLException {
        Connection conn = ConnectionFactory.getConnection();
        try (conn) {
            check(expectedDatabase.equals(conn.getCatalog()), "Unexpected target database; no customer query executed.");
            System.out.println("Database: " + conn.getCatalog());
            System.out.println("Driver: " + conn.getMetaData().getDriverName() + " " + conn.getMetaData().getDriverVersion());
            boolean autoCommit = conn.getAutoCommit();
            List<Customer> customers = new CustomerDAO().findAll(conn);
            check(!conn.isClosed() && conn.getAutoCommit() == autoCommit, "DAO changed caller connection ownership/state.");
            check(customers.size() == 5, "Expected exactly five B04 customers.");
            String[] names = {"Nguyễn Văn An", "Trần Thị Bích", "Lê Minh Đức", "Phạm Ngọc Hà", "Đặng Thu Thảo"};
            String[] addresses = {"12 Nguyễn Đình Chiểu, TP. Hồ Chí Minh", "85 Lê Văn Sỹ, TP. Hồ Chí Minh",
                    "27 Võ Văn Ngân, TP. Hồ Chí Minh", "46 Nguyễn Văn Cừ, TP. Hồ Chí Minh", "109 Quang Trung, TP. Hồ Chí Minh"};
            String[] emails = {"an.nguyen@example.com", null, "duc.le@example.com", "ha.pham@example.com", null};
            for (int i = 0; i < customers.size(); i++) {
                Customer customer = customers.get(i);
                check(customer.getCustomerId() > 0, "Missing database ID.");
                check(names[i].equals(customer.getName()) && addresses[i].equals(customer.getAddress()), "Unicode differs from B04.");
                check(("090100000" + (i + 1)).equals(customer.getPhone()), "Phone mapping differs.");
                check(java.util.Objects.equals(emails[i], customer.getEmail()), "Email/NULL mapping differs.");
                check(customer.isActive() == (i < 4), "Inactive customer missing or mapped incorrectly.");
                check(customer.getCreatedAt() != null && customer.getCreatedAt().getNano() == 0, "DATETIME2(0) mapping differs.");
                System.out.printf("id=%d | %s | email=%s | active=%s | createdAt=%s%n",
                        customer.getCustomerId(), customer.getName(), customer.getEmail(), customer.isActive(), customer.getCreatedAt());
            }
            check(new CustomerDAO().findAll(conn).size() == 5, "Connection unusable after DAO read.");
        }
        check(conn.isClosed(), "Caller connection was not closed.");
        try {
            new CustomerDAO().findAll(conn);
            throw new IllegalStateException("DAO swallowed closed-connection failure.");
        } catch (SQLException expected) {
            check(expected.getCause() instanceof SQLException, "Original DAO cause lost.");
        }
        System.out.println("B05 PASS: five real rows; Unicode/NULL/inactive/timestamps correct; connection closed; DAO error propagated.");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
