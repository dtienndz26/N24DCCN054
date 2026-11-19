package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.ServiceTypeDAO;
import com.courier.dao.ShipmentDAO;
import com.courier.model.ServiceType;
import com.courier.model.Shipment;
import com.courier.model.enums.ServiceCode;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

/** Explicit S04 final checks on the owner-approved S01 test database only. */
public final class ShipmentFinalJdbcSmoke {
    private static final String SERVER = "LAPTOP-ANHCCB9R";
    private static final String DATABASE = "CourierManagement_S01_Test_20261117_01";
    private static final BigDecimal WEIGHT = new BigDecimal("2.00");
    private static final ShipmentDAO SHIPMENTS = new ShipmentDAO();
    private static final ServiceTypeDAO SERVICES = new ServiceTypeDAO();

    private ShipmentFinalJdbcSmoke() { }

    public static void main(String[] args) throws Exception {
        if (args.length != 1 || (!"--preflight".equals(args[0]) && !"--run".equals(args[0]))) {
            throw new IllegalArgumentException("Use --preflight or --run; no database name override is accepted.");
        }
        Baseline baseline;
        try (Connection conn = verifiedConnection()) {
            requireAdminAndForeignKey(conn);
            int customerId = activeCustomerId(conn);
            ServiceType rate = SERVICES.listAvailable(conn).stream()
                    .filter(service -> service.serviceCode() == ServiceCode.EXPRESS)
                    .findFirst().orElseThrow(() -> new IllegalStateException("No active EXPRESS service."));
            BigDecimal actualFee = ShipmentService.calculateFee(rate, WEIGHT).totalFee();
            if (actualFee.signum() <= 0) throw new AssertionError("Invalid actual fee.");
            Snapshot snapshot = snapshot(conn);
            requireVd44(snapshot);
            baseline = new Baseline(customerId, rate, actualFee, snapshot);
            System.out.println("GUARD PASS: server=" + SERVER + ", database=" + DATABASE
                    + ", shipments=" + snapshot.shipments().size()
                    + ", tracking_logs=" + snapshot.logs().size()
                    + ", VD44/tracking_id 80 present");
        }
        if ("--preflight".equals(args[0])) return;

        RollbackResult rollback = testRollback(baseline);
        PriceResult price = testPriceChanged(baseline);
        try (Connection conn = verifiedConnection()) {
            if (!snapshot(conn).equals(baseline.snapshot()) || !SERVICES.findById(conn,
                    baseline.rate().serviceTypeId()).orElseThrow().equals(baseline.rate())) {
                throw new AssertionError("Final audit differs from baseline; inspect the test database.");
            }
        }
        System.out.println("ROLLBACK PASS: inserted_id=" + rollback.shipmentId()
                + ", tracking SQLState=" + rollback.sqlState()
                + ", errorCode=" + rollback.errorCode()
                + ", rollback confirmed, no shipment/log remains");
        System.out.println("PRICE_CHANGED PASS: service=EXPRESS, weight=" + WEIGHT
                + ", expected=" + price.expected().toPlainString()
                + ", actual/new quote=" + price.actual().toPlainString()
                + ", no shipment/log created; rate unchanged");
        System.out.println("FINAL AUDIT PASS: VD44 and all baseline shipment/tracking rows unchanged");
    }

