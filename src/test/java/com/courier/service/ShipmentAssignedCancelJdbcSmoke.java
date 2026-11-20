package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.AssignmentDAO;
import com.courier.dao.ShipmentDAO;
import com.courier.dao.ShipperDAO;
import com.courier.dao.TrackingLogDAO;
import com.courier.dao.VehicleDAO;
import com.courier.model.Shipment;
import com.courier.model.enums.ShipmentStatus;
import com.courier.model.enums.VehicleStatus;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** Explicit S03R write check on a new shipment; never changes existing shipments or assignments. */
public final class ShipmentAssignedCancelJdbcSmoke {
    private static final String SERVER = "LAPTOP-ANHCCB9R";
    private static final String DATABASE = "CourierManagement_S01_Test_20261117_01";
    private static int checks;

    private ShipmentAssignedCancelJdbcSmoke() { }

    public static void main(String[] args) throws Exception {
        if (args.length != 1 || !"--approved-active-fixture".equals(args[0]))
            throw new IllegalArgumentException("Explicit approved fixture flag required.");
        Map<Integer, Shipment> oldShipments = new HashMap<>();
        Map<Integer, Object[]> oldAssignments;
        int[] before;
        int senderId, serviceId;
        try (Connection conn = openChecked()) {
            for (Shipment row : new ShipmentDAO().findAll(conn)) oldShipments.put(row.shipmentId(), row);
            oldAssignments = assignmentRows(conn);
            before = counts(conn);
            senderId = first(conn, "SELECT TOP (1) customer_id FROM dbo.customers WHERE is_active = 1 ORDER BY customer_id");
            serviceId = first(conn, "SELECT TOP (1) service_type_id FROM dbo.service_types "
                    + "WHERE service_code = 'EXPRESS' AND is_active = 1 ORDER BY service_type_id");
            check(first(conn, "SELECT COUNT(*) FROM dbo.admins WHERE admin_id = 1 AND is_active = 1") == 1,
                    "Admin 1 active");
            check(first(conn, "SELECT COUNT(*) FROM dbo.shippers s JOIN dbo.vehicles v "
                    + "ON v.vehicle_id = s.vehicle_id WHERE s.shipper_id = 1 AND s.vehicle_id = 1 "
                    + "AND s.work_status = 'ACTIVE' AND s.max_active_shipments > 0 "
                    + "AND v.status = 'ACTIVE' AND v.capacity_kg >= 2") == 1,
                    "approved shipper and vehicle eligible");
            check(first(conn, "SELECT COUNT(*) FROM dbo.assignments WHERE shipper_id = 1 AND status = 'ACTIVE'") == 0,
                    "approved shipper has no active assignment");
        }
        check(senderId > 0 && serviceId > 0, "sender and Express service available");
        AdminSession session = new AdminSession(1, "s03r-active-test");
        ShipmentService service = new ShipmentService(ShipmentAssignedCancelJdbcSmoke::openChecked);
        ShipmentCreateCommand command = new ShipmentCreateCommand(senderId, "S03R ACTIVE fixture",
                "0901234567", "S03R địa chỉ lấy", "S03R địa chỉ giao", "S03R kiện phân công",
                new BigDecimal("2.00"), serviceId, BigDecimal.ZERO, "S03R_TEST active-cancel");
        BigDecimal fee = service.quoteFee(command.weightKg(), serviceId, session).totalFee();
        Shipment created = service.create(command, fee, session);
        System.out.println("S03R ACTIVE fixture created: " + created.trackingCode());
        check(created.status() == ShipmentStatus.CHO_PHAN_CONG
                && created.notes().startsWith("S03R_TEST"), "new shipment belongs to S03R");

        int assignmentId;
        try (Connection conn = openChecked()) {
            conn.setAutoCommit(false);
            boolean committed = false;
            try {
                int vehicleId = new ShipperDAO().lockVehicleIdById(conn, 1).orElse(0);
                var vehicle = new VehicleDAO().lockById(conn, vehicleId);
                check(vehicleId == 1 && vehicle != null && vehicle.getStatus() == VehicleStatus.ACTIVE
                        && vehicle.getCapacityKg().compareTo(command.weightKg()) >= 0,
                        "shipper and vehicle still eligible under lock");
                check(new ShipmentDAO().lockById(conn, created.shipmentId()).orElseThrow().status()
                        == ShipmentStatus.CHO_PHAN_CONG, "new shipment still waiting");
                check(first(conn, "SELECT COUNT(*) FROM dbo.assignments WHERE shipper_id = 1 AND status = 'ACTIVE'") == 0,
                        "shipper still free before assignment");
                try (PreparedStatement ps = conn.prepareStatement("""
                        INSERT INTO dbo.assignments (shipment_id, shipper_id, vehicle_id, status)
                        OUTPUT INSERTED.assignment_id VALUES (?, ?, ?, 'ACTIVE')
                        """)) {
                    ps.setInt(1, created.shipmentId()); ps.setInt(2, 1); ps.setInt(3, 1);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new SQLException("Fixture assignment returned no ID", "HY000");
                        assignmentId = rs.getInt(1);
                    }
                }
                check(new ShipmentDAO().updateStatusIfExpected(conn, created.shipmentId(),
                        ShipmentStatus.CHO_PHAN_CONG, ShipmentStatus.DA_PHAN_CONG) == 1,
                        "fixture shipment assigned");
                new TrackingLogDAO().insertTransition(conn, created.shipmentId(),
                        ShipmentStatus.CHO_PHAN_CONG, ShipmentStatus.DA_PHAN_CONG, 1,
                        "S03R_TEST fixture assignment");
                conn.commit();
                committed = true;
            } finally {
                if (!committed) conn.rollback();
            }
        }
        int stamp;
        try (Connection conn = openChecked()) {
            stamp = new TrackingLogDAO().latestId(conn, created.shipmentId());
            check(new AssignmentDAO().findActiveByShipmentId(conn, created.shipmentId())
                    .orElseThrow().assignmentId() == assignmentId, "ACTIVE fixture persisted");
        }

