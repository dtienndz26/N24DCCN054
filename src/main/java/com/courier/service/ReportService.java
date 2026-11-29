package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.AdminDAO;
import com.courier.dao.ReportDAO;
import com.courier.dao.ReportDAO.CompletionRow;
import com.courier.dao.ReportDAO.FeeRow;
import com.courier.dao.ReportDAO.ShipmentRow;
import com.courier.model.enums.ShipmentStatus;
import com.courier.service.PaymentService.CodReconciliationFilter;
import com.courier.service.PaymentService.CodReconciliationView;
import com.courier.service.PaymentService.PaymentException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** Validates read filters and derives report totals from one set of detail rows. */
public class ReportService {
    public static final String VALIDATION_ERROR = "VALIDATION_ERROR";
    public static final String SESSION_INVALID = "SESSION_INVALID";
    public static final String DATA_CONFLICT = "DATA_CONFLICT";

    public record DateRange(LocalDate from, LocalDate to) {
        public DateRange {
            // DATETIME2 cannot bind year 10000 as the exclusive end of 9999-12-31.
            if (from == null || to == null || from.getYear() < 1
                    || to.isAfter(LocalDate.of(9999, 12, 30)) || from.isAfter(to)) {
                throw new IllegalArgumentException("Khoảng ngày không hợp lệ.");
            }
        }
        public LocalDateTime start() { return from.atStartOfDay(); }
        public LocalDateTime endExclusive() { return to.plusDays(1).atStartOfDay(); }
    }
    public enum FeeGrouping { DAY, MONTH, SERVICE }
    public record DashboardView(LocalDate reportDate, long createdToday, long inTransit,
                                long deliveredToday, BigDecimal feesToday,
                                List<ReportDAO.WorkRow> pending, List<ReportDAO.WorkRow> failed,
                                LocalDateTime loadedAt) { }
    public record ShipmentReport(DateRange range, List<ShipmentRow> rows,
                                 int total, int delivered, int returned, int canceled,
                                 int processing, LocalDateTime loadedAt) { }
    public record ShipperPerformanceRow(int shipperId, String shipperName, int delivered,
                                        int returned, int total, BigDecimal successRate) { }
    public record ShipperPerformance(DateRange range, List<ShipperPerformanceRow> rows,
                                     LocalDateTime loadedAt) { }
    public record FeeGroupRow(Object group, int transactions, BigDecimal amount) { }
    public record FeeReport(DateRange range, FeeGrouping grouping, List<FeeGroupRow> rows,
                            int transactions, BigDecimal total, LocalDateTime loadedAt) { }

    public static final class ReportException extends Exception {
        private final String code;
        public ReportException(String code, String message) { super(message); this.code = code; }
        public String getCode() { return code; }
    }

    @FunctionalInterface public interface ConnectionProvider { Connection open() throws SQLException; }

    private final ReportDAO reports;
    private final AdminDAO admins;
    private final PaymentService payments;
    private final ConnectionProvider connections;

    public ReportService() {
        this(new ReportDAO(), new AdminDAO(), new PaymentService(), ConnectionFactory::getConnection);
    }

    public ReportService(ReportDAO reports, AdminDAO admins, PaymentService payments,
                         ConnectionProvider connections) {
        this.reports = Objects.requireNonNull(reports);
        this.admins = Objects.requireNonNull(admins);
        this.payments = Objects.requireNonNull(payments);
        this.connections = Objects.requireNonNull(connections);
    }

