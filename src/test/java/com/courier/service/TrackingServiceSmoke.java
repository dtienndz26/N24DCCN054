package com.courier.service;

import com.courier.dao.TrackingLogDAO;
import com.courier.model.enums.ShipmentStatus;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Offline JDBC simulation for T03/T04. SQL Server acceptance remains separate. */
public final class TrackingServiceSmoke {
    private static int checks;

    public static void main(String[] args) throws Exception {
        FakeDb db = new FakeDb();
        TrackingService service = new TrackingService(new TrackingLogDAO(), db::open);
        AdminSession admin = new AdminSession(1, "offline");
        check(TrackingService.allowedNextStates(ShipmentStatus.DA_PHAN_CONG)
                .equals(List.of(ShipmentStatus.DA_LAY_HANG)), "pickup transition");
        check(TrackingService.allowedNextStates(ShipmentStatus.DA_LAY_HANG)
                .equals(List.of(ShipmentStatus.DANG_GIAO)), "delivery transition");
        check(TrackingService.allowedNextStates(ShipmentStatus.DANG_GIAO)
                .equals(List.of(ShipmentStatus.DA_GIAO)), "delivered transition");
        check(TrackingService.allowedNextStates(ShipmentStatus.CHO_HOAN_HANG)
                .equals(List.of(ShipmentStatus.DA_HOAN_HANG)), "returned transition");
        for (ShipmentStatus forbidden : new ShipmentStatus[]{ShipmentStatus.CHO_PHAN_CONG,
                ShipmentStatus.DA_GIAO, ShipmentStatus.GIAO_THAT_BAI,
                ShipmentStatus.DA_HOAN_HANG, ShipmentStatus.DA_HUY}) {
            check(TrackingService.allowedNextStates(forbidden).isEmpty(), "unsupported state " + forbidden);
        }
        int before = db.opens;
        business(TrackingService.INVALID_TRANSITION, () -> service.updateStatus(
                command(ShipmentStatus.DA_PHAN_CONG, 10, ShipmentStatus.DA_GIAO), admin));
        check(db.opens == before, "invalid transition opened JDBC");
        business(TrackingService.SESSION_INVALID, () -> service.updateStatus(
                command(ShipmentStatus.DA_PHAN_CONG, 10, ShipmentStatus.DA_LAY_HANG), null));
        check(db.opens == before, "invalid session opened JDBC");

        try (Connection conn = db.open()) {
            check(new com.courier.dao.ShipperDAO().lockVehicleIdById(conn, 2).orElse(-1) == 3,
                    "fake shipper vehicle lookup");
            check(new com.courier.dao.VehicleDAO().lockById(conn, 3) != null,
                    "fake vehicle lookup");
            check(new com.courier.dao.AssignmentDAO().findActiveByShipmentId(conn, 1)
                    .orElseThrow().assignmentId() == 7, "fake assignment lookup");
        }

        var pickedUp = service.updateStatus(command(ShipmentStatus.DA_PHAN_CONG, 10,
                ShipmentStatus.DA_LAY_HANG), admin);
        check(db.status == ShipmentStatus.DA_LAY_HANG && pickedUp.lastTrackingId() == 11,
                "pickup did not commit status and one log");
        check(db.commits == 1 && db.rollbacks == 0, "pickup transaction boundary");

        business(TrackingService.STALE_DATA, () -> service.updateStatus(
                command(ShipmentStatus.DA_PHAN_CONG, 10, ShipmentStatus.DA_LAY_HANG), admin));
        check(db.status == ShipmentStatus.DA_LAY_HANG && db.trackingId == 11,
                "stale write changed stored data");
        check(db.rollbacks == 1, "stale write did not roll back");

        db.failLog = true;
        try {
            service.updateStatus(command(ShipmentStatus.DA_LAY_HANG, 11,
                    ShipmentStatus.DANG_GIAO), admin);
            throw new AssertionError("Expected tracking insert failure");
        } catch (SQLException expected) {
            check("08001".equals(expected.getSQLState()), "SQLState lost");
        }
        check(db.status == ShipmentStatus.DA_LAY_HANG && db.trackingId == 11,
                "log failure did not roll back shipment update");
        check(db.rollbacks == 2 && db.commits == 1, "rollback count after log failure");
        db.failLog = false;

        var delivering = service.updateStatus(command(ShipmentStatus.DA_LAY_HANG, 11,
                ShipmentStatus.DANG_GIAO), admin);
        check(db.status == ShipmentStatus.DANG_GIAO && delivering.lastTrackingId() == 12,
                "start-delivery did not commit status and one log");
        check(db.commits == 2, "start-delivery commit count");
        var delivered = service.updateStatus(command(ShipmentStatus.DANG_GIAO, 12,
                ShipmentStatus.DA_GIAO), admin);
        check(db.status == ShipmentStatus.DA_GIAO && delivered.lastTrackingId() == 13,
                "delivery completion did not commit status and one log");
        check("COMPLETED".equals(db.assignmentStatus) && "DELIVERED".equals(db.endReason)
                && db.endedAtSet && db.activeRows == 0, "delivery completion did not close ACTIVE assignment");
        check(db.commits == 3, "delivery completion transaction boundary");
        business(TrackingService.STALE_DATA, () -> service.updateStatus(
                command(ShipmentStatus.DANG_GIAO, 12, ShipmentStatus.DA_GIAO), admin));
        check(db.status == ShipmentStatus.DA_GIAO && db.trackingId == 13 && db.commits == 3,
                "assignment completed twice");
        int terminalOpens = db.opens;
        business(TrackingService.INVALID_TRANSITION, () -> service.updateStatus(
                command(ShipmentStatus.DA_GIAO, 13, ShipmentStatus.DA_HOAN_HANG), admin));
        check(db.opens == terminalOpens, "terminal status opened JDBC");
        check(db.opens == db.closedConnections && db.statements == db.closedStatements
                && db.results == db.closedResults, "JDBC resource leak");

        FakeDb returnedDb = new FakeDb();
        returnedDb.status = ShipmentStatus.CHO_HOAN_HANG;
        returnedDb.trackingId = 20;
        TrackingService returnedService = new TrackingService(new TrackingLogDAO(), returnedDb::open);
        var returned = returnedService.updateStatus(command(ShipmentStatus.CHO_HOAN_HANG, 20,
                ShipmentStatus.DA_HOAN_HANG), admin);
        check(returnedDb.status == ShipmentStatus.DA_HOAN_HANG && returned.lastTrackingId() == 21,
                "return completion did not commit status and one log");
        check("COMPLETED".equals(returnedDb.assignmentStatus) && "RETURNED".equals(returnedDb.endReason)
                && returnedDb.endedAtSet && returnedDb.activeRows == 0,
                "return completion did not close ACTIVE assignment");
        check(returnedDb.commits == 1 && returnedDb.opens == returnedDb.closedConnections
                && returnedDb.statements == returnedDb.closedStatements
                && returnedDb.results == returnedDb.closedResults, "return transaction or resource leak");

        FakeDb assignmentFailure = new FakeDb();
        assignmentFailure.status = ShipmentStatus.DANG_GIAO;
        assignmentFailure.trackingId = 12;
        assignmentFailure.failAssignment = true;
        TrackingService assignmentFailureService = new TrackingService(new TrackingLogDAO(), assignmentFailure::open);
        try {
            assignmentFailureService.updateStatus(command(ShipmentStatus.DANG_GIAO, 12,
                    ShipmentStatus.DA_GIAO), admin);
            throw new AssertionError("Expected assignment SQL failure");
        } catch (SQLException expected) {
            check("08001".equals(expected.getSQLState()) && expected.getErrorCode() == 44,
                    "assignment SQL error lost");
        }
        check(assignmentFailure.status == ShipmentStatus.DANG_GIAO
                && "ACTIVE".equals(assignmentFailure.assignmentStatus)
                && assignmentFailure.trackingId == 12 && assignmentFailure.rollbacks == 1
                && assignmentFailure.commits == 0, "assignment failure did not roll back");

        FakeDb logAfterCompletion = new FakeDb();
        logAfterCompletion.status = ShipmentStatus.DANG_GIAO;
        logAfterCompletion.trackingId = 12;
        logAfterCompletion.failLog = true;
        TrackingService logFailureService = new TrackingService(new TrackingLogDAO(), logAfterCompletion::open);
        try {
            logFailureService.updateStatus(command(ShipmentStatus.DANG_GIAO, 12,
                    ShipmentStatus.DA_GIAO), admin);
            throw new AssertionError("Expected completion log failure");
        } catch (SQLException expected) {
            check("08001".equals(expected.getSQLState()), "completion log SQLState lost");
        }
        check(logAfterCompletion.status == ShipmentStatus.DANG_GIAO
                && "ACTIVE".equals(logAfterCompletion.assignmentStatus)
                && logAfterCompletion.endReason == null && !logAfterCompletion.endedAtSet
                && logAfterCompletion.trackingId == 12 && logAfterCompletion.rollbacks == 1
                && logAfterCompletion.commits == 0, "completion log failure did not roll back all tables");

        FakeDb noAssignmentRow = new FakeDb();
        noAssignmentRow.status = ShipmentStatus.DANG_GIAO;
        noAssignmentRow.trackingId = 12;
        noAssignmentRow.noAssignmentUpdate = true;
        TrackingService noAssignmentService = new TrackingService(new TrackingLogDAO(), noAssignmentRow::open);
        business(TrackingService.STALE_DATA, () -> noAssignmentService.updateStatus(
                command(ShipmentStatus.DANG_GIAO, 12, ShipmentStatus.DA_GIAO), admin));
        check(noAssignmentRow.commits == 0 && noAssignmentRow.rollbacks == 1
                && noAssignmentRow.status == ShipmentStatus.DANG_GIAO,
                "zero-row assignment completion was accepted");

        FakeDb noShipmentRow = new FakeDb();
        noShipmentRow.status = ShipmentStatus.DANG_GIAO;
        noShipmentRow.trackingId = 12;
        noShipmentRow.noShipmentUpdate = true;
        TrackingService noShipmentService = new TrackingService(new TrackingLogDAO(), noShipmentRow::open);
        business(TrackingService.STALE_DATA, () -> noShipmentService.updateStatus(
                command(ShipmentStatus.DANG_GIAO, 12, ShipmentStatus.DA_GIAO), admin));
        check(noShipmentRow.commits == 0 && noShipmentRow.rollbacks == 1
                && noShipmentRow.status == ShipmentStatus.DANG_GIAO
                && "ACTIVE".equals(noShipmentRow.assignmentStatus) && noShipmentRow.endReason == null,
                "zero-row shipment update did not roll back assignment completion");

        FakeDb completionUncertain = new FakeDb();
        completionUncertain.status = ShipmentStatus.DANG_GIAO;
        completionUncertain.trackingId = 12;
        completionUncertain.failCommit = true;
        TrackingService completionUncertainService = new TrackingService(new TrackingLogDAO(), completionUncertain::open);
        business(TrackingService.OUTCOME_UNKNOWN, () -> completionUncertainService.updateStatus(
                command(ShipmentStatus.DANG_GIAO, 12, ShipmentStatus.DA_GIAO), admin));
        check(completionUncertain.commits == 0 && completionUncertain.rollbacks == 1
                && "ACTIVE".equals(completionUncertain.assignmentStatus),
                "completion commit uncertainty handling");

        FakeDb duplicate = new FakeDb();
        duplicate.activeRows = 2;
        TrackingService duplicateService = new TrackingService(new TrackingLogDAO(), duplicate::open);
        business(TrackingService.STALE_DATA, () -> duplicateService.updateStatus(
                command(ShipmentStatus.DA_PHAN_CONG, 10, ShipmentStatus.DA_LAY_HANG), admin));
        check(duplicate.commits == 0 && duplicate.rollbacks == 1, "two ACTIVE rows were accepted");

        FakeDb inactive = new FakeDb();
        inactive.adminActive = false;
        TrackingService inactiveService = new TrackingService(new TrackingLogDAO(), inactive::open);
        business(TrackingService.SESSION_INVALID, () -> inactiveService.updateStatus(
                command(ShipmentStatus.DA_PHAN_CONG, 10, ShipmentStatus.DA_LAY_HANG), admin));
        check(inactive.commits == 0, "inactive Admin wrote data");

        FakeDb uncertain = new FakeDb();
        uncertain.failCommit = true;
        TrackingService uncertainService = new TrackingService(new TrackingLogDAO(), uncertain::open);
        business(TrackingService.OUTCOME_UNKNOWN, () -> uncertainService.updateStatus(
                command(ShipmentStatus.DA_PHAN_CONG, 10, ShipmentStatus.DA_LAY_HANG), admin));
        check(uncertain.commits == 0 && uncertain.rollbacks == 1, "commit uncertainty handling");
        System.out.println("TrackingServiceSmoke: " + checks + " checks PASS (fake JDBC)");
    }

