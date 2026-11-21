package com.courier.service;

import com.courier.model.Shipment;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Offline transaction-contract smoke. It never opens a SQL Server connection. */
public final class ShipmentCreateSmoke {
    private static int checks;

    private ShipmentCreateSmoke() { }

    public static void main(String[] args) throws Exception {
        success("STANDARD", "30000");
        success("EXPRESS", "45000");
        success("SAME_DAY", "85000");
        priceChanged();
        trackingFailure();
        commitUnknown();
        invalidInput();
        inactiveData();
        missingData();
        overweight();
        invalidAdmin();
        rollbackUnknown();
        System.out.println("S04 create offline PASS: " + checks + " checks; fake JDBC only");
    }

    private static void success(String code, String fee) throws Exception {
        FakeJdbc db = new FakeJdbc(code);
        Shipment created = new ShipmentService(db::open).create(command(), money(fee), session());
        check(created.shipmentId() == 41 && "VD41".equals(created.trackingCode()), "Database ID/code");
        check(created.shippingFee().compareTo(money(fee)) == 0, "Stored strategy fee");
        check(db.commits == 1 && db.rollbacks == 0 && db.shipmentWrites == 1
                && db.logWrites == 1, "Exactly one atomic write");
        check(db.events.indexOf("customerLock") < db.events.indexOf("rateLock")
                && db.events.indexOf("rateLock") < db.events.indexOf("shipmentInsert")
                && db.events.indexOf("shipmentInsert") < db.events.indexOf("logInsert")
                && db.events.indexOf("logInsert") < db.events.indexOf("commit"), "Lock/write order");
        check(db.logAdminId == 7 && db.logShipmentId == 41
                && "CHO_PHAN_CONG".equals(db.logStatus) && db.logOldStatusNull,
                "Initial log identity/status");
        check(db.allClosed(), "JDBC resources closed");
    }

    private static void priceChanged() throws Exception {
        FakeJdbc db = new FakeJdbc("EXPRESS");
        try {
            new ShipmentService(db::open).create(command(), money("44000"), session());
            throw new AssertionError("Expected PRICE_CHANGED");
        } catch (ShipmentService.ShipmentException expected) {
            check(ShipmentService.PRICE_CHANGED.equals(expected.getCode())
                    && expected.getNewQuote().totalFee().compareTo(money("45000")) == 0,
                    "New quote returned");
        }
        check(db.shipmentWrites == 0 && db.logWrites == 0 && db.commits == 0
                && db.rollbacks == 1 && db.allClosed(), "Price change cannot write");
        new ShipmentService(db::open).create(command(), money("45000"), session());
        check(db.shipmentWrites == 1 && db.logWrites == 1 && db.commits == 1,
                "New confirmed request can commit after PRICE_CHANGED");
    }

    private static void trackingFailure() throws Exception {
        FakeJdbc db = new FakeJdbc("EXPRESS");
        db.failTracking = true;
        try {
            new ShipmentService(db::open).create(command(), money("45000"), session());
            throw new AssertionError("Expected tracking SQLException");
        } catch (SQLException expected) {
            check("23000".equals(expected.getSQLState()) && expected.getErrorCode() == 547
                    && expected.getCause() != null, "Tracking SQL diagnostics retained");
        }
        check(db.shipmentWrites == 1 && db.logWrites == 0 && db.commits == 0
                && db.rollbacks == 1 && db.allClosed(), "Shipment rolled back with failed log");
    }

    private static void commitUnknown() throws Exception {
        FakeJdbc db = new FakeJdbc("STANDARD");
        db.failCommit = true;
        try {
            new ShipmentService(db::open).create(command(), money("30000"), session());
            throw new AssertionError("Expected OUTCOME_UNKNOWN");
        } catch (ShipmentService.ShipmentException expected) {
            check(ShipmentService.OUTCOME_UNKNOWN.equals(expected.getCode())
                    && expected.getCause() instanceof SQLException, "Commit uncertainty retained");
        }
        check(db.commits == 0 && db.commitAttempts == 1 && db.allClosed(),
                "No claimed success after ambiguous commit");
    }