    private static RollbackResult testRollback(Baseline baseline) throws Exception {
        int insertedId = -1;
        SQLException trackingFailure = null;
        try (Connection conn = verifiedConnection()) {
            conn.setAutoCommit(false);
            Throwable original = null;
            try {
                Shipment inserted = SHIPMENTS.insert(conn, baseline.customerId(),
                        "Kiểm thử rollback S04", "0900000000", "Kho kiểm thử",
                        "Nhà kiểm thử", "Tài liệu kiểm thử", WEIGHT,
                        baseline.rate().serviceTypeId(), baseline.actualFee(), BigDecimal.ZERO, null);
                insertedId = inserted.shipmentId();
                if (insertedId <= 0 || !inserted.trackingCode().equals("VD" + insertedId)) {
                    throw new AssertionError("Shipment INSERT did not return a valid SQL Server ID/code.");
                }
                // Preflight confirms this Admin ID is absent and the FK is enabled/trusted.
                try {
                    new TrackingService().appendInitialLog(conn, insertedId, -1, null);
                    throw new AssertionError("Tracking INSERT unexpectedly accepted an absent Admin.");
                } catch (SQLException expected) {
                    if (expected.getErrorCode() != 547 || expected.getCause() == null) {
                        throw new AssertionError("Tracking failed for a reason other than the Admin FK.", expected);
                    }
                    trackingFailure = expected;
                }
            } catch (Exception | Error failure) {
                original = failure;
                throw failure;
            } finally {
                try { conn.rollback(); }
                catch (SQLException rollbackFailure) {
                    if (original != null) original.addSuppressed(rollbackFailure);
                    throw rollbackFailure;
                }
            }
        }
        if (insertedId <= 0 || trackingFailure == null) {
            throw new AssertionError("Rollback test did not reach the intended tracking failure.");
        }
        try (Connection after = verifiedConnection()) {
            if (SHIPMENTS.findById(after, insertedId).isPresent() || countLogs(after, insertedId) != 0
                    || !snapshot(after).equals(baseline.snapshot())) {
                throw new AssertionError("Rollback audit failed; inspect the test database.");
            }
        }
        return new RollbackResult(insertedId, trackingFailure.getSQLState(), trackingFailure.getErrorCode());
    }

    private static PriceResult testPriceChanged(Baseline baseline) throws Exception {
        BigDecimal oldPreview = baseline.actualFee().subtract(BigDecimal.ONE);
        ShipmentCreateCommand input = new ShipmentCreateCommand(baseline.customerId(),
                "Kiểm thử giá cũ S04", "0900000000", "Kho kiểm thử", "Nhà kiểm thử",
                "Tài liệu kiểm thử", WEIGHT, baseline.rate().serviceTypeId(), BigDecimal.ZERO, null);
        try {
            new ShipmentService(ShipmentFinalJdbcSmoke::verifiedConnection)
                    .create(input, oldPreview, new AdminSession(1, "s04-test"));
            throw new AssertionError("Service saved a shipment despite the stale preview.");
        } catch (ShipmentService.ShipmentException expected) {
            if (!ShipmentService.PRICE_CHANGED.equals(expected.getCode())
                    || expected.getNewQuote() == null
                    || expected.getNewQuote().totalFee().compareTo(baseline.actualFee()) != 0) {
                throw new AssertionError("Service did not return PRICE_CHANGED with the actual fee.", expected);
            }
        }
        try (Connection after = verifiedConnection()) {
            if (!snapshot(after).equals(baseline.snapshot()) || !SERVICES.findById(after,
                    baseline.rate().serviceTypeId()).orElseThrow().equals(baseline.rate())) {
                throw new AssertionError("PRICE_CHANGED changed shipment, tracking or rate data.");
            }
        }
        return new PriceResult(oldPreview, baseline.actualFee());
    }

    private static Connection verifiedConnection() throws SQLException {
        Connection conn = ConnectionFactory.getConnection();
        try (PreparedStatement statement = conn.prepareStatement("""
                SELECT CONVERT(nvarchar(128), SERVERPROPERTY('ServerName')), DB_NAME()
                """); ResultSet result = statement.executeQuery()) {
            String actualServer = result.next() ? result.getString(1) : null;
            String actualDatabase = actualServer == null ? null : result.getString(2);
            if (!SERVER.equalsIgnoreCase(actualServer) || !DATABASE.equals(actualDatabase)) {
                throw new SQLException("Wrong JDBC target: " + actualServer + "/" + actualDatabase
                        + "; no test DML allowed.", "HY000");
            }
            return conn;
        } catch (SQLException failure) {
            try { conn.close(); } catch (SQLException closeFailure) { failure.addSuppressed(closeFailure); }
            throw failure;
        }
    }

