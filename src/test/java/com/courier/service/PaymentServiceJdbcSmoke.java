package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.PaymentDAO;
import com.courier.dao.ServiceTypeDAO;
import com.courier.dao.ShipmentDAO;
import com.courier.model.ServiceType;
import com.courier.model.Shipment;
import com.courier.model.enums.PaymentMethodCode;
import com.courier.model.enums.ServiceCode;
import com.courier.model.enums.ShipmentStatus;
import com.courier.model.enums.TransactionType;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

/** Explicit P01 JDBC acceptance smoke. It writes only to the approved dedicated test database. */
public final class PaymentServiceJdbcSmoke {
    private static int checks;
    private static String server;
    private static String database;

    private PaymentServiceJdbcSmoke() { }

    public static void main(String[] args) throws Exception {
        if (args.length != 2 || args[0].isBlank()
                || !"CourierManagement_S01_Test_20261117_01".equals(args[1])
                || !args[0].equalsIgnoreCase(System.getenv("COURIER_APPROVED_SERVER"))
                || !args[1].equals(System.getenv("COURIER_APPROVED_DATABASE"))) {
            throw new IllegalArgumentException("Pass the locally adapted Plan test server/database and matching approval guards.");
        }
        server = args[0];
        database = args[1];

        int adminId;
        int customerId;
        ServiceType rate;
        try (Connection conn = verifiedConnection()) {
            adminId = firstId(conn, "SELECT TOP (1) admin_id FROM dbo.admins WHERE is_active=1 ORDER BY admin_id");
            customerId = firstId(conn, "SELECT TOP (1) customer_id FROM dbo.customers WHERE is_active=1 ORDER BY customer_id");
            rate = new ServiceTypeDAO().listAvailable(conn).stream()
                    .filter(item -> item.serviceCode() == ServiceCode.STANDARD).findFirst()
                    .orElseThrow(() -> new SQLException("Missing active STANDARD service in test fixture.", "HY000"));
            check(countByNote(conn, "P01_P02_TEST") == 0,
                    "No existing P01_P02_TEST fixture; refusing to reuse prior test data");
        }

        AdminSession session = new AdminSession(adminId, "p01-jdbc-smoke");
        ShipmentService shipmentService = new ShipmentService();
        PaymentService paymentService = new PaymentService();
        BigDecimal weight = new BigDecimal("2.00");
        BigDecimal fee = ShipmentService.calculateFee(rate, weight).totalFee();
        Shipment created = shipmentService.create(new ShipmentCreateCommand(customerId,
                "P01 test recipient", "0900000099", "P01 test pickup", "P01 test delivery",
                "P01_P02_TEST fixture", weight, rate.serviceTypeId(), new BigDecimal("12000"),
                "P01_P02_TEST"), fee, session);
        System.out.println("Created and retained P01 fixture VD" + created.shipmentId()
                + " on " + server + "/" + database);
        check(created.status() == ShipmentStatus.CHO_PHAN_CONG && created.shippingFee().compareTo(fee) == 0,
                "ShipmentService created fresh shipment with persisted fee");

        try {
            paymentService.recordShippingFee(new PaymentService.FeeReceiptCommand(created.shipmentId(),
                    PaymentMethodCode.CASH, null), session);
            throw new AssertionError("Expected P01 rejection at CHO_PHAN_CONG.");
        } catch (PaymentService.PaymentException expected) {
            check(PaymentService.VALIDATION_ERROR.equals(expected.getCode()),
                    "CHO_PHAN_CONG is rejected by real PaymentService");
        }
        try (Connection conn = verifiedConnection()) {
            check(paymentCount(conn, created.shipmentId(), TransactionType.SHIPPING_FEE) == 0,
                    "Rejected attempt did not insert a payment");
        }

        DispatchService dispatch = new DispatchService();
        DispatchService.DispatchShipment waiting = dispatch.listWaiting(session).stream()
                .filter(row -> row.shipment().shipmentId() == created.shipmentId()).findFirst()
                .orElseThrow(() -> new IllegalStateException("Fresh test shipment is not waiting for dispatch."));
        DispatchService.Candidate candidate = dispatch.findCandidates(created.shipmentId(), session).stream()
                .filter(DispatchService.Candidate::eligible).findFirst()
                .orElseThrow(() -> new IllegalStateException("No eligible seeded shipper; fixture remains CHO_PHAN_CONG."));
        DispatchService.AssignmentResult assignment = dispatch.assign(created.shipmentId(),
                candidate.shipper().getId(), waiting.stamp(), session);
        TrackingService tracking = new TrackingService();
        TrackingService.TrackingShipment dispatched = tracking.listShipments(session).stream()
                .filter(row -> row.shipment().shipmentId() == created.shipmentId()).findFirst()
                .orElseThrow(() -> new IllegalStateException("Fresh test shipment missing from tracking list."));
        TrackingService.StatusResult pickedUp = tracking.updateStatus(new TrackingService.StatusChangeCommand(
                created.shipmentId(), ShipmentStatus.DA_PHAN_CONG, dispatched.lastTrackingId(),
                assignment.assignmentId(), ShipmentStatus.DA_LAY_HANG, null), session);
        check(pickedUp.status() == ShipmentStatus.DA_LAY_HANG,
                "ShipmentService/DispatchService/TrackingService advanced fixture through supported APIs");
        int trackingCountBeforePayment;
        try (Connection conn = verifiedConnection()) {
            trackingCountBeforePayment = trackingCount(conn, created.shipmentId());
        }

        PaymentService.FeeReceiptResult saved = paymentService.recordShippingFee(
                new PaymentService.FeeReceiptCommand(created.shipmentId(), PaymentMethodCode.CASH, null), session);
        check(saved.shipmentId() == created.shipmentId(), "Service returned the created shipment ID");
        try {
            paymentService.recordShippingFee(new PaymentService.FeeReceiptCommand(created.shipmentId(),
                    PaymentMethodCode.CASH, null), session);
            throw new AssertionError("Expected duplicate P01 receipt rejection.");
        } catch (PaymentService.PaymentException expected) {
            check(PaymentService.ALREADY_RECORDED.equals(expected.getCode()),
                    "Duplicate receipt rejected by real PaymentService");
        }

        try (Connection conn = verifiedConnection()) {
            Shipment persisted = new ShipmentDAO().findById(conn, created.shipmentId()).orElseThrow();
            check(persisted.status() == ShipmentStatus.DA_LAY_HANG,
                    "Payment did not change shipment status");
            List<com.courier.model.ShipmentDetail.PaymentRow> history =
                    new PaymentDAO().findByShipmentId(conn, created.shipmentId());
            check(history.size() == 1 && history.getFirst().type() == TransactionType.SHIPPING_FEE
                            && history.getFirst().amount().compareTo(persisted.shippingFee()) == 0
                            && history.getFirst().method() == PaymentMethodCode.CASH
                            && history.getFirst().assignmentId() == null
                            && history.getFirst().adminId() == adminId,
                    "S05 payment history has the persisted fee, CASH, NULL assignment and correct Admin");
            check(paymentCount(conn, created.shipmentId(), TransactionType.SHIPPING_FEE) == 1,
                    "Exactly one SHIPPING_FEE exists for the fixture");
            check(assignmentCount(conn, created.shipmentId()) == 1
                            && activeAssignmentCount(conn, created.shipmentId(), assignment.assignmentId()) == 1,
                    "Payment did not modify the delivered/active assignment history");
            check(trackingCount(conn, created.shipmentId()) == trackingCountBeforePayment,
                    "Payment did not append or alter tracking history");
            check(paymentCount(conn, created.shipmentId(), TransactionType.COD_COLLECTED) == 0
                            && paymentCount(conn, created.shipmentId(), TransactionType.COD_REMITTED) == 0,
                    "Shipping fee did not create a COD transaction");
        }
        System.out.println("P01 JDBC PASS: " + checks + " checks; retained fixture VD" + created.shipmentId()
                + " at DA_LAY_HANG with one SHIPPING_FEE; no COD transaction created.");
    }

