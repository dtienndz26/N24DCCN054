package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.ServiceTypeDAO;
import com.courier.dao.ShipmentDAO;
import com.courier.model.ServiceType;
import com.courier.model.Shipment;
import com.courier.model.enums.ServiceCode;
import com.courier.model.enums.ShipmentStatus;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Explicit S04-only JDBC smoke. Never invoked by Maven Verify. It retains successful test rows. */
public final class ShipmentCreateJdbcSmoke {
    private static String server;
    private static String database;
    private static int checks;

    private ShipmentCreateJdbcSmoke() { }

    public static void main(String[] args) throws Exception {
        if (args.length != 2 || !args[1].startsWith("CourierManagement_S04_Test_")
                || !args[0].equalsIgnoreCase(System.getenv("COURIER_APPROVED_SERVER"))
                || !args[1].equals(System.getenv("COURIER_APPROVED_DATABASE"))) {
            throw new IllegalArgumentException("Pass the approved S04 test server/database and matching environment guards.");
        }
        server = args[0];
        database = args[1];
        int adminId;
        int customerId;
        List<ServiceType> rates;
        int beforeShipments;
        int beforeLogs;
        try (Connection conn = verifiedConnection()) {
            adminId = activeId(conn, "dbo.admins", "admin_id");
            customerId = activeId(conn, "dbo.customers", "customer_id");
            rates = new ServiceTypeDAO().listAvailable(conn);
            for (ServiceCode code : ServiceCode.values()) {
                check(rates.stream().anyMatch(item -> item.serviceCode() == code),
                        "Missing active S04 rate: " + code);
            }
            beforeShipments = count(conn, "dbo.shipments");
            beforeLogs = count(conn, "dbo.tracking_logs");
        }
        AdminSession session = new AdminSession(adminId, "s04-test");
        ShipmentService service = new ShipmentService(ShipmentCreateJdbcSmoke::verifiedConnection);
        List<Integer> createdIds = new ArrayList<>();
        for (ServiceCode code : ServiceCode.values()) {
            ServiceType rate = rates.stream().filter(item -> item.serviceCode() == code)
                    .findFirst().orElseThrow();
            ShipmentService.calculateFee(rate, new BigDecimal("2.00"));
        }
        for (ServiceCode code : ServiceCode.values()) {
            ServiceType rate = rates.stream().filter(item -> item.serviceCode() == code)
                    .findFirst().orElseThrow(() -> new IllegalStateException("Missing active rate: " + code));
            BigDecimal fee = ShipmentService.calculateFee(rate, new BigDecimal("2.00")).totalFee();
            Shipment created = service.create(command(customerId, rate.serviceTypeId(), code.name()), fee, session);
            createdIds.add(created.shipmentId());
            check(created.trackingCode().equals("VD" + created.shipmentId())
                    && created.shippingFee().compareTo(fee) == 0
                    && created.status() == ShipmentStatus.CHO_PHAN_CONG
                    && created.notes() == null && created.codAmount().signum() == 0,
                    "Created shipment fields and NULL notes");
            try (Connection conn = verifiedConnection()) {
                check(new ShipmentDAO().findById(conn, created.shipmentId()).orElseThrow().equals(created),
                        "Shipment persisted on a new connection");
                check(initialLogCount(conn, created.shipmentId(), adminId),
                        "Exactly one initial log with the creator Admin");
            }
        }
        try {
            service.create(command(customerId, rates.getFirst().serviceTypeId(), "PRICE_CHANGED"),
                    BigDecimal.ONE, session);
            throw new AssertionError("Expected PRICE_CHANGED");
        } catch (ShipmentService.ShipmentException expected) {
            check(ShipmentService.PRICE_CHANGED.equals(expected.getCode())
                    && expected.getNewQuote() != null, "Changed preview rejected before INSERT");
        }
        int rollbackId = rollbackFailedLog(customerId, rates.getFirst(), adminId);
        try (Connection conn = verifiedConnection()) {
            check(new ShipmentDAO().findById(conn, rollbackId).isEmpty(),
                    "Failed tracking INSERT rolled back shipment");
            check(count(conn, "dbo.shipments") == beforeShipments + 3
                    && count(conn, "dbo.tracking_logs") == beforeLogs + 3,
                    "Only three successful shipment/log pairs remain");
        }
        System.out.println("S04 JDBC PASS: " + checks + " checks on " + server + "/" + database
                + "; retained shipment IDs=" + createdIds);
    }

