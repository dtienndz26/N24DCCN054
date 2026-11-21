package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.model.ShipmentDetail;
import com.courier.model.ShipmentDetail.AssignmentRow;
import com.courier.model.enums.ShipmentStatus;
import com.courier.model.enums.TransactionType;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;

/** Explicit read-only S05 check for the owner-approved SQL Server test database. */
public final class ShipmentDetailJdbcSmoke {
    private static final String SERVER = "LAPTOP-ANHCCB9R";
    private static final String DATABASE = "CourierManagement_S01_Test_20261117_01";
    private static int checks;

    private ShipmentDetailJdbcSmoke() { }

    public static void main(String[] args) throws Exception {
        if (args.length != 0) throw new IllegalArgumentException("No target override is allowed.");
        int[] before;
        int noCollectionId;
        try (Connection conn = openChecked()) {
            before = counts(conn);
            noCollectionId = findCodWithoutCollection(conn);
            check(adminActive(conn), "Admin 1 must be active");
        }
        AdminSession session = new AdminSession(1, "s05-read-test");
        ShipmentService service = new ShipmentService(ShipmentDetailJdbcSmoke::openChecked);

        ShipmentDetail vd44 = service.getDetail(44, session).orElseThrow();
        check("VD44".equals(vd44.shipment().trackingCode()), "VD44 lookup");
        var timeline = vd44.tracking();
        check(!timeline.isEmpty() && timeline.stream().filter(row -> row.oldStatus() == null).count() == 1
                && timeline.getFirst().oldStatus() == null
                && timeline.getFirst().newStatus() == ShipmentStatus.CHO_PHAN_CONG,
                "VD44 has exactly one initial log");
        for (int i = 1; i < timeline.size(); i++) {
            var previous = timeline.get(i - 1);
            var current = timeline.get(i);
            check(current.oldStatus() == previous.newStatus()
                    && (current.changedAt().isAfter(previous.changedAt())
                        || (current.changedAt().equals(previous.changedAt())
                            && current.trackingId() > previous.trackingId())),
                    "VD44 tracking order and transition " + i);
        }
        check(timeline.getLast().newStatus() == vd44.shipment().status(),
                "VD44 final tracking status matches shipment");
        check(vd44.payments().isEmpty() && vd44.paymentSummary().codCollected().signum() == 0,
                "VD44 has no payment");
        check(vd44.assignments().isEmpty(), "VD44 has no assignment");
        check(vd44.sender().getName() != null && vd44.serviceType().name() != null,
                "Current sender and service names");

        ShipmentDetail vd1 = service.getDetail(1, session).orElseThrow();
        check(vd1.assignments().size() == 1, "VD1 assignment history");
        try (Connection conn = openChecked()) {
            check(matchesDirectAssignment(conn, vd1.assignments().getFirst()),
                    "VD1 history matches assignment, shipper and historical vehicle");
        }

        ShipmentDetail vd35 = service.getDetail(35, session).orElseThrow();
        check(vd35.paymentSummary().codCollected().compareTo(new BigDecimal("118000")) == 0
                && vd35.paymentSummary().codRemitted().compareTo(new BigDecimal("118000")) == 0
                && vd35.paymentSummary().codPendingRemittance().signum() == 0,
                "VD35 collected and remitted COD");
        check(vd35.payments().stream().anyMatch(row -> row.type() == TransactionType.SHIPPING_FEE),
                "VD35 fee payment history");

        ShipmentDetail vd39 = service.getDetail(39, session).orElseThrow();
        check(vd39.paymentSummary().codCollected().compareTo(new BigDecimal("120000")) == 0
                && vd39.paymentSummary().codRemitted().signum() == 0
                && vd39.paymentSummary().codPendingRemittance().compareTo(new BigDecimal("120000")) == 0,
                "VD39 collected but not remitted COD");

        ShipmentDetail notCollected = service.getDetail(noCollectionId, session).orElseThrow();
        check(notCollected.shipment().codAmount().signum() > 0
                && notCollected.paymentSummary().codCollected().signum() == 0
                && notCollected.paymentSummary().codPendingRemittance().signum() == 0,
                "Uncollected COD is not pending remittance");
        check(service.getDetail(Integer.MAX_VALUE, session).isEmpty(), "Missing shipment");

        try (Connection conn = openChecked()) {
            check(Arrays.equals(before, counts(conn)), "No row counts changed");
        }
        System.out.println("S05 JDBC read PASS: " + checks + " checks; server=" + SERVER
                + ", database=" + DATABASE + ", counts=" + Arrays.toString(before)
                + ", uncollected COD shipment=VD" + noCollectionId);
    }