    private static void invalidInput() throws Exception {
        for (ShipmentCreateCommand input : List.of(
                new ShipmentCreateCommand(1, "", "0900000000", "A", "B", "C", money("2"), 1,
                        BigDecimal.ZERO, null),
                new ShipmentCreateCommand(1, "Người nhận", "0900000000", "A", "B", "C",
                        BigDecimal.ZERO, 1, BigDecimal.ZERO, null),
                new ShipmentCreateCommand(1, "Người nhận", "0900000000", "A", "B", "C",
                        money("2"), 1, money("-1"), null),
                new ShipmentCreateCommand(1, "Người nhận", "0900000000", "A", "B", "C",
                        money("2"), 1, money("1E+13"), null))) {
            FakeJdbc db = new FakeJdbc("STANDARD");
            try {
                new ShipmentService(db::open).create(input, money("30000"), session());
                throw new AssertionError("Expected validation error");
            } catch (ShipmentService.ShipmentException expected) {
                check(ShipmentService.VALIDATION_ERROR.equals(expected.getCode())
                        && db.opens == 0, "Invalid input did not open JDBC");
            }
        }
    }

    private static void inactiveData() throws Exception {
        for (boolean customer : new boolean[]{true, false}) {
            FakeJdbc db = new FakeJdbc("STANDARD");
            if (customer) db.activeCustomer = false;
            else db.activeService = false;
            try {
                new ShipmentService(db::open).create(command(), money("30000"), session());
                throw new AssertionError("Expected inactive data error");
            } catch (ShipmentService.ShipmentException expected) {
                check(db.shipmentWrites == 0 && db.logWrites == 0 && db.rollbacks == 1
                        && db.allClosed(), "Inactive data cannot write");
            }
        }
    }

    private static void missingData() throws Exception {
        for (boolean missingCustomer : new boolean[]{true, false}) {
            FakeJdbc db = new FakeJdbc("STANDARD");
            if (missingCustomer) db.customerExists = false;
            else db.serviceExists = false;
            try {
                new ShipmentService(db::open).create(command(), money("30000"), session());
                throw new AssertionError("Expected missing customer/service rejection");
            } catch (ShipmentService.ShipmentException expected) {
                check(ShipmentService.NOT_FOUND.equals(expected.getCode())
                        && db.shipmentWrites == 0 && db.rollbacks == 1 && db.allClosed(),
                        "Missing data rejected under lock");
            }
        }
    }

    private static void overweight() throws Exception {
        FakeJdbc db = new FakeJdbc("SAME_DAY");
        ShipmentCreateCommand heavy = new ShipmentCreateCommand(1, "Người nhận", "0900000000",
                "Kho", "Nhà", "Tài liệu", money("6.00"), 1, BigDecimal.ZERO, null);
        try {
            new ShipmentService(db::open).create(heavy, money("85000"), session());
            throw new AssertionError("Expected weight limit rejection");
        } catch (ShipmentService.ShipmentException expected) {
            check(ShipmentService.WEIGHT_EXCEEDED.equals(expected.getCode())
                    && db.shipmentWrites == 0 && db.rollbacks == 1 && db.allClosed(),
                    "Service weight limit checked before INSERT");
        }
    }

    private static void invalidAdmin() throws Exception {
        FakeJdbc db = new FakeJdbc("STANDARD");
        db.activeAdmin = false;
        try {
            new ShipmentService(db::open).create(command(), money("30000"), session());
            throw new AssertionError("Expected inactive Admin rejection");
        } catch (ShipmentService.ShipmentException expected) {
            check(ShipmentService.SESSION_INVALID.equals(expected.getCode())
                    && db.shipmentWrites == 0 && db.rollbacks == 1 && db.allClosed(),
                    "Inactive Admin rejected in transaction");
        }
        FakeJdbc noConnection = new FakeJdbc("STANDARD");
        try {
            new ShipmentService(noConnection::open).create(command(), money("30000"), null);
            throw new AssertionError("Expected missing session rejection");
        } catch (ShipmentService.ShipmentException expected) {
            check(ShipmentService.SESSION_INVALID.equals(expected.getCode())
                    && noConnection.opens == 0, "Invalid session rejected before JDBC");
        }
    }