    /** Uses SQL Server local time rather than the desktop clock. */
    public LocalDate databaseDate(AdminSession session) throws SQLException, ReportException {
        requireSession(session);
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            return reports.databaseNow(conn).toLocalDate();
        }
    }

    public DashboardView getDashboard(AdminSession session) throws SQLException, ReportException {
        requireSession(session);
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            LocalDateTime now = reports.databaseNow(conn);
            LocalDate date = now.toLocalDate();
            var counts = reports.dashboardNumbers(conn, date.atStartOfDay(),
                    date.plusDays(1).atStartOfDay());
            if (counts.created() < 0 || counts.inTransit() < 0 || counts.delivered() < 0
                    || counts.fees() == null || counts.fees().signum() < 0) {
                throw error(DATA_CONFLICT, "Dữ liệu Dashboard không nhất quán.");
            }
            return new DashboardView(date, counts.created(), counts.inTransit(), counts.delivered(),
                    counts.fees(), reports.pendingAssignments(conn), reports.failedDeliveries(conn), now);
        }
    }

    public ShipmentReport getShipmentReport(DateRange range, AdminSession session)
            throws SQLException, ReportException {
        requireSession(session);
        requireRange(range);
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            List<ShipmentRow> rows = reports.shipmentRows(conn, range.start(), range.endExclusive());
            int delivered = 0, returned = 0, canceled = 0, processing = 0;
            HashSet<Integer> ids = new HashSet<>();
            for (ShipmentRow row : rows) {
                if (!ids.add(row.shipmentId())) throw error(DATA_CONFLICT, "Vận đơn bị lặp trong báo cáo.");
                ShipmentStatus status;
                try { status = ShipmentStatus.valueOf(row.status()); }
                catch (RuntimeException e) { throw error(DATA_CONFLICT, "Trạng thái vận đơn không hợp lệ."); }
                switch (status) {
                    case DA_GIAO -> delivered++;
                    case DA_HOAN_HANG -> returned++;
                    case DA_HUY -> canceled++;
                    default -> processing++;
                }
            }
            return new ShipmentReport(range, rows, rows.size(), delivered, returned,
                    canceled, processing, reports.databaseNow(conn));
        }
    }

    public ShipperPerformance getShipperPerformance(DateRange range, AdminSession session)
            throws SQLException, ReportException {
        requireSession(session);
        requireRange(range);
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            Map<Integer, int[]> counts = new LinkedHashMap<>();
            Map<Integer, String> names = new LinkedHashMap<>();
            for (var shipper : reports.shippers(conn)) {
                counts.put(shipper.shipperId(), new int[2]);
                names.put(shipper.shipperId(), shipper.name());
            }
            HashSet<Integer> shipments = new HashSet<>();
            for (CompletionRow row : reports.completionRows(conn, range.start(), range.endExclusive())) {
                if (!shipments.add(row.shipmentId()) || row.assignmentId() == null
                        || row.shipperId() == null || !counts.containsKey(row.shipperId())) {
                    throw error(DATA_CONFLICT, "Lịch sử hoàn tất hoặc phân công không nhất quán.");
                }
                int[] shipperCounts = counts.get(row.shipperId());
                if ("DA_GIAO".equals(row.status())) shipperCounts[0]++;
                else if ("DA_HOAN_HANG".equals(row.status())) shipperCounts[1]++;
                else throw error(DATA_CONFLICT, "Trạng thái hoàn tất không hợp lệ.");
            }
            List<ShipperPerformanceRow> rows = new ArrayList<>();
            for (var entry : counts.entrySet()) {
                int delivered = entry.getValue()[0], returned = entry.getValue()[1];
                int total = delivered + returned;
                BigDecimal rate = total == 0 ? null : BigDecimal.valueOf(delivered)
                        .multiply(BigDecimal.valueOf(100))
                        .divide(BigDecimal.valueOf(total), 1, RoundingMode.HALF_UP);
                rows.add(new ShipperPerformanceRow(entry.getKey(), names.get(entry.getKey()),
                        delivered, returned, total, rate));
            }
            return new ShipperPerformance(range, List.copyOf(rows), reports.databaseNow(conn));
        }
    }

    public FeeReport getFeeReport(DateRange range, FeeGrouping grouping, AdminSession session)
            throws SQLException, ReportException {
        requireSession(session);
        requireRange(range);
        if (grouping == null) throw error(VALIDATION_ERROR, "Chọn cách nhóm phí vận chuyển.");
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            Map<Comparable<?>, FeeAccumulator> groups = new TreeMap<>((a, b) -> {
                @SuppressWarnings("unchecked") Comparable<Object> left = (Comparable<Object>) a;
                return left.compareTo(b);
            });
            BigDecimal total = BigDecimal.ZERO;
            int transactions = 0;
            HashSet<Integer> paymentsSeen = new HashSet<>();
            for (FeeRow row : reports.feeRows(conn, range.start(), range.endExclusive())) {
                if (!paymentsSeen.add(row.paymentId()) || row.amount() == null
                        || row.amount().signum() <= 0 || row.recordedAt() == null
                        || row.serviceCode() == null) {
                    throw error(DATA_CONFLICT, "Dữ liệu phí vận chuyển không nhất quán.");
                }
                Comparable<?> key = switch (grouping) {
                    case DAY -> row.recordedAt().toLocalDate();
                    case MONTH -> YearMonth.from(row.recordedAt());
                    case SERVICE -> row.serviceCode();
                };
                FeeAccumulator group = groups.computeIfAbsent(key, ignored -> new FeeAccumulator());
                group.count++;
                group.amount = group.amount.add(row.amount());
                transactions++;
                total = total.add(row.amount());
            }
            List<FeeGroupRow> rows = new ArrayList<>();
            groups.forEach((key, value) -> rows.add(new FeeGroupRow(key, value.count, value.amount)));
            return new FeeReport(range, grouping, List.copyOf(rows), transactions, total,
                    reports.databaseNow(conn));
        }
    }

    /** The P05 service remains the only source of COD reconciliation rules. */
    public CodReconciliationView getCodReport(CodReconciliationFilter filter, AdminSession session)
            throws SQLException, PaymentException {
        return payments.getCodReconciliation(filter, session);
    }

    private static final class FeeAccumulator {
        int count;
        BigDecimal amount = BigDecimal.ZERO;
    }

    private static void requireRange(DateRange range) throws ReportException {
        if (range == null) throw error(VALIDATION_ERROR, "Chọn khoảng ngày hợp lệ.");
    }
    private static void requireSession(AdminSession session) throws ReportException {
        if (session == null || !session.isValid()) throw error(SESSION_INVALID, "Phiên Admin không hợp lệ.");
    }
    private void verifyAdmin(Connection conn, AdminSession session) throws SQLException, ReportException {
        if (!session.isValid() || !admins.isActiveById(conn, session.getAdminId())) {
            throw error(SESSION_INVALID, "Phiên Admin không còn hoạt động.");
        }
    }
    private static ReportException error(String code, String message) {
        return new ReportException(code, message);
    }
}
