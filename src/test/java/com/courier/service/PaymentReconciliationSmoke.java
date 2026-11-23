package com.courier.service;

import com.courier.dao.AdminDAO;
import com.courier.dao.AssignmentDAO;
import com.courier.dao.PaymentDAO;
import com.courier.dao.ShipmentDAO;
import com.courier.service.PaymentService.CodReconciliationFilter;
import com.courier.service.PaymentService.PaymentException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Offline JDBC simulation for P05. SQL Server SELECT and GUI remain separate acceptance checks. */
public final class PaymentReconciliationSmoke {
    private static int checks;
    private PaymentReconciliationSmoke() { }

    public static void main(String[] args) throws Exception {
        FakeDb db = new FakeDb();
        AdminSession session = new AdminSession(1, "offline-admin");
        var oneDay = db.service().getCodReconciliation(filter(1, 17, 17), session);
        check(oneDay.rows().size() == 2 && oneDay.totalCollected().compareTo(money("170000")) == 0,
                "17 Nov collection includes both shipper 1 payments, including end of day");
        check(oneDay.totalRemitted().compareTo(money("100000")) == 0
                        && oneDay.totalPending().compareTo(money("70000")) == 0,
                "later remittance belongs to original collection period");
        check(oneDay.rows().getFirst().shipperId() == 1 && oneDay.rows().getFirst().assignmentId() == 101,
                "historical delivered assignment supplies shipper");
        check(oneDay.rows().getFirst().remittanceRecordedAt().toLocalDate().getDayOfMonth() == 22,
                "remittance date is displayed but does not filter collection");
        check(oneDay.missingCodRows().size() == 1 && oneDay.missingCodRows().getFirst().shipmentId() == 10,
                "delivered missing COD is separate and not date-filtered");
        check(db.lastFrom.equals(LocalDate.of(2026, 11, 17).atStartOfDay())
                        && db.lastTo.equals(LocalDate.of(2026, 11, 18).atStartOfDay()),
                "inclusive end date uses next midnight exclusive");
        check(db.querySql.contains("c.recorded_at >= ? AND c.recorded_at < ?")
                        && !db.querySql.contains("r.recorded_at >=")
                        && db.querySql.contains("LEFT JOIN dbo.payments AS r")
                        && db.querySql.contains("a.shipper_id = ?"),
                "actual DAO SQL filters collection date and historical shipper with parameters");
        check(db.missingSql.contains("s.status = 'DA_GIAO' AND s.cod_amount > 0")
                        && db.missingSql.contains("a.end_reason = 'DELIVERED'")
                        && db.missingSql.contains("NOT EXISTS")
                        && !db.missingSql.contains("recorded_at >="),
                "missing-COD SQL requires delivered assignment without a collection-date filter");

        var secondDay = db.service().getCodReconciliation(filter(1, 22, 22), session);
        check(secondDay.rows().size() == 1 && secondDay.totalCollected().compareTo(money("30000")) == 0
                        && secondDay.totalRemitted().compareTo(money("30000")) == 0
                        && secondDay.totalPending().signum() == 0, "second collection day totals");
        var all = db.service().getCodReconciliation(new CodReconciliationFilter(null,
                LocalDate.of(2026, 11, 17), LocalDate.of(2026, 11, 22)), session);
        check(all.rows().size() == 4 && all.totalCollected().compareTo(money("205000")) == 0
                        && all.totalRemitted().compareTo(money("130000")) == 0
                        && all.totalPending().compareTo(money("75000")) == 0,
                "mixed shippers, remitted and pending totals");
        check(all.shippers().size() == 2 && all.missingCodRows().size() == 2,
                "all-shipper options and missing COD rows");
        var empty = db.service().getCodReconciliation(filter(1, 18, 18), session);
        check(empty.rows().isEmpty() && empty.totalCollected().signum() == 0
                        && empty.totalRemitted().signum() == 0 && empty.totalPending().signum() == 0,
                "empty period has zero totals");
        check(empty.missingCodRows().size() == 1, "missing COD remains visible outside collection period");
        var other = db.service().getCodReconciliation(filter(2, 17, 17), session);
        check(other.rows().size() == 1 && other.rows().getFirst().shipperId() == 2
                        && other.totalPending().compareTo(money("5000")) == 0,
                "shipper filter follows collected assignment, not current vehicle");
        check(db.opened == db.closed && db.statementsOpened == db.statementsClosed
                        && db.resultsOpened == db.resultsClosed, "all JDBC resources closed");

        int before = db.opened;
        expect(db, session, new CodReconciliationFilter(1, LocalDate.of(2026, 11, 22),
                LocalDate.of(2026, 11, 17)), PaymentService.VALIDATION_ERROR, "reversed dates rejected");
        expect(db, session, new CodReconciliationFilter(0, LocalDate.of(2026, 11, 17),
                LocalDate.of(2026, 11, 17)), PaymentService.VALIDATION_ERROR, "invalid shipper rejected");
        check(db.opened == before, "invalid filters do not access JDBC");
        db.adminActive = false;
        expect(db, session, filter(1, 17, 17), PaymentService.SESSION_INVALID,
                "inactive Admin cannot read reconciliation");
        db.adminActive = true;
        session.invalidate();
        before = db.opened;
        expect(db, session, filter(1, 17, 17), PaymentService.SESSION_INVALID,
                "logged-out Admin rejected before JDBC");
        check(db.opened == before, "invalid session does not open Connection");
        session = new AdminSession(1, "offline-admin");
        db.collected.getFirst().put("remitted_amount", money("99000"));
        expect(db, session, filter(1, 17, 17), PaymentService.CONFLICT,
                "incorrect remitted amount reports inconsistent data");
        db.collected.getFirst().put("remitted_amount", money("100000"));
        db.collected.getFirst().put("remitted_assignment_id", 999);
        expect(db, session, filter(1, 17, 17), PaymentService.CONFLICT,
                "incorrect remitted assignment cannot be hidden");
        db.collected.getFirst().put("remitted_assignment_id", 101);
        db.collected.getFirst().put("remitted_at", Timestamp.valueOf(LocalDateTime.of(2026, 11, 16, 9, 0)));
        expect(db, session, filter(1, 17, 17), PaymentService.CONFLICT,
                "remittance before collection is inconsistent");
        db.collected.getFirst().put("remitted_at", Timestamp.valueOf(LocalDateTime.of(2026, 11, 22, 22, 13)));
        db.collected.getFirst().put("assignment_status", "ACTIVE");
        expect(db, session, filter(1, 17, 17), PaymentService.CONFLICT,
                "undelivered assignment rejected");
        db.collected.getFirst().put("assignment_status", "COMPLETED");
        db.collected.add(db.collected.getFirst());
        expect(db, session, filter(1, 17, 17), PaymentService.CONFLICT,
                "duplicate collected row rejected");
        db.collected.removeLast();
        db.queryFailure = true;
        try {
            db.service().getCodReconciliation(filter(1, 17, 17), session);
            throw new AssertionError("SQL failure should escape");
        } catch (SQLException expected) {
            check("08S01".equals(expected.getSQLState()), "technical SQLState preserved");
        }
        check(db.opened == db.closed && db.statementsOpened == db.statementsClosed
                        && db.resultsOpened == db.resultsClosed, "resources closed after failure");
        System.out.println("P05 PaymentReconciliationSmoke PASS: " + checks + " checks; no database writes.");
    }