        CancelCommand cancel = new CancelCommand(created.shipmentId(), ShipmentStatus.DA_PHAN_CONG,
                stamp, assignmentId, "S03R_TEST hủy đã phân công");
        try {
            new ShipmentService(ShipmentAssignedCancelJdbcSmoke::openFailTracking).cancel(cancel, session);
            throw new AssertionError("Expected controlled tracking failure");
        } catch (SQLException expected) {
            check("HY000".equals(expected.getSQLState()), "tracking failpoint reported");
        }
        try (Connection conn = openChecked()) {
            check(new ShipmentDAO().findById(conn, created.shipmentId()).orElseThrow().status()
                    == ShipmentStatus.DA_PHAN_CONG, "rollback restored shipment status");
            check(new AssignmentDAO().findActiveByShipmentId(conn, created.shipmentId())
                    .orElseThrow().assignmentId() == assignmentId, "rollback restored ACTIVE assignment");
            check(new TrackingLogDAO().latestId(conn, created.shipmentId()) == stamp,
                    "rollback did not add cancellation log");
        }
        Shipment canceled = service.cancel(cancel, session);
        check(canceled.status() == ShipmentStatus.DA_HUY, "assigned shipment canceled");
        try (Connection conn = openChecked()) {
            check(new ShipmentDAO().findById(conn, created.shipmentId()).orElseThrow().status()
                    == ShipmentStatus.DA_HUY, "cancellation persisted");
            check(new AssignmentDAO().findActiveByShipmentId(conn, created.shipmentId()).isEmpty(),
                    "no ACTIVE assignment remains");
            try (PreparedStatement ps = conn.prepareStatement("""
                    SELECT status, end_reason, ended_at FROM dbo.assignments WHERE assignment_id = ?
                    """)) {
                ps.setInt(1, assignmentId);
                try (ResultSet rs = ps.executeQuery()) {
                    check(rs.next() && "CLOSED".equals(rs.getString(1))
                            && "CANCELED".equals(rs.getString(2)) && rs.getTimestamp(3) != null,
                            "assignment CLOSED/CANCELED with end time");
                }
            }
            var logs = new TrackingLogDAO().findByShipmentId(conn, created.shipmentId());
            check(logs.size() == 3 && logs.getLast().oldStatus() == ShipmentStatus.DA_PHAN_CONG
                    && logs.getLast().newStatus() == ShipmentStatus.DA_HUY
                    && logs.getLast().note().startsWith("S03R_TEST"), "one assigned cancellation log");
            for (var entry : oldShipments.entrySet())
                check(entry.getValue().equals(new ShipmentDAO().findById(conn, entry.getKey()).orElseThrow()),
                        "old shipment " + entry.getKey() + " preserved");
            Map<Integer, Object[]> afterAssignments = assignmentRows(conn);
            for (var entry : oldAssignments.entrySet())
                check(Arrays.equals(entry.getValue(), afterAssignments.get(entry.getKey())),
                        "old assignment " + entry.getKey() + " preserved");
            int[] after = counts(conn);
            check(after[0] == before[0] + 1 && after[1] == before[1] + 1
                    && after[2] == before[2] + 3 && after[3] == before[3],
                    "only one shipment, assignment and three logs added");
            System.out.println("S03R ACTIVE JDBC PASS: " + checks + " checks; "
                    + created.trackingCode() + "=DA_HUY, assignment=" + assignmentId
                    + " CLOSED/CANCELED; counts before=" + Arrays.toString(before)
                    + ", after=" + Arrays.toString(after));
        }
    }

    private static Connection openChecked() throws SQLException {
        Connection conn = ConnectionFactory.getConnection();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT CONVERT(nvarchar(128), SERVERPROPERTY('ServerName')), DB_NAME()");
             ResultSet rs = ps.executeQuery()) {
            if (!rs.next() || !SERVER.equalsIgnoreCase(rs.getString(1)) || !DATABASE.equals(rs.getString(2)))
                throw new SQLException("Wrong S03R database target.", "HY000");
            return conn;
        } catch (SQLException e) {
            try { conn.close(); } catch (SQLException close) { e.addSuppressed(close); }
            throw e;
        }
    }

    private static Connection openFailTracking() throws SQLException {
        Connection actual = openChecked();
        return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                    if ("prepareStatement".equals(method.getName()) && args != null
                            && args.length > 0 && args[0] instanceof String sql
                            && sql.contains("INSERT INTO dbo.tracking_logs"))
                        throw new SQLException("Controlled S03R tracking failpoint.", "HY000");
                    try { return method.invoke(actual, args); }
                    catch (InvocationTargetException e) { throw e.getCause(); }
                });
    }

    private static Map<Integer, Object[]> assignmentRows(Connection conn) throws SQLException {
        Map<Integer, Object[]> rows = new HashMap<>();
        try (PreparedStatement ps = conn.prepareStatement("""
                SELECT assignment_id, shipment_id, shipper_id, vehicle_id,
                       assigned_at, ended_at, status, end_reason FROM dbo.assignments
                """); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) rows.put(rs.getInt(1), new Object[]{rs.getObject(2), rs.getObject(3),
                    rs.getObject(4), rs.getObject(5), rs.getObject(6), rs.getObject(7), rs.getObject(8)});
        }
        return rows;
    }

    private static int first(Connection conn, String sql) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private static int[] counts(Connection conn) throws SQLException {
        return new int[]{first(conn, "SELECT COUNT(*) FROM dbo.shipments"),
                first(conn, "SELECT COUNT(*) FROM dbo.assignments"),
                first(conn, "SELECT COUNT(*) FROM dbo.tracking_logs"),
                first(conn, "SELECT COUNT(*) FROM dbo.payments")};
    }

    private static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
        checks++;
    }
}
