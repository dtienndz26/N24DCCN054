package com.courier.dao;

import com.courier.config.ConnectionFactory;
import com.courier.model.Shipment;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.List;

/** Explicit S01-only JDBC test. Every inserted shipment is rolled back, including on failure. */
public final class ShipmentTransactionSmoke {
    private static final String SERVER = "LAPTOP-ANHCCB9R";
    private static final String DATABASE = "CourierManagement_S01_Test_20261117_01";
    private static final int[] SEED_COUNTS = {1, 25, 10, 12, 3, 40, 22, 79, 10};
    private static final ShipmentDAO SHIPMENTS = new ShipmentDAO();
    private static int checks;

    private ShipmentTransactionSmoke() { }

    public static void main(String[] args) throws Exception {
        if (args.length != 0) throw new IllegalArgumentException("No command arguments are accepted.");
        int[] beforeCounts;
        List<Shipment> beforeShipments;
        int senderId;
        int serviceTypeId;
        BigDecimal shippingFee;
        try (Connection before = ConnectionFactory.getConnection()) {
            requireTarget(before);
            requireSchema(before);
            beforeCounts = counts(before);
            check(Arrays.equals(beforeCounts, SEED_COUNTS), "S01 test database is not at its seed baseline");
            beforeShipments = SHIPMENTS.findAll(before);
            check(beforeShipments.size() == beforeCounts[5], "Shipment baseline differs from row count");
            senderId = activeCustomerId(before);
            ServiceRate rate = activeService(before);
            serviceTypeId = rate.id();
            shippingFee = rate.baseFee();
        }

        int insertedId;
        String trackingCode;
        try (Connection writing = ConnectionFactory.getConnection()) {
            requireTarget(writing);
            writing.setAutoCommit(false);
            Throwable originalFailure = null;
            try {
                Shipment inserted = insertSample(writing, senderId, serviceTypeId, shippingFee);
                insertedId = inserted.shipmentId();
                trackingCode = inserted.trackingCode();
                check(insertedId > 0 && beforeShipments.stream()
                        .noneMatch(row -> row.shipmentId() == insertedId), "SQL Server did not generate a new ID");
                check(("VD" + insertedId).equals(trackingCode), "Computed tracking code is wrong");
                check(inserted.notes() == null, "SQL NULL notes was not mapped to null");
                check(SHIPMENTS.findById(writing, insertedId).orElseThrow().equals(inserted),
                        "Inserted row could not be read in its transaction");
                check(counts(writing)[5] == beforeCounts[5] + 1, "INSERT did not add one uncommitted row");
            } catch (Exception | Error failure) {
                originalFailure = failure;
                throw failure;
            } finally {
                try {
                    writing.rollback();
                } catch (SQLException rollbackFailure) {
                    if (originalFailure != null) originalFailure.addSuppressed(rollbackFailure);
                    else throw rollbackFailure;
                }
            }
        }

        // Open only after rollback; reading the uncommitted row from here could block.
        try (Connection after = ConnectionFactory.getConnection()) {
            requireTarget(after);
            check(SHIPMENTS.findById(after, insertedId).isEmpty(), "Inserted shipment survived rollback");
            check(Arrays.equals(counts(after), beforeCounts), "Table row counts changed after rollback");
            check(SHIPMENTS.findAll(after).equals(beforeShipments), "Seed shipments changed after rollback");
        }

        int failedId = -1;
        try (Connection failing = ConnectionFactory.getConnection()) {
            requireTarget(failing);
            failing.setAutoCommit(false);
            Throwable originalFailure = null;
            try {
                failedId = insertSample(failing, senderId, serviceTypeId, shippingFee).shipmentId();
                throw new IllegalStateException("INTENTIONAL_FAILURE_AFTER_INSERT");
            } catch (Exception | Error failure) {
                originalFailure = failure;
                throw failure;
            } finally {
                try {
                    failing.rollback();
                } catch (SQLException rollbackFailure) {
                    if (originalFailure != null) originalFailure.addSuppressed(rollbackFailure);
                    else throw rollbackFailure;
                }
            }
        } catch (IllegalStateException expected) {
            check("INTENTIONAL_FAILURE_AFTER_INSERT".equals(expected.getMessage()),
                    "Unexpected failure in rollback-on-exception check");
        }
        check(failedId > 0, "The exception test did not reach INSERT");
        try (Connection afterFailure = ConnectionFactory.getConnection()) {
            requireTarget(afterFailure);
            check(SHIPMENTS.findById(afterFailure, failedId).isEmpty(),
                    "Failed transaction left its shipment behind");
            check(Arrays.equals(counts(afterFailure), beforeCounts),
                    "Table counts changed after rollback-on-exception");
            check(SHIPMENTS.findAll(afterFailure).equals(beforeShipments),
                    "Seed shipments changed after rollback-on-exception");
        }
        System.out.println("S01 transaction JDBC PASS: " + checks + " checks; generated ID="
                + insertedId + ", tracking code=" + trackingCode
                + ", both rollback paths confirmed on new Connections");
    }

