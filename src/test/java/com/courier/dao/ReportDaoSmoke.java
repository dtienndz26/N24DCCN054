package com.courier.dao;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Checks the real P06 DAO SQL and JDBC resource ownership without a database. */
public final class ReportDaoSmoke {
    private static int checks;
    private ReportDaoSmoke() { }

    public static void main(String[] args) throws Exception {
        Spy spy = new Spy();
        ReportDAO dao = new ReportDAO();
        try (Connection conn = spy.connection()) {
            LocalDateTime from = LocalDateTime.of(2026, 11, 17, 0, 0);
            LocalDateTime to = LocalDateTime.of(2026, 11, 23, 0, 0);
            check(dao.databaseNow(conn).equals(LocalDateTime.of(2026, 11, 22, 12, 0)),
                    "Dashboard date comes from SQL Server");
            check(dao.dashboardNumbers(conn, from, to).fees().signum() == 0,
                    "empty fee total defaults to zero");
            check(dao.pendingAssignments(conn).isEmpty() && dao.failedDeliveries(conn).isEmpty(),
                    "empty work lists");
            check(dao.shipmentRows(conn, from, to).isEmpty(), "empty shipment report");
            check(dao.completionRows(conn, from, to).isEmpty(), "empty performance report");
            check(dao.shippers(conn).isEmpty(), "empty shipper list");
            check(dao.feeRows(conn, from, to).isEmpty(), "empty fee report");
        }
        check(spy.openedStatements == spy.closedStatements
                && spy.openedResults == spy.closedResults && spy.closedConnections == 1,
                "all PreparedStatement, ResultSet and Connection resources closed");
        check(spy.sql.size() == 8, "eight read-only SQL statements");
        for (String sql : spy.sql) {
            String upper = sql.toUpperCase();
            check(upper.startsWith("SELECT") || upper.startsWith("WITH"), "SQL is SELECT-only");
            check(!upper.contains("NOLOCK") && !upper.contains("INSERT ")
                    && !upper.contains("UPDATE ") && !upper.contains("DELETE "),
                    "no dirty reads or DML");
        }
        String dashboard = spy.sql.get(1);
        check(dashboard.contains("created_at >= ?") && dashboard.contains("status = 'DANG_GIAO'")
                        && dashboard.contains("COUNT_BIG(DISTINCT shipment_id)")
                        && dashboard.contains("transaction_type = 'SHIPPING_FEE'"),
                "dashboard KPI grains and time columns");
        check(spy.parameterCounts.get(1) == 6, "dashboard binds three day ranges");
        check(spy.sql.get(2).contains("status = 'CHO_PHAN_CONG'")
                        && spy.sql.get(3).contains("status = 'GIAO_THAT_BAI'")
                        && spy.sql.get(3).contains("tracking_id DESC"), "work lists use current status and latest failure");
        check(spy.sql.get(4).contains("s.created_at >= ?")
                        && spy.sql.get(4).contains("s.created_at < ?"), "shipment period uses creation time");
        check(spy.sql.get(5).contains("t.changed_at >= ?")
                        && spy.sql.get(5).contains("a.status = 'COMPLETED'")
                        && spy.sql.get(5).contains("ROW_NUMBER()"),
                "performance uses terminal event and historical completed assignment");
        check(spy.sql.get(7).contains("p.transaction_type = 'SHIPPING_FEE'")
                        && spy.sql.get(7).contains("p.recorded_at >= ?"),
                "fee report excludes COD and filters receipt date");
        check(spy.parameterCounts.get(4) == 2 && spy.parameterCounts.get(5) == 2
                        && spy.parameterCounts.get(7) == 2, "period endpoints use bound parameters");
        check(spy.parameters.get(4).get(0).toLocalDateTime().equals(LocalDateTime.of(2026, 11, 17, 0, 0))
                        && spy.parameters.get(4).get(1).toLocalDateTime()
                        .equals(LocalDateTime.of(2026, 11, 23, 0, 0)),
                "inclusive date range binds next midnight as exclusive upper bound");
        System.out.println("P06 ReportDaoSmoke PASS: " + checks + " checks; no SQL Server access.");
    }

    private static final class Spy {
        List<String> sql = new ArrayList<>();
        List<Integer> parameterCounts = new ArrayList<>();
        List<List<Timestamp>> parameters = new ArrayList<>();
        int openedStatements, closedStatements, openedResults, closedResults, closedConnections;
        Connection connection() {
            return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{Connection.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "prepareStatement" -> statement((String) args[0]);
                        case "close" -> { closedConnections++; yield null; }
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }
        PreparedStatement statement(String query) {
            int index = sql.size();
            sql.add(query);
            parameterCounts.add(0);
            parameters.add(new ArrayList<>());
            openedStatements++;
            return (PreparedStatement) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{PreparedStatement.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "setTimestamp" -> {
                            parameterCounts.set(index, parameterCounts.get(index) + 1);
                            parameters.get(index).add((Timestamp) args[1]);
                            yield null;
                        }
                        case "executeQuery" -> result(query);
                        case "close" -> { closedStatements++; yield null; }
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }
        ResultSet result(String query) {
            openedResults++;
            final boolean[] first = {true};
            boolean singleton = query.contains("SYSDATETIME()") || query.contains("created_count");
            return (ResultSet) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{ResultSet.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "next" -> {
                            boolean value = singleton && first[0];
                            first[0] = false;
                            yield value;
                        }
                        case "getTimestamp" -> Timestamp.valueOf(LocalDateTime.of(2026, 11, 22, 12, 0));
                        case "getLong" -> 0L;
                        case "getBigDecimal" -> BigDecimal.ZERO;
                        case "close" -> { closedResults++; yield null; }
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }
}
