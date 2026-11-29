package com.courier.service;

import com.courier.dao.AdminDAO;
import com.courier.dao.ReportDAO;
import com.courier.dao.ReportDAO.CompletionRow;
import com.courier.dao.ReportDAO.DashboardNumbers;
import com.courier.dao.ReportDAO.FeeRow;
import com.courier.dao.ReportDAO.ShipmentRow;
import com.courier.dao.ReportDAO.ShipperOption;
import com.courier.dao.ReportDAO.WorkRow;
import com.courier.service.ReportService.DateRange;
import com.courier.service.ReportService.FeeGrouping;
import com.courier.service.ReportService.ReportException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Offline projections and aggregation; never connects to SQL Server. */
public final class ReportServiceSmoke {
    private static int checks;
    private ReportServiceSmoke() { }

    public static void main(String[] args) throws Exception {
        FakeData data = new FakeData();
        FakeConnection jdbc = new FakeConnection();
        ReportService service = new ReportService(data, new AdminDAO(), new PaymentService(), jdbc::open);
        AdminSession admin = new AdminSession(1, "offline-admin");
        var dashboard = service.getDashboard(admin);
        check(dashboard.reportDate().equals(LocalDate.of(2026, 11, 22)), "database date defines today");
        check(dashboard.createdToday() == 5 && dashboard.inTransit() == 2
                        && dashboard.deliveredToday() == 1, "four dashboard counts use distinct meanings");
        check(dashboard.feesToday().compareTo(money(45000)) == 0, "dashboard fee excludes COD");
        check(dashboard.pending().size() == 1 && dashboard.failed().size() == 1,
                "pending and failed work are separate");

        DateRange range = new DateRange(LocalDate.of(2026, 11, 17), LocalDate.of(2026, 11, 22));
        var shipment = service.getShipmentReport(range, admin);
        check(shipment.total() == 5 && shipment.delivered() == 1 && shipment.returned() == 1
                        && shipment.canceled() == 1 && shipment.processing() == 2,
                "shipment current statuses partition creation-period rows");
        check(data.start.equals(range.start()) && data.end.equals(range.endExclusive()),
                "end date is inclusive through next-midnight exclusive bound");
        var performance = service.getShipperPerformance(range, admin);
        check(performance.rows().get(0).delivered() == 1 && performance.rows().get(0).returned() == 1
                        && performance.rows().get(0).successRate().compareTo(money(50)) == 0,
                "historical shipper 1 success rate");
        check(performance.rows().get(1).delivered() == 1
                        && performance.rows().get(1).successRate().compareTo(money(100)) == 0,
                "delivered assignment attributed to shipper 2, not former shipper");
        check(performance.rows().get(2).successRate() == null,
                "zero completed shipments have no percentage");
        var day = service.getFeeReport(range, FeeGrouping.DAY, admin);
        check(day.transactions() == 3 && day.total().compareTo(money(85000)) == 0
                        && day.rows().size() == 2, "fees sum only payment rows within filter");
        var month = service.getFeeReport(range, FeeGrouping.MONTH, admin);
        check(month.rows().size() == 1 && month.rows().getFirst().amount().compareTo(money(85000)) == 0,
                "partial-month filter does not add outside payments");
        var serviceGroups = service.getFeeReport(range, FeeGrouping.SERVICE, admin);
        check(serviceGroups.rows().size() == 2 && serviceGroups.total().compareTo(money(85000)) == 0,
                "fee service grouping preserves total");
        var emptyFees = service.getFeeReport(new DateRange(LocalDate.of(2026, 10, 1),
                LocalDate.of(2026, 10, 2)), FeeGrouping.DAY, admin);
        check(emptyFees.rows().isEmpty() && emptyFees.transactions() == 0
                        && emptyFees.total().signum() == 0, "empty fee period has zero total");
        check(jdbc.opened == jdbc.closed && jdbc.statements == jdbc.closedStatements
                        && jdbc.results == jdbc.closedResults, "admin JDBC resources close after reads");

        try { new DateRange(range.to(), range.from()); throw new AssertionError("reversed range"); }
        catch (IllegalArgumentException expected) { check(true, "invalid range rejected"); }
        try { new DateRange(LocalDate.of(9999, 12, 31), LocalDate.of(9999, 12, 31));
            throw new AssertionError("SQL Server upper bound overflow"); }
        catch (IllegalArgumentException expected) { check(true, "DATETIME2 end bound stays in range"); }
        int before = jdbc.opened;
        try { service.getFeeReport(range, null, admin); throw new AssertionError("null grouping"); }
        catch (ReportException expected) {
            check(ReportService.VALIDATION_ERROR.equals(expected.getCode()), "invalid grouping rejected");
        }
        check(jdbc.opened == before, "validation precedes JDBC");
        jdbc.adminActive = false;
        try { service.getDashboard(admin); throw new AssertionError("inactive admin"); }
        catch (ReportException expected) {
            check(ReportService.SESSION_INVALID.equals(expected.getCode()), "inactive Admin rejected");
        }
        jdbc.adminActive = true;
        admin.invalidate();
        before = jdbc.opened;
        try { service.getDashboard(admin); throw new AssertionError("logged out admin"); }
        catch (ReportException expected) {
            check(ReportService.SESSION_INVALID.equals(expected.getCode()), "logged-out session rejected");
        }
        check(jdbc.opened == before, "logged-out session opens no connection");

        admin = new AdminSession(1, "offline-admin");
        data.duplicateCompletion = true;
        try { service.getShipperPerformance(range, admin); throw new AssertionError("duplicate completion"); }
        catch (ReportException expected) {
            check(ReportService.DATA_CONFLICT.equals(expected.getCode()), "duplicate shipment cannot inflate performance");
        }
        data.duplicateCompletion = false;
        data.missingAssignment = true;
        try { service.getShipperPerformance(range, admin); throw new AssertionError("missing assignment"); }
        catch (ReportException expected) {
            check(ReportService.DATA_CONFLICT.equals(expected.getCode()),
                    "terminal event without delivered/returned assignment is rejected");
        }
        data.missingAssignment = false;
        data.duplicateFee = true;
        try { service.getFeeReport(range, FeeGrouping.DAY, admin); throw new AssertionError("duplicate fee"); }
        catch (ReportException expected) {
            check(ReportService.DATA_CONFLICT.equals(expected.getCode()), "duplicate payment cannot inflate revenue");
        }
        data.duplicateFee = false;
        jdbc.sqlFailure = true;
        try { service.getDashboard(admin); throw new AssertionError("SQL failure"); }
        catch (SQLException expected) { check("08S01".equals(expected.getSQLState()), "technical SQLState preserved"); }
        check(jdbc.opened == jdbc.closed && jdbc.statements == jdbc.closedStatements
                        && jdbc.results == jdbc.closedResults, "resources close after failure");
        System.out.println("P06 ReportServiceSmoke PASS: " + checks + " checks; no SQL Server access.");
    }