    private static void requireAdminAndForeignKey(Connection conn) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement("""
                SELECT admin_id FROM dbo.admins WHERE admin_id = 1 AND is_active = 1
                """); ResultSet result = statement.executeQuery()) {
            if (!result.next()) throw new SQLException("Admin 1 is not active; no test DML allowed.");
        }
        try (PreparedStatement statement = conn.prepareStatement("""
                SELECT admin_id FROM dbo.admins WHERE admin_id = -1
                """); ResultSet result = statement.executeQuery()) {
            if (result.next()) throw new SQLException("Failpoint Admin -1 exists; no test DML allowed.");
        }
        try (PreparedStatement statement = conn.prepareStatement("""
                SELECT is_disabled, is_not_trusted FROM sys.foreign_keys
                WHERE name = 'FK_tracking_logs_admin'
                    AND parent_object_id = OBJECT_ID('dbo.tracking_logs')
                """); ResultSet result = statement.executeQuery()) {
            if (!result.next() || result.getBoolean(1) || result.getBoolean(2)) {
                throw new SQLException("Tracking/Admin FK is not enabled and trusted; no test DML allowed.");
            }
        }
    }

    private static int activeCustomerId(Connection conn) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement("""
                SELECT TOP (1) customer_id FROM dbo.customers WHERE is_active = 1 ORDER BY customer_id
                """); ResultSet result = statement.executeQuery()) {
            if (!result.next()) throw new SQLException("No active customer; no test DML allowed.");
            return result.getInt(1);
        }
    }

    private static Snapshot snapshot(Connection conn) throws SQLException {
        List<Shipment> shipments = SHIPMENTS.findAll(conn);
        List<TrackingRow> logs = new ArrayList<>();
        try (PreparedStatement statement = conn.prepareStatement("""
                SELECT tracking_id, shipment_id, old_status, new_status, note, changed_at, admin_id
                FROM dbo.tracking_logs ORDER BY tracking_id
                """); ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                logs.add(new TrackingRow(result.getInt("tracking_id"), result.getInt("shipment_id"),
                        result.getString("old_status"), result.getString("new_status"),
                        result.getNString("note"), result.getTimestamp("changed_at"),
                        result.getInt("admin_id")));
            }
        }
        return new Snapshot(List.copyOf(shipments), List.copyOf(logs));
    }

    private static void requireVd44(Snapshot snapshot) {
        boolean shipmentPresent = snapshot.shipments().stream().anyMatch(row -> row.shipmentId() == 44
                && "VD44".equals(row.trackingCode()));
        boolean logPresent = snapshot.logs().stream().anyMatch(row -> row.trackingId() == 80
                && row.shipmentId() == 44 && row.oldStatus() == null
                && "CHO_PHAN_CONG".equals(row.newStatus()) && row.adminId() == 1);
        if (!shipmentPresent || !logPresent) {
            throw new IllegalStateException("VD44/tracking_id 80 baseline does not match; no test DML allowed.");
        }
    }

    private static int countLogs(Connection conn, int shipmentId) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement("""
                SELECT COUNT(*) FROM dbo.tracking_logs WHERE shipment_id = ?
                """)) {
            statement.setInt(1, shipmentId);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getInt(1);
            }
        }
    }

    private record Baseline(int customerId, ServiceType rate, BigDecimal actualFee, Snapshot snapshot) { }
    private record Snapshot(List<Shipment> shipments, List<TrackingRow> logs) { }
    private record TrackingRow(int trackingId, int shipmentId, String oldStatus,
                               String newStatus, String note, Timestamp changedAt, int adminId) { }
    private record RollbackResult(int shipmentId, String sqlState, int errorCode) { }
    private record PriceResult(BigDecimal expected, BigDecimal actual) { }
}