    private static TrackingService.StatusChangeCommand command(ShipmentStatus old, int logId,
                                                                ShipmentStatus next) {
        return new TrackingService.StatusChangeCommand(1, old, logId, 7, next, "offline");
    }

    private static void business(String code, Action action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Expected " + code);
        } catch (TrackingService.TrackingException expected) {
            check(code.equals(expected.getCode()), "Wrong business code: " + expected.getCode());
        }
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks++;
    }

    @FunctionalInterface private interface Action { void run() throws Exception; }

    private static final class FakeDb {
        ShipmentStatus status = ShipmentStatus.DA_PHAN_CONG;
        int trackingId = 10;
        boolean failLog;
        boolean failAssignment;
        boolean noAssignmentUpdate;
        boolean noShipmentUpdate;
        boolean failCommit;
        boolean adminActive = true;
        int activeRows = 1;
        String assignmentStatus = "ACTIVE";
        String endReason;
        boolean endedAtSet;
        int opens, closedConnections, statements, closedStatements, results, closedResults;
        int commits, rollbacks;

        private final class Tx {
            boolean autoCommit = true;
            ShipmentStatus localStatus = status;
            int localLog = trackingId;
            String localAssignmentStatus = assignmentStatus;
            String localEndReason = endReason;
            boolean localEndedAtSet = endedAtSet;
        }

        Connection open() {
            opens++;
            Tx tx = new Tx();
            return proxy(Connection.class, (p, method, args) -> switch (method.getName()) {
                case "prepareStatement" -> prepare((String) args[0], tx);
                case "getAutoCommit" -> tx.autoCommit;
                case "setAutoCommit" -> { tx.autoCommit = (boolean) args[0]; yield null; }
                case "commit" -> {
                    if (failCommit) throw new SQLException("Simulated commit failure", "08S01", 43);
                    status = tx.localStatus; trackingId = tx.localLog;
                    assignmentStatus = tx.localAssignmentStatus;
                    endReason = tx.localEndReason;
                    endedAtSet = tx.localEndedAtSet;
                    activeRows = "ACTIVE".equals(assignmentStatus) ? 1 : 0;
                    commits++; yield null;
                }
                case "rollback" -> {
                    tx.localStatus = status; tx.localLog = trackingId;
                    tx.localAssignmentStatus = assignmentStatus;
                    tx.localEndReason = endReason;
                    tx.localEndedAtSet = endedAtSet;
                    rollbacks++; yield null;
                }
                case "close" -> { closedConnections++; yield null; }
                case "isClosed" -> false;
                default -> throw new UnsupportedOperationException("Connection." + method.getName());
            });
        }

        private PreparedStatement prepare(String sql, Tx transaction) {
            statements++;
            Map<Integer, Object> parameters = new HashMap<>();
            return proxy(PreparedStatement.class, (p, method, args) -> {
                String name = method.getName();
                if (name.startsWith("set") && args != null && args.length >= 2 && args[0] instanceof Integer) {
                    parameters.put((Integer) args[0], args[1]);
                    return null;
                }
                if (name.equals("executeQuery")) return result(query(sql, transaction));
                if (name.equals("executeUpdate")) return update(sql, transaction, parameters);
                if (name.equals("close")) { closedStatements++; return null; }
                throw new UnsupportedOperationException("PreparedStatement." + name + ": " + sql);
            });
        }

        private List<Map<String, Object>> query(String sql, Tx transaction) {
            ShipmentStatus localStatus = transaction.localStatus;
            int localLog = transaction.localLog;
            if (sql.contains("FROM dbo.admins")) return List.of(Map.of("is_active", adminActive));
            if (sql.contains("FROM dbo.shippers")) return List.of(Map.of("vehicle_id", 3));
            if (sql.contains("FROM dbo.vehicles")) return List.of(Map.of(
                    "vehicle_id", 3, "plate_number", "TEST-VEHICLE", "vehicle_type", "VAN",
                    "capacity_kg", new BigDecimal("50.00"), "status", "ACTIVE"));
            if (sql.contains("COUNT(*) FROM dbo.assignments"))
                return List.of(Map.of("count", "ACTIVE".equals(transaction.localAssignmentStatus) ? activeRows : 0));
            if (sql.contains("FROM dbo.assignments")) {
                if (!"ACTIVE".equals(transaction.localAssignmentStatus)) return List.of();
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("assignment_id", 7);
                row.put("shipper_id", 2);
                row.put("vehicle_id", 3);
                return List.of(row);
            }
            if (sql.contains("TOP (1) tracking_id")) return List.of(Map.of("tracking_id", localLog));
            if (sql.contains("FROM dbo.shipments")) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("shipment_id", 1); row.put("tracking_code", "VD1");
                row.put("sender_customer_id", 1); row.put("recipient_name", "Test");
                row.put("recipient_phone", "0901234567"); row.put("pickup_address", "A");
                row.put("delivery_address", "B"); row.put("goods_description", "Goods");
                row.put("weight_kg", new BigDecimal("1.00")); row.put("service_type_id", 1);
                row.put("shipping_fee", new BigDecimal("10000"));
                row.put("cod_amount", BigDecimal.ZERO); row.put("status", localStatus.name());
                row.put("notes", null); row.put("created_at", Timestamp.valueOf("2026-11-21 10:00:00"));
                return List.of(row);
            }
            throw new UnsupportedOperationException("Query: " + sql);
        }

        private int update(String sql, Tx transaction, Map<Integer, Object> parameters) throws Exception {
            if (sql.contains("UPDATE dbo.assignments SET status = 'COMPLETED'")) {
                if (failAssignment) throw new SQLException("Simulated assignment update failure", "08001", 44);
                if (noAssignmentUpdate || !"ACTIVE".equals(transaction.localAssignmentStatus)) return 0;
                transaction.localAssignmentStatus = "COMPLETED";
                transaction.localEndReason = (String) parameters.get(1);
                transaction.localEndedAtSet = true;
                return 1;
            }
            if (sql.contains("UPDATE dbo.shipments SET status")) {
                if (noShipmentUpdate || !transaction.localStatus.name().equals(parameters.get(3))) return 0;
                transaction.localStatus = ShipmentStatus.valueOf((String) parameters.get(1));
                return 1;
            }
            if (sql.contains("INSERT INTO dbo.tracking_logs")) {
                if (failLog) throw new SQLException("Simulated tracking insert failure", "08001", 42);
                transaction.localLog++;
                return 1;
            }
            throw new UnsupportedOperationException("Update: " + sql);
        }

        private ResultSet result(List<Map<String, Object>> rows) {
            results++;
            final class Cursor { int index = -1; boolean wasNull; }
            Cursor cursor = new Cursor();
            return proxy(ResultSet.class, (p, method, args) -> {
                String name = method.getName();
                if (name.equals("next")) return ++cursor.index < rows.size();
                if (name.equals("close")) { closedResults++; return null; }
                if (name.equals("wasNull")) return cursor.wasNull;
                if (name.startsWith("get")) {
                    Map<String, Object> row = rows.get(cursor.index);
                    Object key = args[0];
                    Object value = key instanceof Integer
                            ? row.values().toArray()[(Integer) key - 1] : row.get(key);
                    cursor.wasNull = value == null;
                    return switch (name) {
                        case "getInt" -> value == null ? 0 : ((Number) value).intValue();
                        case "getBoolean" -> value != null && (Boolean) value;
                        default -> value;
                    };
                }
                throw new UnsupportedOperationException("ResultSet." + name);
            });
        }

    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }
}