    private static Connection verifiedConnection() throws SQLException {
        Connection conn = ConnectionFactory.getConnection();
        try (PreparedStatement statement = conn.prepareStatement(
                "SELECT CONVERT(nvarchar(128), SERVERPROPERTY('ServerName')), DB_NAME()");
             ResultSet result = statement.executeQuery()) {
            if (!result.next() || !server.equalsIgnoreCase(result.getString(1))
                    || !database.equals(result.getString(2))) {
                throw new SQLException("Wrong SQL Server/database; P01 smoke stopped.", "HY000");
            }
            return conn;
        } catch (SQLException failure) {
            try { conn.close(); } catch (SQLException closeFailure) { failure.addSuppressed(closeFailure); }
            throw failure;
        }
    }

    private static int firstId(Connection conn, String sql) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement(sql); ResultSet result = statement.executeQuery()) {
            if (!result.next()) throw new SQLException("Missing active P01 test fixture row.", "HY000");
            return result.getInt(1);
        }
    }

    private static int countByNote(Connection conn, String note) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement(
                "SELECT COUNT(*) FROM dbo.shipments WHERE notes = ?")) {
            statement.setNString(1, note);
            try (ResultSet result = statement.executeQuery()) { result.next(); return result.getInt(1); }
        }
    }

    private static int paymentCount(Connection conn, int shipmentId, TransactionType type) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement(
                "SELECT COUNT(*) FROM dbo.payments WHERE shipment_id=? AND transaction_type=?")) {
            statement.setInt(1, shipmentId);
            statement.setString(2, type.name());
            try (ResultSet result = statement.executeQuery()) { result.next(); return result.getInt(1); }
        }
    }

    private static int assignmentCount(Connection conn, int shipmentId) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement(
                "SELECT COUNT(*) FROM dbo.assignments WHERE shipment_id=?")) {
            statement.setInt(1, shipmentId);
            try (ResultSet result = statement.executeQuery()) { result.next(); return result.getInt(1); }
        }
    }

    private static int activeAssignmentCount(Connection conn, int shipmentId, int assignmentId)
            throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement(
                "SELECT COUNT(*) FROM dbo.assignments WHERE shipment_id=? AND assignment_id=? AND status='ACTIVE'")) {
            statement.setInt(1, shipmentId);
            statement.setInt(2, assignmentId);
            try (ResultSet result = statement.executeQuery()) { result.next(); return result.getInt(1); }
        }
    }

    private static int trackingCount(Connection conn, int shipmentId) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement(
                "SELECT COUNT(*) FROM dbo.tracking_logs WHERE shipment_id=?")) {
            statement.setInt(1, shipmentId);
            try (ResultSet result = statement.executeQuery()) { result.next(); return result.getInt(1); }
        }
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
        checks++;
    }
}
