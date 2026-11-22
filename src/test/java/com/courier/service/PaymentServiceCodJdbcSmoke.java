package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.AssignmentDAO;
import com.courier.dao.PaymentDAO;
import com.courier.dao.ShipmentDAO;
import com.courier.model.Shipment;
import com.courier.model.ShipmentDetail.PaymentRow;
import com.courier.model.enums.AssignmentEndReason;
import com.courier.model.enums.AssignmentStatus;
import com.courier.model.enums.PaymentMethodCode;
import com.courier.model.enums.ShipmentStatus;
import com.courier.model.enums.TransactionType;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

/** One-time P02 JDBC acceptance smoke; writes only to the approved Plan test fixture. */
public final class PaymentServiceCodJdbcSmoke {
    private static int checks;
    private static String server;
    private static String database;

    private PaymentServiceCodJdbcSmoke() { }

    public static void main(String[] args) throws Exception {
        if (args.length != 2 || args[0].isBlank()
                || !"CourierManagement_S01_Test_20261117_01".equals(args[1])
                || !args[0].equalsIgnoreCase(System.getenv("COURIER_APPROVED_SERVER"))
                || !args[1].equals(System.getenv("COURIER_APPROVED_DATABASE"))) {
            throw new IllegalArgumentException("Pass the locally adapted Plan test server/database and matching approval guards.");
        }
        server = args[0];
        database = args[1];

        int shipmentId;
        int adminId;
        try (Connection conn = verifiedConnection()) {
            shipmentId = uniqueFixtureShipment(conn);
            adminId = firstId(conn, "SELECT TOP (1) admin_id FROM dbo.admins WHERE is_active=1 ORDER BY admin_id");
            Shipment shipment = new ShipmentDAO().findById(conn, shipmentId).orElseThrow();
            check(shipment.status() == ShipmentStatus.DA_LAY_HANG,
                    "P01/P02 fixture is still at DA_LAY_HANG; refusing to reuse or advance a changed fixture");
            check(shipment.codAmount() != null && shipment.codAmount().signum() > 0,
                    "Fixture has a positive persisted COD amount");
            check(paymentCount(conn, shipmentId, TransactionType.SHIPPING_FEE) == 1,
                    "P01 has exactly one shipping fee payment");
            check(paymentCount(conn, shipmentId, TransactionType.COD_COLLECTED) == 0
                            && paymentCount(conn, shipmentId, TransactionType.COD_REMITTED) == 0,
                    "Fixture has no existing COD transaction");
        }

        AdminSession session = new AdminSession(adminId, "p02-cod-jdbc-smoke");
        TrackingService tracking = new TrackingService();
        PaymentService payments = new PaymentService();
        TrackingService.TrackingShipment before = trackingShipment(tracking, session, shipmentId);
        check(before.assignmentId() != null, "P01 fixture has an active assignment before delivery");

        expectRejected(() -> payments.recordCodCollection(new PaymentService.CodCollectionCommand(
                shipmentId, before.assignmentId(), PaymentMethodCode.CASH, null), session),
                PaymentService.VALIDATION_ERROR, "COD is rejected before DA_GIAO");
        try (Connection conn = verifiedConnection()) {
            check(paymentCount(conn, shipmentId, TransactionType.COD_COLLECTED) == 0,
                    "Rejected pre-delivery attempt inserted no COD payment");
        }

        TrackingService.StatusResult inTransit = tracking.updateStatus(new TrackingService.StatusChangeCommand(
                shipmentId, ShipmentStatus.DA_LAY_HANG, before.lastTrackingId(), before.assignmentId(),
                ShipmentStatus.DANG_GIAO, null), session);
        check(inTransit.status() == ShipmentStatus.DANG_GIAO, "Fixture moved to DANG_GIAO through TrackingService");
        TrackingService.TrackingShipment transit = trackingShipment(tracking, session, shipmentId);
        TrackingService.StatusResult delivered = tracking.updateStatus(new TrackingService.StatusChangeCommand(
                shipmentId, ShipmentStatus.DANG_GIAO, transit.lastTrackingId(), transit.assignmentId(),
                ShipmentStatus.DA_GIAO, null), session);
        check(delivered.status() == ShipmentStatus.DA_GIAO, "Fixture moved to DA_GIAO through TrackingService");

        PaymentService.CodRow codRow;
        AssignmentDAO.AssignmentHistoryRow deliveredAssignment;
        int trackingCountBeforePayment;
        try (Connection conn = verifiedConnection()) {
            List<AssignmentDAO.AssignmentHistoryRow> deliveredRows = new AssignmentDAO()
                    .findHistoryByShipmentId(conn, shipmentId).stream()
                    .filter(row -> AssignmentStatus.COMPLETED.name().equals(row.status())
                            && AssignmentEndReason.DELIVERED.name().equals(row.endReason()))
                    .toList();
            check(deliveredRows.size() == 1, "Fixture has exactly one COMPLETED/DELIVERED assignment");
            deliveredAssignment = deliveredRows.getFirst();
            PaymentDAO.CodRow dbRow = new PaymentDAO().listCodRows(conn).stream()
                    .filter(row -> row.shipmentId() == shipmentId).findFirst().orElseThrow();
            codRow = new PaymentService.CodRow(dbRow.shipmentId(), dbRow.trackingCode(), dbRow.status(),
                    dbRow.codAmount(), dbRow.deliveredAssignmentCount(), dbRow.deliveredAssignmentId(),
                    dbRow.deliveredShipperName(), dbRow.paymentId(), dbRow.method(), dbRow.referenceCode(),
                    dbRow.recordedAt());
            check(PaymentService.canRecordCod(codRow), "Delivered COD row is eligible");
            check(codRow.deliveredAssignmentId() == deliveredAssignment.assignmentId(),
                    "COD list identifies the delivered assignment, not the former active assignment");
            trackingCountBeforePayment = trackingCount(conn, shipmentId);
        }

        expectRejected(() -> payments.recordCodCollection(new PaymentService.CodCollectionCommand(
                shipmentId, deliveredAssignment.assignmentId() + 10_000, PaymentMethodCode.CASH, null), session),
                PaymentService.STALE_DATA, "Stale delivered-assignment snapshot is rejected");
        try (Connection conn = verifiedConnection()) {
            check(paymentCount(conn, shipmentId, TransactionType.COD_COLLECTED) == 0,
                    "Stale assignment attempt inserted no COD payment");
        }

        PaymentService.CodCollectionResult saved = payments.recordCodCollection(
                new PaymentService.CodCollectionCommand(shipmentId,
                        codRow.deliveredAssignmentId(), PaymentMethodCode.CASH, null), session);
        check(saved.shipmentId() == shipmentId && saved.assignmentId() == deliveredAssignment.assignmentId(),
                "Service saved COD for the expected shipment and delivered assignment");
        expectRejected(() -> payments.recordCodCollection(new PaymentService.CodCollectionCommand(
                shipmentId, deliveredAssignment.assignmentId(), PaymentMethodCode.CASH, null), session),
                PaymentService.ALREADY_RECORDED, "Duplicate COD receipt is rejected");

        try (Connection conn = verifiedConnection()) {
            Shipment persisted = new ShipmentDAO().findById(conn, shipmentId).orElseThrow();
            List<PaymentRow> history = new PaymentDAO().findByShipmentId(conn, shipmentId);
            PaymentRow codPayment = history.stream().filter(row -> row.type() == TransactionType.COD_COLLECTED)
                    .findFirst().orElseThrow();
            check(persisted.status() == ShipmentStatus.DA_GIAO, "COD collection did not change shipment status");
            check(codPayment.amount().compareTo(persisted.codAmount()) == 0,
                    "COD payment amount equals the persisted cod_amount");
            check(codPayment.assignmentId() != null
                            && codPayment.assignmentId() == deliveredAssignment.assignmentId(),
                    "COD payment points to the COMPLETED/DELIVERED assignment");
            check(codPayment.method() == PaymentMethodCode.CASH && codPayment.adminId() == adminId,
                    "COD payment method and active Admin are recorded");
            check(paymentCount(conn, shipmentId, TransactionType.COD_COLLECTED) == 1,
                    "Exactly one COD_COLLECTED payment exists");
            check(paymentCount(conn, shipmentId, TransactionType.COD_REMITTED) == 0,
                    "COD collection did not create COD_REMITTED");
            check(paymentCount(conn, shipmentId, TransactionType.SHIPPING_FEE) == 1,
                    "Existing P01 shipping fee remains intact");
            check(trackingCount(conn, shipmentId) == trackingCountBeforePayment,
                    "Payment did not append or alter tracking history");
        }
        System.out.println("P02 JDBC PASS: " + checks + " checks; fixture VD" + shipmentId
                + " retained at DA_GIAO with one COD_COLLECTED; no COD_REMITTED.");
    }