    private static final class FakeData extends ReportDAO {
        LocalDateTime start, end;
        boolean duplicateCompletion, duplicateFee, missingAssignment;
        @Override public LocalDateTime databaseNow(Connection conn) {
            return LocalDateTime.of(2026, 11, 22, 12, 0);
        }
        @Override public DashboardNumbers dashboardNumbers(Connection conn, LocalDateTime from,
                                                             LocalDateTime to) {
            check(from.equals(LocalDate.of(2026, 11, 22).atStartOfDay())
                    && to.equals(LocalDate.of(2026, 11, 23).atStartOfDay()), "Dashboard DB-day bounds");
            return new DashboardNumbers(5, 2, 1, money(45000));
        }
        @Override public List<WorkRow> pendingAssignments(Connection conn) {
            return List.of(new WorkRow(1, "VD1", "A", databaseNow(conn), null, null, "CHO_PHAN_CONG"));
        }
        @Override public List<WorkRow> failedDeliveries(Connection conn) {
            return List.of(new WorkRow(2, "VD2", "B", databaseNow(conn), databaseNow(conn),
                    "Vắng nhà", "GIAO_THAT_BAI"));
        }
        @Override public List<ShipmentRow> shipmentRows(Connection conn, LocalDateTime from,
                                                         LocalDateTime to) {
            start = from; end = to;
            return List.of(shipment(1, "DA_GIAO"), shipment(2, "DA_HOAN_HANG"),
                    shipment(3, "DA_HUY"), shipment(4, "CHO_PHAN_CONG"), shipment(5, "DANG_GIAO"));
        }
        private ShipmentRow shipment(int id, String status) {
            return new ShipmentRow(id, "VD" + id, LocalDateTime.of(2026, 11, 17, 10, 0),
                    "STANDARD", status, money(30000));
        }
        @Override public List<ShipperOption> shippers(Connection conn) {
            return List.of(new ShipperOption(1, "A"), new ShipperOption(2, "B"),
                    new ShipperOption(3, "C"));
        }
        @Override public List<CompletionRow> completionRows(Connection conn, LocalDateTime from,
                                                              LocalDateTime to) {
            var first = new CompletionRow(1, 10, from.plusHours(1), "DA_GIAO",
                    missingAssignment ? null : 100, missingAssignment ? null : 2, "B");
            var second = new CompletionRow(2, 11, from.plusHours(2), "DA_HOAN_HANG", 101, 1, "A");
            var third = new CompletionRow(3, 12, from.plusHours(3), "DA_GIAO", 102, 1, "A");
            return duplicateCompletion ? List.of(first, second, third, first)
                    : List.of(first, second, third);
        }
        @Override public List<FeeRow> feeRows(Connection conn, LocalDateTime from,
                                              LocalDateTime to) {
            var rows = List.of(new FeeRow(1, LocalDateTime.of(2026, 11, 17, 10, 0),
                            "STANDARD", money(30000)),
                    new FeeRow(2, LocalDateTime.of(2026, 11, 22, 9, 0), "EXPRESS", money(45000)),
                    new FeeRow(3, LocalDateTime.of(2026, 11, 22, 10, 0), "STANDARD", money(10000)),
                    new FeeRow(4, LocalDateTime.of(2026, 12, 1, 10, 0), "STANDARD", money(50000)));
            var selected = rows.stream().filter(row -> !row.recordedAt().isBefore(from)
                    && row.recordedAt().isBefore(to)).toList();
            return duplicateFee ? List.of(selected.get(0), selected.get(1), selected.get(0)) : selected;
        }
    }

    private static final class FakeConnection {
        int opened, closed, statements, closedStatements, results, closedResults;
        boolean adminActive = true, sqlFailure;
        Connection open() {
            opened++;
            return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{Connection.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "prepareStatement" -> statement();
                        case "close" -> { closed++; yield null; }
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }
        PreparedStatement statement() {
            statements++;
            return (PreparedStatement) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{PreparedStatement.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "setInt" -> null;
                        case "executeQuery" -> {
                            if (sqlFailure) throw new SQLException("offline network failure", "08S01", 0);
                            yield result();
                        }
                        case "close" -> { closedStatements++; yield null; }
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }
        ResultSet result() {
            results++;
            final boolean[] first = {true};
            return (ResultSet) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{ResultSet.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "next" -> { boolean answer = first[0]; first[0] = false; yield answer; }
                        case "getBoolean" -> adminActive;
                        case "close" -> { closedResults++; yield null; }
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }
    }

    private static BigDecimal money(long value) { return BigDecimal.valueOf(value); }
    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }
}