    private static Shipment insertSample(Connection conn, int senderId, int serviceTypeId,
                                         BigDecimal shippingFee) throws SQLException {
        return SHIPMENTS.insert(conn, senderId, "Người nhận kiểm thử S01", "0987000000",
                "Kho kiểm thử S01", "Địa chỉ kiểm thử S01", "Tài liệu kiểm thử",
                new BigDecimal("1.00"), serviceTypeId, shippingFee, BigDecimal.ZERO, null);
    }

    private static void requireTarget(Connection conn) throws SQLException {
        try (Statement statement = conn.createStatement();
             ResultSet result = statement.executeQuery("""
                     SELECT CONVERT(nvarchar(128), SERVERPROPERTY('ServerName')), DB_NAME()
                     """)) {
            check(result.next() && SERVER.equalsIgnoreCase(result.getString(1))
                    && DATABASE.equals(result.getString(2)), "Wrong server or database; no DML allowed");
        }
    }

    private static void requireSchema(Connection conn) throws SQLException {
        String sql = """
                SELECT COUNT(DISTINCT t.object_id), COUNT(c.column_id)
                FROM sys.tables t
                JOIN sys.schemas s ON s.schema_id = t.schema_id
                JOIN sys.columns c ON c.object_id = t.object_id
                WHERE s.name = 'dbo' AND t.name IN ('admins', 'customers', 'shippers',
                    'vehicles', 'service_types', 'shipments', 'assignments', 'tracking_logs', 'payments')
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            check(result.next() && result.getInt(1) == 9 && result.getInt(2) == 71,
                    "S01 test schema does not match 9 tables / 71 columns");
        }
    }

    private static int[] counts(Connection conn) throws SQLException {
        String sql = """
                SELECT (SELECT COUNT(*) FROM dbo.admins), (SELECT COUNT(*) FROM dbo.customers),
                    (SELECT COUNT(*) FROM dbo.shippers), (SELECT COUNT(*) FROM dbo.vehicles),
                    (SELECT COUNT(*) FROM dbo.service_types), (SELECT COUNT(*) FROM dbo.shipments),
                    (SELECT COUNT(*) FROM dbo.assignments), (SELECT COUNT(*) FROM dbo.tracking_logs),
                    (SELECT COUNT(*) FROM dbo.payments)
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            if (!result.next()) throw new SQLException("Cannot read S01 seed counts.", "HY000");
            int[] values = new int[9];
            for (int i = 0; i < values.length; i++) values[i] = result.getInt(i + 1);
            return values;
        }
    }

    private static int activeCustomerId(Connection conn) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement("""
                SELECT TOP (1) customer_id FROM dbo.customers WHERE is_active = 1 ORDER BY customer_id
                """); ResultSet result = statement.executeQuery()) {
            if (!result.next()) throw new SQLException("No active test customer.", "HY000");
            return result.getInt(1);
        }
    }

    private static ServiceRate activeService(Connection conn) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement("""
                SELECT TOP (1) service_type_id, base_fee
                FROM dbo.service_types WHERE is_active = 1 ORDER BY service_type_id
                """); ResultSet result = statement.executeQuery()) {
            if (!result.next()) throw new SQLException("No active test service.", "HY000");
            return new ServiceRate(result.getInt(1), result.getBigDecimal(2));
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }

    private record ServiceRate(int id, BigDecimal baseFee) { }
}