    private static CodReconciliationFilter filter(int shipper, int from, int to) {
        return new CodReconciliationFilter(shipper, LocalDate.of(2026, 11, from), LocalDate.of(2026, 11, to));
    }
    private static BigDecimal money(String value) { return new BigDecimal(value); }
    private static void expect(FakeDb db, AdminSession session, CodReconciliationFilter filter,
                               String code, String label) throws Exception {
        try { db.service().getCodReconciliation(filter, session); }
        catch (PaymentException e) { check(code.equals(e.getCode()), label); return; }
        throw new AssertionError(label);
    }
    private static void check(boolean value, String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }
    @SuppressWarnings("unchecked") private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }
    private static Map<String, Object> row(Object... pairs) {
        Map<String, Object> values = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) values.put((String) pairs[i], pairs[i + 1]);
        return values;
    }

    private static final class FakeDb {
        final List<Map<String, Object>> collected = new ArrayList<>();
        final List<Map<String, Object>> missing = new ArrayList<>();
        boolean adminActive = true;
        boolean queryFailure;
        int opened, closed, statementsOpened, statementsClosed, resultsOpened, resultsClosed;
        String querySql;
        String missingSql;
        LocalDateTime lastFrom, lastTo;
        FakeDb() {
            collected.add(collected(1, 101, 1, "100000", 17, 14, 201, 101, "100000", 22));
            collected.add(collected(2, 102, 1, "70000", 17, 23, null, null, null, 0));
            collected.add(collected(3, 103, 1, "30000", 22, 20, 203, 103, "30000", 22));
            collected.add(collected(4, 104, 2, "5000", 17, 9, null, null, null, 0));
            missing.add(row("shipment_id", 10, "tracking_code", "VD10", "assignment_id", 110,
                    "shipper_id", 1, "shipper_name", "Shipper 1", "cod_amount", money("7000"),
                    "delivered_at", Timestamp.valueOf(LocalDateTime.of(2026, 11, 16, 10, 0))));
            missing.add(row("shipment_id", 11, "tracking_code", "VD11", "assignment_id", 111,
                    "shipper_id", 2, "shipper_name", "Shipper 2", "cod_amount", money("8000"),
                    "delivered_at", null));
        }
        Map<String, Object> collected(int shipment, int assignment, int shipper, String amount,
                                       int day, int hour, Integer remittedId, Integer remittedAssignment,
                                       String remittedAmount, int remittedDay) {
            return row("shipment_id", shipment, "tracking_code", "VD" + shipment,
                    "shipment_status", "DA_GIAO", "shipment_cod_amount", money(amount),
                    "collected_payment_id", shipment, "collected_assignment_id", assignment,
                    "collected_amount", money(amount), "collected_at", Timestamp.valueOf(
                            LocalDateTime.of(2026, 11, day, hour, day == 17 && hour == 23 ? 59 : 0,
                                    day == 17 && hour == 23 ? 59 : 0)),
                    "shipper_id", shipper, "shipper_name", "Shipper " + shipper,
                    "assignment_status", "COMPLETED", "end_reason", "DELIVERED",
                    "remitted_payment_id", remittedId, "remitted_assignment_id", remittedAssignment,
                    "remitted_amount", remittedAmount == null ? null : money(remittedAmount),
                    "remitted_at", remittedId == null ? null : Timestamp.valueOf(
                            LocalDateTime.of(2026, 11, remittedDay, 22, 13)));
        }
        PaymentService service() {
            return new PaymentService(new PaymentDAO(), new AdminDAO(), new AssignmentDAO(),
                    new ShipmentDAO(), this::connection);
        }
        Connection connection() {
            opened++;
            return proxy(Connection.class, (p, m, a) -> switch (m.getName()) {
                case "prepareStatement" -> statement((String) a[0]);
                case "close" -> { closed++; yield null; }
                default -> throw new UnsupportedOperationException(m.getName());
            });
        }
        PreparedStatement statement(String sql) {
            statementsOpened++;
            Map<Integer, Object> args = new HashMap<>();
            return proxy(PreparedStatement.class, (p, m, a) -> {
                if (m.getName().startsWith("set")) {
                    args.put((Integer) a[0], m.getName().equals("setNull") ? null : a[1]);
                    return null;
                }
                return switch (m.getName()) {
                    case "close" -> { statementsClosed++; yield null; }
                    case "executeQuery" -> {
                        if (sql.contains("FROM dbo.admins")) yield result(List.of(row("is_active", adminActive)));
                        if (sql.contains("FROM dbo.payments AS c") && sql.contains("LEFT JOIN dbo.payments AS r")) {
                            querySql = sql;
                            lastFrom = ((Timestamp) args.get(1)).toLocalDateTime();
                            lastTo = ((Timestamp) args.get(2)).toLocalDateTime();
                            if (queryFailure) throw new SQLException("offline read failed", "08S01");
                            Integer shipper = (Integer) args.get(3);
                            yield result(collected.stream().filter(r -> {
                                LocalDateTime date = ((Timestamp) r.get("collected_at")).toLocalDateTime();
                                return !date.isBefore(lastFrom) && date.isBefore(lastTo)
                                        && (shipper == null || shipper.equals(r.get("shipper_id")));
                            }).toList());
                        }
                        if (sql.contains("FROM dbo.shipments AS s") && sql.contains("NOT EXISTS")) {
                            missingSql = sql;
                            Integer shipper = (Integer) args.get(1);
                            yield result(missing.stream().filter(r -> shipper == null
                                    || shipper.equals(r.get("shipper_id"))).toList());
                        }
                        if (sql.contains("FROM dbo.shippers ORDER BY")) {
                            yield result(List.of(row("shipper_id", 1, "name", "Shipper 1"),
                                    row("shipper_id", 2, "name", "Shipper 2")));
                        }
                        throw new UnsupportedOperationException(sql);
                    }
                    default -> throw new UnsupportedOperationException(m.getName());
                };
            });
        }
        ResultSet result(List<Map<String, Object>> data) {
            resultsOpened++;
            int[] position = {-1};
            boolean[] wasNull = {false};
            return proxy(ResultSet.class, (p, m, a) -> switch (m.getName()) {
                case "next" -> ++position[0] < data.size();
                case "close" -> { resultsClosed++; yield null; }
                case "wasNull" -> wasNull[0];
                case "getInt", "getString", "getNString", "getBigDecimal", "getTimestamp", "getBoolean" -> {
                    Object value = data.get(position[0]).get(a[0].toString());
                    wasNull[0] = value == null;
                    if (m.getName().equals("getInt")) yield value == null ? 0 : ((Number) value).intValue();
                    if (m.getName().equals("getBoolean")) yield Boolean.TRUE.equals(value);
                    yield value;
                }
                default -> throw new UnsupportedOperationException(m.getName());
            });
        }
    }
}