    private static void rollbackUnknown() throws Exception {
        FakeJdbc db = new FakeJdbc("STANDARD");
        db.activeService = false;
        db.failRollback = true;
        try {
            new ShipmentService(db::open).create(command(), money("30000"), session());
            throw new AssertionError("Expected uncertain rollback");
        } catch (ShipmentService.ShipmentException expected) {
            check(ShipmentService.OUTCOME_UNKNOWN.equals(expected.getCode())
                    && expected.getCause() instanceof ShipmentService.ShipmentException
                    && expected.getCause().getSuppressed().length == 1,
                    "Rollback failure preserves original checked exception");
        }
        check(db.allClosed(), "Resources closed after rollback failure");
    }

    private static ShipmentCreateCommand command() {
        return new ShipmentCreateCommand(1, "Người nhận", "0900000000", "Kho", "Nhà",
                "Tài liệu", money("2.00"), 1, BigDecimal.ZERO, null);
    }

    private static AdminSession session() { return new AdminSession(7, "offline"); }
    private static BigDecimal money(String value) { return new BigDecimal(value); }
    private static void check(boolean okay, String message) {
        if (!okay) throw new AssertionError(message);
        checks++;
    }

    private static final class FakeJdbc {
        final String serviceCode;
        final List<String> events = new ArrayList<>();
        int opens, commits, commitAttempts, rollbacks, shipmentWrites, logWrites;
        int openedStatements, closedStatements, openedResults, closedResults;
        int logAdminId, logShipmentId;
        String logStatus;
        boolean logOldStatusNull, activeCustomer = true, activeService = true, activeAdmin = true;
        boolean customerExists = true, serviceExists = true;
        boolean failTracking, failCommit, failRollback, closed, autoCommit = true;

        FakeJdbc(String serviceCode) { this.serviceCode = serviceCode; }

        Connection open() {
            opens++;
            closed = false;
            autoCommit = true;
            return proxy(Connection.class, (self, method, args) -> switch (method.getName()) {
                case "getAutoCommit" -> autoCommit;
                case "setAutoCommit" -> { autoCommit = (boolean) args[0]; yield null; }
                case "prepareStatement" -> statement((String) args[0]);
                case "commit" -> {
                    commitAttempts++;
                    if (failCommit) throw new SQLException("Commit acknowledgement lost", "08S01", 0);
                    commits++; events.add("commit"); yield null;
                }
                case "rollback" -> {
                    rollbacks++; events.add("rollback");
                    if (failRollback) throw new SQLException("Rollback acknowledgement lost", "08S01");
                    yield null;
                }
                case "close" -> { closed = true; yield null; }
                case "isClosed" -> closed;
                default -> throw new UnsupportedOperationException("Connection." + method.getName());
            });
        }

        boolean allClosed() {
            return closed && openedStatements == closedStatements && openedResults == closedResults;
        }

        private PreparedStatement statement(String sql) {
            openedStatements++;
            Map<Integer, Object> params = new HashMap<>();
            return proxy(PreparedStatement.class, (self, method, args) -> switch (method.getName()) {
                case "setInt", "setString", "setNString", "setBigDecimal", "setNull" -> {
                    params.put((int) args[0], method.getName().equals("setNull") ? null : args[1]);
                    yield null;
                }
                case "executeQuery" -> query(sql, params);
                case "executeUpdate" -> update(sql, params);
                case "close" -> { closedStatements++; yield null; }
                default -> throw new UnsupportedOperationException("Statement." + method.getName());
            });
        }

