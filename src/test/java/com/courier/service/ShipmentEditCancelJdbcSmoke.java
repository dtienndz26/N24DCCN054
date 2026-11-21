package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.ShipmentDAO;
import com.courier.dao.TrackingLogDAO;
import com.courier.model.Shipment;
import com.courier.model.enums.ShipmentStatus;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

/** Explicit write smoke: only newly created S03R_TEST shipments on the approved S01 test database. */
public final class ShipmentEditCancelJdbcSmoke {
    private static final String SERVER = "LAPTOP-ANHCCB9R";
    private static final String DATABASE = "CourierManagement_S01_Test_20261117_01";
    private static int checks;

    private ShipmentEditCancelJdbcSmoke() { }

    public static void main(String[] args) throws Exception {
        if (args.length != 1 || !"--approved-s03r".equals(args[0]))
            throw new IllegalArgumentException("Explicit S03R test flag required.");
        int adminId, senderId, serviceId;
        Map<Integer, Shipment> originalRows = new HashMap<>();
        int[] before;
        try (Connection conn = openChecked()) {
            adminId = first(conn, "SELECT TOP (1) admin_id FROM dbo.admins WHERE is_active = 1 ORDER BY admin_id");
            senderId = first(conn, "SELECT TOP (1) customer_id FROM dbo.customers WHERE is_active = 1 ORDER BY customer_id");
            serviceId = first(conn, "SELECT TOP (1) service_type_id FROM dbo.service_types "
                    + "WHERE service_code = 'EXPRESS' AND is_active = 1 ORDER BY service_type_id");
            for (Shipment row : new ShipmentDAO().findAll(conn)) originalRows.put(row.shipmentId(), row);
            before = counts(conn);
        }
        check(adminId > 0 && senderId > 0 && serviceId > 0, "fixture prerequisites");
        AdminSession session = new AdminSession(adminId, "s03r-jdbc-test");
        ShipmentService service = new ShipmentService(ShipmentEditCancelJdbcSmoke::openChecked);
        ShipmentCreateCommand create = new ShipmentCreateCommand(senderId, "S03R Người nhận",
                "0901234567", "S03R địa chỉ lấy", "S03R địa chỉ giao", "S03R kiện thử",
                new BigDecimal("2.00"), serviceId, BigDecimal.ZERO, "S03R_TEST");
        BigDecimal fee = service.quoteFee(create.weightKg(), serviceId, session).totalFee();
        Shipment editFixture = service.create(create, fee, session);
        Shipment cancelFixture = service.create(create, fee, session);
        System.out.println("S03R fixtures created: edit=VD" + editFixture.shipmentId()
                + ", cancel=VD" + cancelFixture.shipmentId() + "; original=CHO_PHAN_CONG, fee=" + fee);
        check(editFixture.shipmentId() != cancelFixture.shipmentId()
                && "S03R_TEST".equals(editFixture.notes()), "new dedicated fixtures");

        ShipmentUpdateCommand textEdit = new ShipmentUpdateCommand("S03R Người nhận mới", "0901234567",
                create.pickupAddress(), "S03R địa chỉ giao mới", create.goodsDescription(),
                create.weightKg(), serviceId, BigDecimal.ZERO, "S03R_TEST chỉnh sửa");
        Shipment edited = service.update(editFixture.shipmentId(), textEdit, editFixture, null, session);
        check(edited.shippingFee().compareTo(fee) == 0 && edited.recipientName().equals(textEdit.recipientName()),
                "text edit retains stored fee");
        try (Connection conn = openChecked()) {
            check(new ShipmentDAO().findById(conn, edited.shipmentId()).orElseThrow().equals(edited),
                    "edit persists on another Connection");
        }
        expectCode(ShipmentService.STALE_DATA,
                () -> service.update(editFixture.shipmentId(), textEdit, editFixture, null, session));

        ShipmentUpdateCommand weightEdit = new ShipmentUpdateCommand(edited.recipientName(),
                edited.recipientPhone(), edited.pickupAddress(), edited.deliveryAddress(),
                edited.goodsDescription(), new BigDecimal("4.00"), serviceId,
                edited.codAmount(), edited.notes());
        BigDecimal newFee = service.quoteFee(weightEdit.weightKg(), serviceId, session).totalFee();
        expectCode(ShipmentService.PRICE_CHANGED,
                () -> service.update(edited.shipmentId(), weightEdit, edited, fee, session));
        Shipment repriced = service.update(edited.shipmentId(), weightEdit, edited, newFee, session);
        check(repriced.shippingFee().compareTo(newFee) == 0 && newFee.compareTo(fee) != 0,
                "weight change uses Strategy fee");

        int editLogBefore;
        int cancelLogBefore;
        try (Connection conn = openChecked()) {
            editLogBefore = new TrackingLogDAO().findByShipmentId(conn, repriced.shipmentId()).size();
            cancelLogBefore = new TrackingLogDAO().findByShipmentId(conn, cancelFixture.shipmentId()).size();
        }
        int editStamp;
        int cancelStamp;
        try (Connection conn = openChecked()) {
            editStamp = new TrackingLogDAO().latestId(conn, repriced.shipmentId());
            cancelStamp = new TrackingLogDAO().latestId(conn, cancelFixture.shipmentId());
        }
        ShipmentService failing = new ShipmentService(ShipmentEditCancelJdbcSmoke::openFailTracking);
        expectSql(() -> failing.cancel(new CancelCommand(repriced.shipmentId(),
                ShipmentStatus.CHO_PHAN_CONG, editStamp, null, "S03R_TEST rollback"), session));
        try (Connection conn = openChecked()) {
            check(new ShipmentDAO().findById(conn, repriced.shipmentId()).orElseThrow().status()
                    == ShipmentStatus.CHO_PHAN_CONG
                    && new TrackingLogDAO().findByShipmentId(conn, repriced.shipmentId()).size() == editLogBefore,
                    "tracking failure rolls back shipment status");
        }
        Shipment canceled = service.cancel(new CancelCommand(cancelFixture.shipmentId(),
                ShipmentStatus.CHO_PHAN_CONG, cancelStamp, null, "S03R_TEST hủy"), session);
        check(canceled.status() == ShipmentStatus.DA_HUY, "unassigned shipment canceled");
        try (Connection conn = openChecked()) {
            var logs = new TrackingLogDAO().findByShipmentId(conn, canceled.shipmentId());
            check(logs.size() == cancelLogBefore + 1
                    && logs.getLast().oldStatus() == ShipmentStatus.CHO_PHAN_CONG
                    && logs.getLast().newStatus() == ShipmentStatus.DA_HUY,
                    "exactly one cancellation tracking log");
            check(new ShipmentDAO().findById(conn, canceled.shipmentId()).orElseThrow().status()
                    == ShipmentStatus.DA_HUY, "cancellation persists on another Connection");
        }
        expectCode(ShipmentService.INVALID_TRANSITION,
                () -> service.update(canceled.shipmentId(), textEdit, canceled, null, session));
        expectCode(ShipmentService.INVALID_TRANSITION,
                () -> service.cancel(new CancelCommand(canceled.shipmentId(), ShipmentStatus.DA_HUY,
                        cancelStamp, null, "S03R_TEST"), session));

        try (Connection conn = openChecked()) {
            for (var entry : originalRows.entrySet()) {
                check(entry.getValue().equals(new ShipmentDAO().findById(conn, entry.getKey()).orElseThrow()),
                        "original shipment " + entry.getKey() + " preserved");
            }
            int[] after = counts(conn);
            check(after[0] == before[0] + 2 && after[1] == before[1]
                    && after[2] == before[2] + 3 && after[3] == before[3],
                    "only two shipments and three logs added");
            System.out.println("S03R JDBC PASS: " + checks + " checks; fixtures VD"
                    + editFixture.shipmentId() + "=CHO_PHAN_CONG, VD" + cancelFixture.shipmentId()
                    + "=DA_HUY; counts before=" + java.util.Arrays.toString(before)
                    + ", after=" + java.util.Arrays.toString(after));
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
                            && sql.contains("INSERT INTO dbo.tracking_logs")) {
                        throw new SQLException("Controlled S03R tracking failpoint.", "HY000");
                    }
                    try { return method.invoke(actual, args); }
                    catch (InvocationTargetException e) { throw e.getCause(); }
                });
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

    private static void expectCode(String code, Checked action) throws Exception {
        try { action.run(); throw new AssertionError("Expected " + code); }
        catch (ShipmentService.ShipmentException e) { check(code.equals(e.getCode()), code); }
    }

    private static void expectSql(Checked action) throws Exception {
        try { action.run(); throw new AssertionError("Expected controlled SQL failure"); }
        catch (SQLException e) { check("HY000".equals(e.getSQLState()), "controlled SQL rollback"); }
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks++;
    }

    @FunctionalInterface private interface Checked { void run() throws Exception; }
}