    private static int rollbackFailedLog(int customerId, ServiceType rate, int adminId) throws Exception {
        int insertedId = -1;
        try (Connection conn = verifiedConnection()) {
            conn.setAutoCommit(false);
            Throwable primary = null;
            try {
                BigDecimal fee = ShipmentService.calculateFee(rate, new BigDecimal("2.00")).totalFee();
                insertedId = new ShipmentDAO().insert(conn, customerId, "Kiểm thử rollback S04",
                        "0900000000", "Kho", "Nhà", "Tài liệu", new BigDecimal("2.00"),
                        rate.serviceTypeId(), fee, BigDecimal.ZERO, null).shipmentId();
                new TrackingService().appendInitialLog(conn, insertedId, Integer.MAX_VALUE, null);
                throw new AssertionError("Invalid Admin FK unexpectedly accepted");
            } catch (SQLException expected) {
                primary = expected;
                check(expected.getSQLState() != null, "Tracking failure retained SQL diagnostics");
            } catch (Exception | Error failure) {
                primary = failure;
                throw failure;
            } finally {
                try { conn.rollback(); }
                catch (SQLException rollbackFailure) {
                    if (primary != null) primary.addSuppressed(rollbackFailure);
                    throw rollbackFailure;
                }
            }
        }
        check(insertedId > 0, "Rollback test reached INSERT");
        return insertedId;
    }

    private static ShipmentCreateCommand command(int customerId, int serviceId, String label) {
        return new ShipmentCreateCommand(customerId, "Kiểm thử S04 " + label, "0900000000",
                "Kho kiểm thử", "Nhà kiểm thử", "Tài liệu", new BigDecimal("2.00"),
                serviceId, BigDecimal.ZERO, null);
    }

    private static Connection verifiedConnection() throws SQLException {
        Connection conn = ConnectionFactory.getConnection();
        try (PreparedStatement statement = conn.prepareStatement("""
                SELECT CONVERT(nvarchar(128), SERVERPROPERTY('ServerName')), DB_NAME()
                """); ResultSet result = statement.executeQuery()) {
            if (!result.next() || !server.equalsIgnoreCase(result.getString(1))
                    || !database.equals(result.getString(2))) {
                throw new SQLException("Wrong SQL Server/database; S04 smoke stopped before DML.", "HY000");
            }
            return conn;
        } catch (SQLException failure) {
            try { conn.close(); } catch (SQLException closeFailure) { failure.addSuppressed(closeFailure); }
            throw failure;
        }
    }

    private static int activeId(Connection conn, String table, String column) throws SQLException {
        // Both identifiers are fixed literals supplied by this test, never user input.
        try (PreparedStatement statement = conn.prepareStatement(
                "SELECT TOP (1) " + column + " FROM " + table + " WHERE is_active = 1 ORDER BY " + column);
             ResultSet result = statement.executeQuery()) {
            if (!result.next()) throw new SQLException("Missing active S04 fixture in " + table, "HY000");
            return result.getInt(1);
        }
    }

    private static boolean initialLogCount(Connection conn, int shipmentId, int adminId) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement("""
                SELECT COUNT(*), SUM(CASE WHEN old_status IS NULL
                    AND new_status = 'CHO_PHAN_CONG' AND admin_id = ? THEN 1 ELSE 0 END)
                FROM dbo.tracking_logs WHERE shipment_id = ?
                """)) {
            statement.setInt(1, adminId);
            statement.setInt(2, shipmentId);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getInt(1) == 1 && result.getInt(2) == 1;
            }
        }
    }

    private static int count(Connection conn, String table) throws SQLException {
        // Called only with the two fixed table names below.
        if (!table.equals("dbo.shipments") && !table.equals("dbo.tracking_logs"))
            throw new IllegalArgumentException("Unexpected table");
        try (PreparedStatement statement = conn.prepareStatement("SELECT COUNT(*) FROM " + table);
             ResultSet result = statement.executeQuery()) {
            result.next();
            return result.getInt(1);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
}