        private ResultSet query(String sql, Map<Integer, Object> params) throws SQLException {
            Map<String, Object> row = new HashMap<>();
            if (sql.contains("FROM dbo.admins")) row.put("is_active", activeAdmin);
            else if (sql.contains("FROM dbo.customers")) {
                check(sql.contains("UPDLOCK") && sql.contains("HOLDLOCK"), "Customer row locked");
                events.add("customerLock");
                if (customerExists) row.putAll(Map.of("customer_id", 1, "name", "Sender",
                        "phone", "0900000000", "address", "Kho", "is_active", activeCustomer,
                        "created_at", Timestamp.valueOf(LocalDateTime.of(2026, 1, 1, 0, 0))));
            } else if (sql.contains("FROM dbo.service_types")) {
                check(sql.contains("UPDLOCK") && sql.contains("HOLDLOCK"), "Rate row locked");
                events.add("rateLock");
                if (serviceExists) {
                    row.putAll(Map.of("service_type_id", 1, "service_code", serviceCode,
                            "name", serviceCode, "base_fee", money(baseFee()),
                            "extra_kg_fee", money(extraFee()), "surcharge_amount", money(surcharge()),
                            "max_weight_kg", money(maxWeight()), "is_active", activeService));
                    if (serviceCode.equals("EXPRESS")) row.put("surcharge_threshold_kg", money("3"));
                }
            } else if (sql.contains("INSERT INTO dbo.shipments")) {
                check(!autoCommit, "Shipment insert inside transaction");
                shipmentWrites++; events.add("shipmentInsert"); row.put("1", 41);
            } else if (sql.contains("FROM dbo.shipments")) {
                row.put("shipment_id", 41); row.put("tracking_code", "VD41");
                row.put("sender_customer_id", 1); row.put("recipient_name", "Người nhận");
                row.put("recipient_phone", "0900000000"); row.put("pickup_address", "Kho");
                row.put("delivery_address", "Nhà"); row.put("goods_description", "Tài liệu");
                row.put("weight_kg", money("2.00")); row.put("service_type_id", 1);
                row.put("shipping_fee", money(storedFee())); row.put("cod_amount", BigDecimal.ZERO);
                row.put("status", "CHO_PHAN_CONG");
                row.put("created_at", Timestamp.valueOf(LocalDateTime.of(2026, 1, 1, 0, 0)));
            } else throw new SQLException("Unexpected query: " + sql);
            openedResults++;
            return proxy(ResultSet.class, new InvocationHandler() {
                boolean next = !row.isEmpty();
                @Override public Object invoke(Object self, java.lang.reflect.Method method, Object[] args) {
                    if (method.getName().equals("next")) {
                        if (next) { next = false; return true; }
                        return false;
                    }
                    if (method.getName().equals("close")) { closedResults++; return null; }
                    Object value = row.get(String.valueOf(args[0]));
                    return switch (method.getName()) {
                        case "getInt" -> value == null ? 0 : ((Number) value).intValue();
                        case "getBoolean" -> value != null && (boolean) value;
                        case "getString", "getNString", "getBigDecimal", "getTimestamp" -> value;
                        default -> throw new UnsupportedOperationException("ResultSet." + method.getName());
                    };
                }
            });
        }

        private int update(String sql, Map<Integer, Object> params) throws SQLException {
            if (!sql.contains("INSERT INTO dbo.tracking_logs")) throw new SQLException("Unexpected DML");
            check(!autoCommit && sql.contains("NULL"), "Initial log in transaction with NULL old status");
            events.add("logInsert");
            logShipmentId = (int) params.get(1);
            logStatus = (String) params.get(2);
            logOldStatusNull = sql.contains("VALUES (?, NULL, ?, ?, ?)");
            logAdminId = (int) params.get(4);
            if (failTracking) throw new SQLException("Tracking FK failed", "23000", 547);
            logWrites++;
            return 1;
        }

        private String baseFee() { return switch (serviceCode) {
            case "STANDARD" -> "25000"; case "EXPRESS" -> "35000"; default -> "50000";
        }; }
        private String extraFee() { return switch (serviceCode) {
            case "STANDARD" -> "5000"; case "EXPRESS" -> "10000"; default -> "15000";
        }; }
        private String surcharge() { return serviceCode.equals("SAME_DAY") ? "20000" :
                serviceCode.equals("EXPRESS") ? "10000" : "0"; }
        private String maxWeight() { return serviceCode.equals("SAME_DAY") ? "5" :
                serviceCode.equals("EXPRESS") ? "20" : "30"; }
        private String storedFee() { return switch (serviceCode) {
            case "STANDARD" -> "30000"; case "EXPRESS" -> "45000"; default -> "85000";
        }; }
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }
}
