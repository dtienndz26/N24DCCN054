package com.courier.service;

import com.courier.model.enums.PaymentMethodCode;
import com.courier.service.PaymentService.CodRemittanceBatchCommand;
import com.courier.service.PaymentService.RemittanceItem;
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

/** Offline JDBC simulation for P03; SQL Server locking/concurrency needs separate JDBC tests. */
public final class PaymentRemittanceSmoke {
    private static int checks;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 22, 12, 0);
    private PaymentRemittanceSmoke() { }

    public static void main(String[] args) throws Exception {
        FakeDb db = new FakeDb();
        PaymentService service = db.service();
        AdminSession session = new AdminSession(1, "offline-admin");
        var result = service.recordCodRemittanceBatch(command(1, PaymentMethodCode.BANK_TRANSFER,
                " REF-1 ", item(2), item(1)), session);
        check(result.receipts().size() == 2 && result.total().compareTo(new BigDecimal("30000")) == 0,
                "two payments and DB-derived total");
        check(db.locks.equals(List.of(1, 2)) && db.firstReadAfterAllLocks,
                "all shipments locked in ascending order before payment reads");
        check(db.commits == 1 && db.rows.size() == 2 && db.rollbacks == 0, "one atomic commit");
        check(db.rows.get(1).assignmentId == 101 && db.rows.get(1).amount.compareTo(new BigDecimal("12000")) == 0
                && "REF-1".equals(db.rows.get(1).reference), "historical assignment, amount and trimmed reference");
        check(db.rows.get(2).reference.equals("REF-1"), "one batch reference may be shared");
        check(service.reconcileCodRemittance(List.of(item(1), item(2)), session)
                == PaymentService.RemittanceOutcome.APPLIED, "read-only outcome reconciliation");
        expect(service, session, command(1, PaymentMethodCode.CASH, null, item(1)),
                PaymentService.ALREADY_RECORDED, "duplicate remittance rejected");

        FakeDb mixedShipper = new FakeDb();
        mixedShipper.secondShipperId = 2;
        expect(mixedShipper.service(), session, command(1, PaymentMethodCode.CASH, null, item(1), item(2)),
                PaymentService.CONFLICT, "two historical shippers reject entire batch");
        check(mixedShipper.rows.isEmpty() && mixedShipper.insertAttempts == 0,
                "mixed-shipper batch performs no INSERT");
        FakeDb historical = new FakeDb();
        historical.secondShipperId = 2;
        historical.oldUnassignedHistory = true;
        var historicalResult = historical.service().recordCodRemittanceBatch(
                command(2, PaymentMethodCode.CASH, null, item(2)), session);
        check(historicalResult.shipperId() == 2 && historical.rows.get(2).assignmentId == 102,
                "historical delivered shipper wins over older unassigned shipper");

        FakeDb one = new FakeDb();
        var single = one.service().recordCodRemittanceBatch(command(1, PaymentMethodCode.CASH,
                "  ", item(1)), session);
        check(single.receipts().size() == 1 && one.rows.get(1).reference == null,
                "single shipment and blank cash reference to NULL");
        check(one.service().reconcileCodRemittance(List.of(item(2)), session)
                == PaymentService.RemittanceOutcome.NOT_APPLIED, "unapplied outcome distinguished");
        check(one.service().listCodPendingRemittance(null, session).size() == 1,
                "candidate list excludes already remitted shipment");
        expect(one.service(), session, command(1, PaymentMethodCode.CASH, null),
                PaymentService.VALIDATION_ERROR, "empty batch rejected");
        expect(one.service(), session, command(1, PaymentMethodCode.CASH, null, item(2), item(2)),
                PaymentService.VALIDATION_ERROR, "repeated shipment rejected");
        expect(one.service(), session, command(1, PaymentMethodCode.E_WALLET, "  ", item(2)),
                PaymentService.VALIDATION_ERROR, "wallet reference required");
        expect(one.service(), session, command(1, PaymentMethodCode.BANK_TRANSFER, "  ", item(2)),
                PaymentService.VALIDATION_ERROR, "bank reference required");
        expect(one.service(), session, command(1, PaymentMethodCode.CASH, "x".repeat(101), item(2)),
                PaymentService.VALIDATION_ERROR, "reference length enforced");
        expect(one.service(), session, command(1, PaymentMethodCode.CASH, null,
                new RemittanceItem(2, 999)), PaymentService.STALE_DATA, "stale collected ID rejected");
        expect(one.service(), session, command(2, PaymentMethodCode.CASH, null, item(2)),
                PaymentService.CONFLICT, "wrong historical shipper rejected");
        check(one.rows.size() == 1, "rejected commands leave stored rows unchanged");

        FakeDb absent = new FakeDb();
        absent.collected.remove(2);
        expect(absent.service(), session, command(1, PaymentMethodCode.CASH, null, item(1), item(2)),
                PaymentService.CONFLICT, "missing collected payment rejects whole batch");
        check(absent.rows.isEmpty() && absent.rollbacks == 1, "precheck failure has no writes");
        FakeDb already = new FakeDb();
        already.rows.put(2, new Payment(102, new BigDecimal("18000"), null));
        expect(already.service(), session, command(1, PaymentMethodCode.CASH, null, item(1), item(2)),
                PaymentService.ALREADY_RECORDED, "one already remitted rejects entire batch");
        check(already.rows.size() == 1 && already.insertAttempts == 0, "preexisting remittance left unchanged");
        FakeDb wrongAssignment = new FakeDb();
        wrongAssignment.assignmentStatus = "ACTIVE";
        expect(wrongAssignment.service(), session, command(1, PaymentMethodCode.CASH, null, item(1)),
                PaymentService.CONFLICT, "undelivered assignment rejected");
        FakeDb wrongShipment = new FakeDb();
        wrongShipment.assignmentShipmentOverride = 99;
        expect(wrongShipment.service(), session, command(1, PaymentMethodCode.CASH, null, item(1)),
                PaymentService.CONFLICT, "assignment belonging to another shipment rejected");
        FakeDb wrongAmount = new FakeDb();
        wrongAmount.collected.put(1, new Payment(101, new BigDecimal("999"), null));
        expect(wrongAmount.service(), session, command(1, PaymentMethodCode.CASH, null, item(1)),
                PaymentService.CONFLICT, "collected amount must match shipment COD");
        FakeDb inactive = new FakeDb();
        inactive.adminActive = false;
        expect(inactive.service(), session, command(1, PaymentMethodCode.CASH, null, item(1)),
                PaymentService.SESSION_INVALID, "inactive Admin cannot write");
        AdminSession loggedOut = new AdminSession(1, "logged-out");
        loggedOut.invalidate();
        expect(new FakeDb().service(), loggedOut, command(1, PaymentMethodCode.CASH, null, item(1)),
                PaymentService.SESSION_INVALID, "logged-out Admin cannot write");

        FakeDb failedInsert = new FakeDb();
        failedInsert.failSecondInsert = true;
        try {
            failedInsert.service().recordCodRemittanceBatch(command(1, PaymentMethodCode.CASH,
                    null, item(1), item(2)), session);
            throw new AssertionError("second insert should fail");
        } catch (SQLException expected) {
            check("42000".equals(expected.getSQLState()), "technical SQL error preserved");
        }
        check(failedInsert.rows.isEmpty() && failedInsert.rollbacks == 1 && failedInsert.commits == 0,
                "second insert failure rolls back first");
        FakeDb unique = new FakeDb();
        unique.uniqueFailure = true;
        expect(unique.service(), session, command(1, PaymentMethodCode.CASH, null, item(1)),
                PaymentService.ALREADY_RECORDED, "SQL Server unique 2627 classified");
        FakeDb unique2601 = new FakeDb();
        unique2601.uniqueFailure = true;
        unique2601.uniqueErrorCode = 2601;
        expect(unique2601.service(), session, command(1, PaymentMethodCode.CASH, null, item(1)),
                PaymentService.ALREADY_RECORDED, "SQL Server unique 2601 classified");
        FakeDb unknown = new FakeDb();
        unknown.commitFailure = true;
        expect(unknown.service(), session, command(1, PaymentMethodCode.CASH, null, item(1)),
                PaymentService.OUTCOME_UNKNOWN, "uncertain commit is not retried");
        check(unknown.insertAttempts == 1, "unknown outcome has one insert attempt");

        check(PaymentService.validateReference(PaymentMethodCode.CASH, "  ") == null,
                "P04 cash method uses shared normalization");
        check("W-1".equals(PaymentService.validateReference(PaymentMethodCode.E_WALLET, " W-1 ")),
                "P04 wallet method uses shared normalization");
        System.out.println("P03/P04 PaymentRemittanceSmoke PASS: " + checks + " checks; no database writes.");
    }

    private static RemittanceItem item(int id) { return new RemittanceItem(id, id + 10); }
    private static CodRemittanceBatchCommand command(int shipper, PaymentMethodCode method,
                                                      String reference, RemittanceItem... items) {
        return new CodRemittanceBatchCommand(shipper, List.of(items), method, reference);
    }
    private static void expect(PaymentService service, AdminSession session,
                               CodRemittanceBatchCommand command, String code, String label) throws Exception {
        try { service.recordCodRemittanceBatch(command, session); }
        catch (PaymentService.PaymentException e) {
            check(code.equals(e.getCode()), label + ": got " + e.getCode());
            return;
        }
        throw new AssertionError(label);
    }
    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }

    private record Payment(int assignmentId, BigDecimal amount, String reference) { }
    private static final class FakeDb {
        final Map<Integer, Payment> collected = new HashMap<>();
        final Map<Integer, Payment> rows = new HashMap<>();
        final List<Integer> locks = new ArrayList<>();
        boolean firstReadAfterAllLocks = true;
        boolean failSecondInsert;
        boolean uniqueFailure;
        int uniqueErrorCode = 2627;
        boolean commitFailure;
        boolean adminActive = true;
        int secondShipperId = 1;
        boolean oldUnassignedHistory;
        String assignmentStatus = "COMPLETED";
        int assignmentShipmentOverride;
        int insertAttempts, commits, rollbacks;
        FakeDb() {
            collected.put(1, new Payment(101, new BigDecimal("12000"), null));
            collected.put(2, new Payment(102, new BigDecimal("18000"), null));
        }
        PaymentService service() {
            return new PaymentService(new com.courier.dao.PaymentDAO(), new com.courier.dao.AdminDAO(),
                    new com.courier.dao.AssignmentDAO(), new com.courier.dao.ShipmentDAO(), this::connection);
        }
        Connection connection() {
            Map<Integer, Payment> pending = new HashMap<>();
            return proxy(Connection.class, (p, m, a) -> switch (m.getName()) {
                case "setAutoCommit", "close" -> null;
                case "getAutoCommit" -> false;
                case "prepareStatement" -> statement((String) a[0], pending);
                case "commit" -> {
                    commits++;
                    if (commitFailure) throw new SQLException("commit connection lost", "08S01");
                    rows.putAll(pending);
                    yield null;
                }
                case "rollback" -> { rollbacks++; pending.clear(); yield null; }
                default -> throw new UnsupportedOperationException(m.getName());
            });
        }
        PreparedStatement statement(String sql, Map<Integer, Payment> pending) {
            Map<Integer, Object> args = new HashMap<>();
            return proxy(PreparedStatement.class, (p, m, a) -> {
                String method = m.getName();
                if (method.startsWith("set")) {
                    args.put((Integer) a[0], method.equals("setNull") ? null : a[1]);
                    return null;
                }
                if (method.equals("close")) return null;
                if (!method.equals("executeQuery")) throw new UnsupportedOperationException(method);
                int id = args.get(1) instanceof Integer value ? value : -1;
                if (sql.contains("FROM dbo.admins")) return result(List.of(Map.of("is_active", adminActive)));
                if (sql.contains("FROM dbo.shipments WITH")) {
                    locks.add(id);
                    return result(List.of(shipment(id)));
                }
                if (sql.contains("FROM dbo.payments AS c WITH")) {
                    if (locks.size() < 2 && collected.size() == 2) firstReadAfterAllLocks = false;
                    Payment payment = collected.get(id);
                    return result(payment == null ? List.of() : List.of(Map.of(
                            "payment_id", id + 10, "assignment_id", payment.assignmentId,
                            "assignment_shipment_id", assignmentShipmentOverride == 0 ? id : assignmentShipmentOverride,
                            "shipper_id", id == 2 ? secondShipperId : 1,
                            "amount", payment.amount, "assignment_status", assignmentStatus,
                            "end_reason", "DELIVERED")));
                }
                if (sql.contains("FROM dbo.payments AS c") && sql.contains("NOT EXISTS")) {
                    List<Map<String, Object>> data = new ArrayList<>();
                    for (var entry : collected.entrySet()) {
                        int shipmentId = entry.getKey();
                        Payment payment = entry.getValue();
                        if (rows.containsKey(shipmentId)) continue;
                        data.add(Map.of("shipment_id", shipmentId, "tracking_code", "VD" + shipmentId,
                                "payment_id", shipmentId + 10, "assignment_id", payment.assignmentId,
                                "shipper_id", 1, "shipper_name", "Shipper 1", "amount", payment.amount,
                                "recorded_at", Timestamp.valueOf(NOW)));
                    }
                    return result(data);
                }
                if (sql.contains("FROM dbo.assignments AS a")) {
                    Map<String, Object> delivered = Map.of("assignment_id", id + 100,
                            "shipper_id", id == 2 ? secondShipperId : 1,
                            "shipper_name", "Shipper 1", "vehicle_id", 1, "plate_number", "TEST-1",
                            "assigned_at", Timestamp.valueOf(NOW), "ended_at", Timestamp.valueOf(NOW),
                            "assignment_status", assignmentStatus, "end_reason", "DELIVERED");
                    if (oldUnassignedHistory && id == 2) {
                        return result(List.of(Map.of("assignment_id", 50, "shipper_id", 1,
                                "shipper_name", "Old shipper", "vehicle_id", 1, "plate_number", "OLD",
                                "assigned_at", Timestamp.valueOf(NOW), "ended_at", Timestamp.valueOf(NOW),
                                "assignment_status", "CLOSED", "end_reason", "UNASSIGNED"), delivered));
                    }
                    return result(List.of(delivered));
                }
                if (sql.contains("SELECT 1 FROM dbo.payments")) {
                    return result(rows.containsKey(id) ? List.of(Map.of("1", 1)) : List.of());
                }
                if (sql.contains("SELECT payment_id, assignment_id, amount FROM dbo.payments")) {
                    boolean isCollected = "COD_COLLECTED".equals(args.get(2));
                    Payment payment = (isCollected ? collected : rows).get(id);
                    return result(payment == null ? List.of() : List.of(Map.of(
                            "payment_id", id + (isCollected ? 10 : 20),
                            "assignment_id", payment.assignmentId, "amount", payment.amount)));
                }
                if (sql.contains("INSERT INTO dbo.payments")) {
                    insertAttempts++;
                    if (uniqueFailure) throw new SQLException("UQ_payments_shipment_type", "23000", uniqueErrorCode);
                    if (failSecondInsert && insertAttempts == 2) throw new SQLException("offline insert failed", "42000");
                    int shipmentId = (Integer) args.get(1);
                    pending.put(shipmentId, new Payment((Integer) args.get(2), (BigDecimal) args.get(3),
                            (String) args.get(5)));
                    return result(List.of(Map.of("1", shipmentId + 20, "2", Timestamp.valueOf(NOW))));
                }
                throw new UnsupportedOperationException(sql);
            });
        }
        Map<String, Object> shipment(int id) {
            return Map.ofEntries(Map.entry("shipment_id", id), Map.entry("tracking_code", "VD" + id),
                    Map.entry("sender_customer_id", 1), Map.entry("recipient_name", "Recipient"),
                    Map.entry("recipient_phone", "0900000000"), Map.entry("pickup_address", "A"),
                    Map.entry("delivery_address", "B"), Map.entry("goods_description", "Parcel"),
                    Map.entry("weight_kg", BigDecimal.ONE), Map.entry("service_type_id", 1),
                    Map.entry("shipping_fee", new BigDecimal("30000")),
                    Map.entry("cod_amount", new BigDecimal(id == 1 ? "12000" : "18000")),
                    Map.entry("status", "DA_GIAO"), Map.entry("created_at", Timestamp.valueOf(NOW)));
        }
        ResultSet result(List<Map<String, Object>> data) {
            final int[] position = {-1};
            return proxy(ResultSet.class, (p, m, a) -> {
                if (m.getName().equals("next")) return ++position[0] < data.size();
                if (m.getName().equals("close")) return null;
                if (m.getName().equals("wasNull")) return false;
                if (m.getName().startsWith("get")) {
                    Object key = a[0];
                    Object value = data.get(position[0]).get(key.toString());
                    return switch (m.getName()) {
                        case "getInt" -> value == null ? 0 : ((Number) value).intValue();
                        case "getBoolean" -> value != null && (Boolean) value;
                        default -> value;
                    };
                }
                throw new UnsupportedOperationException(m.getName());
            });
        }
    }
    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }
}
