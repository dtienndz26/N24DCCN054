package com.courier.ui;

import com.courier.dao.ReportDAO.WorkRow;
import com.courier.service.AdminSession;
import com.courier.service.ReportService;
import com.courier.service.ReportService.DashboardView;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.HierarchyEvent;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/** Current SQL Server dashboard. Data loads only while this CardLayout card is visible. */
public final class DashboardPanel extends JPanel {
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final NumberFormat MONEY = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"));
    private final ReportService service;
    private final AdminSession session;
    private final JButton refresh = new JButton("Làm mới");
    private final JLabel created = new JLabel("—");
    private final JLabel inTransit = new JLabel("—");
    private final JLabel delivered = new JLabel("—");
    private final JLabel fees = new JLabel("—");
    private final JLabel status = new JLabel("Chọn Dashboard để tải dữ liệu.");
    private final DefaultTableModel pendingModel = model("Mã đơn", "Người nhận", "Ngày tạo", "Trạng thái");
    private final DefaultTableModel failedModel = model("Mã đơn", "Ngày lỗi", "Lý do", "Trạng thái");
    private boolean firstLoadStarted;
    private boolean busy;

    public DashboardPanel(ReportService service, AdminSession session) {
        this.service = Objects.requireNonNull(service);
        this.session = Objects.requireNonNull(session);
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        JPanel header = new JPanel(new BorderLayout());
        JLabel title = new JLabel("TỔNG QUAN");
        title.setFont(new Font("Segoe UI", Font.BOLD, 18));
        header.add(title, BorderLayout.WEST);
        header.add(refresh, BorderLayout.EAST);
        refresh.addActionListener(event -> load());
        add(header, BorderLayout.NORTH);

        JPanel center = new JPanel(new BorderLayout(8, 8));
        JPanel kpis = new JPanel(new GridLayout(1, 4, 8, 0));
        kpis.add(kpi("Đơn tạo hôm nay", created));
        kpis.add(kpi("Đang giao hiện tại", inTransit));
        kpis.add(kpi("Giao thành công hôm nay", delivered));
        kpis.add(kpi("Phí đã thu hôm nay", fees));
        center.add(kpis, BorderLayout.NORTH);
        JPanel tables = new JPanel(new GridLayout(2, 1, 0, 8));
        tables.add(table("Chờ phân công — 20 đơn mới nhất", pendingModel));
        tables.add(table("Giao thất bại cần xử lý — 20 đơn mới nhất", failedModel));
        center.add(tables, BorderLayout.CENTER);
        add(center, BorderLayout.CENTER);
        add(status, BorderLayout.SOUTH);
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0
                    && isShowing() && !firstLoadStarted) load();
        });
    }

    private static JPanel kpi(String caption, JLabel value) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(BorderFactory.createTitledBorder(caption));
        value.setFont(new Font("Segoe UI", Font.BOLD, 20));
        panel.add(value, BorderLayout.CENTER);
        return panel;
    }

    private static JPanel table(String title, DefaultTableModel model) {
        JTable table = new JTable(model);
        table.setRowHeight(25);
        table.setAutoCreateRowSorter(true);
        table.setFillsViewportHeight(true);
        table.setDefaultRenderer(LocalDateTime.class, new DefaultTableCellRenderer() {
            @Override protected void setValue(Object value) {
                super.setValue(value instanceof LocalDateTime time ? DATE_TIME.format(time) : "");
            }
        });
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(BorderFactory.createTitledBorder(title));
        panel.add(new JScrollPane(table), BorderLayout.CENTER);
        return panel;
    }

    private static DefaultTableModel model(String... headers) {
        return new DefaultTableModel(headers, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
            @Override public Class<?> getColumnClass(int column) {
                return column == 2 && "Ngày tạo".equals(getColumnName(column))
                        || column == 1 && "Ngày lỗi".equals(getColumnName(column))
                        ? LocalDateTime.class : String.class;
            }
        };
    }

    private void load() {
        if (busy || !session.isValid() || !isDisplayable()) return;
        busy = true;
        firstLoadStarted = true;
        refresh.setEnabled(false);
        status.setText("Đang tải Dashboard...");
        new SwingWorker<DashboardView, Void>() {
            @Override protected DashboardView doInBackground() throws Exception {
                return service.getDashboard(session);
            }
            @Override protected void done() {
                busy = false;
                if (!session.isValid() || !isShowing()) {
                    firstLoadStarted = false;
                    return;
                }
                refresh.setEnabled(true);
                try { showData(get()); }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    status.setText("Đã ngắt tải Dashboard.");
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    status.setText(cause instanceof SQLException
                            ? "Không thể tải Dashboard từ SQL Server. Dữ liệu cũ vẫn được giữ."
                            : cause instanceof ReportService.ReportException reportError
                            ? reportError.getMessage() : "Không thể tải Dashboard. Dữ liệu cũ vẫn được giữ.");
                }
            }
        }.execute();
    }

    private void showData(DashboardView view) {
        created.setText(Long.toString(view.createdToday()));
        inTransit.setText(Long.toString(view.inTransit()));
        delivered.setText(Long.toString(view.deliveredToday()));
        fees.setText(formatMoney(view.feesToday()));
        replace(pendingModel, view.pending(), false);
        replace(failedModel, view.failed(), true);
        status.setText("Ngày báo cáo: " + view.reportDate().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                + " • Cập nhật lúc " + DATE_TIME.format(view.loadedAt())
                + " • Xem menu Vận đơn/Điều phối/Theo dõi để xử lý.");
    }

    private static void replace(DefaultTableModel model, List<WorkRow> rows, boolean failed) {
        model.setRowCount(0);
        for (WorkRow row : rows) {
            if (failed) model.addRow(new Object[]{row.trackingCode(), row.failedAt(),
                    row.failureNote() == null ? "" : row.failureNote(), row.status()});
            else model.addRow(new Object[]{row.trackingCode(), row.recipientName(),
                    row.createdAt(), row.status()});
        }
    }

    private static String formatMoney(BigDecimal amount) { return MONEY.format(amount) + " đ"; }
}