    private static TrackingService.TrackingShipment trackingShipment(TrackingService tracking,
            AdminSession session, int shipmentId) throws Exception {
        return tracking.listShipments(session).stream()
                .filter(row -> row.shipment().shipmentId() == shipmentId).findFirst()
                .orElseThrow(() -> new IllegalStateException("P01/P02 fixture is missing from tracking."));
    }

    private static Connection verifiedConnection() throws SQLException {
        Connection conn = ConnectionFactory.getConnection();
        try (PreparedStatement statement = conn.prepareStatement(
                "SELECT CONVERT(nvarchar(128), SERVERPROPERTY('ServerName')), DB_NAME()");
             ResultSet result = statement.executeQuery()) {
            if (!result.next() || !server.equalsIgnoreCase(result.getString(1))
                    || !database.equals(result.getString(2))) {
                throw new SQLException("Wrong SQL Server/database; P02 smoke stopped.", "HY000");
            }
            return conn;
        } catch (SQLException failure) {
            try { conn.close(); } catch (SQLException closeFailure) { failure.addSuppressed(closeFailure); }
            throw failure;
        }
    }

    private static int uniqueFixtureShipment(Connection conn) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement(
                "SELECT shipment_id FROM dbo.shipments WHERE notes = ?")) {
            statement.setNString(1, "P01_P02_TEST");
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) throw new SQLException("Missing retained P01/P02 fixture.", "HY000");
                int id = result.getInt(1);
                if (result.next()) throw new SQLException("Multiple P01/P02 fixtures found; refusing to choose one.", "HY000");
                return id;
            }
        }
    }

    private static int firstId(Connection conn, String sql) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement(sql); ResultSet result = statement.executeQuery()) {
            if (!result.next()) throw new SQLException("Missing active P02 test admin.", "HY000");
            return result.getInt(1);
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

    private static int trackingCount(Connection conn, int shipmentId) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement(
                "SELECT COUNT(*) FROM dbo.tracking_logs WHERE shipment_id=?")) {
            statement.setInt(1, shipmentId);
            try (ResultSet result = statement.executeQuery()) { result.next(); return result.getInt(1); }
        }
    }

    private static void expectRejected(ThrowingRunnable action, String expectedCode, String description)
            throws Exception {
        try {
            action.run();
            throw new AssertionError(description + "; expected " + expectedCode);
        } catch (PaymentService.PaymentException expected) {
            check(expectedCode.equals(expected.getCode()), description);
        }
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
        checks++;
    }

    @FunctionalInterface private interface ThrowingRunnable { void run() throws Exception; }
}