    private static Connection openChecked() throws SQLException {
        Connection conn = ConnectionFactory.getConnection();
        try (PreparedStatement statement = conn.prepareStatement("""
                SELECT CONVERT(nvarchar(128), SERVERPROPERTY('ServerName')), DB_NAME()
                """); ResultSet result = statement.executeQuery()) {
            if (!result.next() || !SERVER.equalsIgnoreCase(result.getString(1))
                    || !DATABASE.equals(result.getString(2))) {
                throw new SQLException("Wrong S05 read-only database target.", "HY000");
            }
            return conn;
        } catch (SQLException e) {
            try { conn.close(); } catch (SQLException closeFailure) { e.addSuppressed(closeFailure); }
            throw e;
        }
    }

    private static boolean adminActive(Connection conn) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement(
                "SELECT is_active FROM dbo.admins WHERE admin_id = 1");
             ResultSet result = statement.executeQuery()) {
            return result.next() && result.getBoolean(1);
        }
    }

    private static boolean matchesDirectAssignment(Connection conn, AssignmentRow row) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement("""
                SELECT a.assignment_id, a.shipper_id, s.name, a.vehicle_id, v.plate_number,
                       a.assigned_at, a.ended_at, a.status, a.end_reason
                FROM dbo.assignments a
                JOIN dbo.shippers s ON s.shipper_id = a.shipper_id
                JOIN dbo.vehicles v ON v.vehicle_id = a.vehicle_id
                WHERE a.shipment_id = 1
                """); ResultSet result = statement.executeQuery()) {
            if (!result.next()) return false;
            var ended = result.getTimestamp(7);
            boolean matches = row.assignmentId() == result.getInt(1)
                    && row.shipperId() == result.getInt(2)
                    && row.shipperName().equals(result.getNString(3))
                    && row.vehicleId() == result.getInt(4)
                    && row.plateNumber().equals(result.getString(5))
                    && row.assignedAt().equals(result.getTimestamp(6).toLocalDateTime())
                    && (ended == null ? row.endedAt() == null
                        : ended.toLocalDateTime().equals(row.endedAt()))
                    && row.status().equals(result.getString(8))
                    && (result.getString(9) == null ? row.endReason() == null
                        : result.getString(9).equals(row.endReason()));
            return matches && !result.next();
        }
    }

    private static int findCodWithoutCollection(Connection conn) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement("""
                SELECT TOP (1) s.shipment_id FROM dbo.shipments s
                WHERE s.cod_amount > 0 AND NOT EXISTS
                    (SELECT 1 FROM dbo.payments p WHERE p.shipment_id = s.shipment_id
                     AND p.transaction_type = 'COD_COLLECTED')
                ORDER BY s.shipment_id
                """); ResultSet result = statement.executeQuery()) {
            if (!result.next()) throw new SQLException("No uncollected COD fixture.", "HY000");
            return result.getInt(1);
        }
    }

    private static int[] counts(Connection conn) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement("""
                SELECT (SELECT COUNT(*) FROM dbo.shipments),
                       (SELECT COUNT(*) FROM dbo.assignments),
                       (SELECT COUNT(*) FROM dbo.tracking_logs),
                       (SELECT COUNT(*) FROM dbo.payments)
                """); ResultSet result = statement.executeQuery()) {
            result.next();
            return new int[]{result.getInt(1), result.getInt(2), result.getInt(3), result.getInt(4)};
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
}
