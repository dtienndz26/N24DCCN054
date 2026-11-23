package com.courier.ui;

import com.courier.service.AdminSession;
import com.courier.service.PaymentService.CodReconciliationFilter;
import com.courier.service.PaymentService.CodReconciliationView;
import com.courier.service.ReportService;
import com.courier.service.ReportService.DateRange;
import com.courier.service.ReportService.FeeGrouping;
import com.courier.service.ReportService.FeeReport;
import com.courier.service.ReportService.ShipmentReport;
import com.courier.service.ReportService.ShipperPerformance;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.HierarchyEvent;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/** Four read-only reports. Filters and JDBC work run outside the Swing event thread. */
public final class ReportPanel extends JPanel {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final NumberFormat MONEY = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"));
    private final ReportService service;
    private final AdminSession session;
    private final JTabbedPane tabs = new JTabbedPane();
    private final Tab[] pages = new Tab[4];
    private final JComboBox<FeeGrouping> feeGrouping = new JComboBox<>(FeeGrouping.values());
    private final JComboBox<ShipperChoice> codShipper = new JComboBox<>();
    private final JLabel codTotals = new JLabel("Đã thu: —    Đã nộp: —    Còn phải nộp: —");
    private final DefaultTableModel missingModel = model(
            new String[]{"Mã đơn", "Shipper giao", "Ngày giao", "COD chưa xác nhận"},
            new Class<?>[]{String.class, String.class, LocalDateTime.class, BigDecimal.class});
    private boolean initialized;
    private boolean initializing;

    private enum Kind { SHIPMENT, SHIPPER, FEE, COD }
    private record ShipperChoice(Integer id, String name) {
        @Override public String toString() { return name; }
    }

    public ReportPanel(ReportService service, AdminSession session) {
        this.service = Objects.requireNonNull(service);
        this.session = Objects.requireNonNull(session);
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        JLabel title = new JLabel("BÁO CÁO VÀ THỐNG KÊ");
        title.setFont(new Font("Segoe UI", Font.BOLD, 18));
        add(title, BorderLayout.NORTH);

        pages[0] = new Tab(Kind.SHIPMENT, "Ngày tạo vận đơn",
                new String[]{"Mã đơn", "Ngày tạo", "Dịch vụ", "Trạng thái hiện tại", "Phí theo đơn"},
                new Class<?>[]{String.class, LocalDateTime.class, String.class, String.class, BigDecimal.class});
        pages[1] = new Tab(Kind.SHIPPER, "Ngày hoàn tất giao/hoàn",
                new String[]{"Shipper", "Đã giao", "Đã hoàn", "Tổng hoàn tất", "Tỷ lệ thành công"},
                new Class<?>[]{String.class, Integer.class, Integer.class, Integer.class, BigDecimal.class});
        pages[2] = new Tab(Kind.FEE, "Ngày ghi nhận thu phí vận chuyển",
                new String[]{"Nhóm", "Số khoản thu", "Phí đã thu"},
                new Class<?>[]{Object.class, Integer.class, BigDecimal.class});
        pages[3] = new Tab(Kind.COD, "Ngày Admin ghi nhận thu COD",
                new String[]{"Mã đơn", "Shipper giao", "Ngày thu", "Đã thu", "Ngày nộp", "Đã nộp", "Còn phải nộp"},
                new Class<?>[]{String.class, String.class, LocalDateTime.class, BigDecimal.class,
                        LocalDateTime.class, BigDecimal.class, BigDecimal.class});
        tabs.addTab("Vận đơn", pages[0]);
        tabs.addTab("Shipper", pages[1]);
        tabs.addTab("Phí vận chuyển", pages[2]);
        tabs.addTab("COD", pages[3]);
        tabs.addChangeListener(event -> {
            if (initialized && isShowing()) {
                Tab selected = pages[tabs.getSelectedIndex()];
                if (!selected.loaded && !selected.busy) selected.load();
            }
        });
        add(tabs, BorderLayout.CENTER);
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) {
                if (!initialized && !initializing) initializeDates();
                else if (initialized) {
                    Tab selected = pages[tabs.getSelectedIndex()];
                    if (!selected.loaded && !selected.busy) selected.load();
                }
            }
        });
    }

    private final class Tab extends JPanel {
        private final Kind kind;
        private final JTextField from = new JTextField(10);
        private final JTextField to = new JTextField(10);
        private final JButton run = new JButton("Xem báo cáo");
        private final JLabel message = new JLabel("Chọn khoảng ngày để xem.");
        private final JLabel summary = new JLabel(" ");
        private final DefaultTableModel rows;
        private final JTable table;
        private FeeGrouping displayedGrouping = FeeGrouping.DAY;
        private boolean busy;
        private boolean loaded;

        Tab(Kind kind, String dateMeaning, String[] headers, Class<?>[] classes) {
            this.kind = kind;
            setLayout(new BorderLayout(6, 6));
            JPanel north = new JPanel(new BorderLayout(2, 2));
            north.add(new JLabel("Kỳ lọc: " + dateMeaning + " — gồm cả ngày đến"), BorderLayout.NORTH);
            JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
            filters.add(new JLabel("Từ ngày:"));
            filters.add(from);
            filters.add(new JLabel("Đến ngày:"));
            filters.add(to);
            if (kind == Kind.FEE) {
                filters.add(new JLabel("Nhóm:"));
                filters.add(feeGrouping);
                feeGrouping.setRenderer((list, value, index, selected, focus) -> {
                    JLabel label = new JLabel(switch (value == null ? FeeGrouping.DAY : value) {
                        case DAY -> "Theo ngày";
                        case MONTH -> "Theo tháng";
                        case SERVICE -> "Theo dịch vụ";
                    });
                    label.setOpaque(true);
                    label.setBackground(selected ? list.getSelectionBackground() : list.getBackground());
                    label.setForeground(selected ? list.getSelectionForeground() : list.getForeground());
                    return label;
                });
            }
            if (kind == Kind.COD) {
                codShipper.addItem(new ShipperChoice(null, "Tất cả shipper"));
                filters.add(new JLabel("Shipper:"));
                filters.add(codShipper);
            }
            filters.add(run);
            run.addActionListener(event -> load());
            north.add(filters, BorderLayout.CENTER);
            north.add(summary, BorderLayout.SOUTH);
            add(north, BorderLayout.NORTH);
            rows = kind == Kind.FEE ? new DefaultTableModel(headers, 0) {
                @Override public boolean isCellEditable(int row, int column) { return false; }
                @Override public Class<?> getColumnClass(int column) {
                    if (column != 0) return classes[column];
                    return switch (displayedGrouping) {
                        case DAY -> LocalDate.class;
                        case MONTH -> YearMonth.class;
                        case SERVICE -> String.class;
                    };
                }
            } : model(headers, classes);
            table = table(rows);
            if (kind == Kind.SHIPPER) {
                table.getColumnModel().getColumn(4).setCellRenderer(new DefaultTableCellRenderer() {
                    @Override protected void setValue(Object value) {
                        super.setValue(value instanceof BigDecimal rate
                                ? rate.stripTrailingZeros().toPlainString() + "%" : "Chưa có dữ liệu");
                    }
                });
            }
            if (kind == Kind.COD) {
                JPanel tables = new JPanel(new GridLayout(2, 1, 0, 5));
                tables.add(wrap("Đối soát COD", table));
                tables.add(wrap("Đã giao nhưng chưa xác nhận thu COD — không áp dụng kỳ thu",
                        table(missingModel)));
                JPanel body = new JPanel(new BorderLayout());
                body.add(codTotals, BorderLayout.NORTH);
                body.add(tables, BorderLayout.CENTER);
                add(body, BorderLayout.CENTER);
            } else add(wrap("Chi tiết báo cáo", table), BorderLayout.CENTER);
            add(message, BorderLayout.SOUTH);
            DocumentListener filterChanged = new DocumentListener() {
                @Override public void insertUpdate(DocumentEvent event) { changed(); }
                @Override public void removeUpdate(DocumentEvent event) { changed(); }
                @Override public void changedUpdate(DocumentEvent event) { changed(); }
            };
            from.getDocument().addDocumentListener(filterChanged);
            to.getDocument().addDocumentListener(filterChanged);
            if (kind == Kind.FEE) feeGrouping.addActionListener(event -> changed());
            if (kind == Kind.COD) codShipper.addActionListener(event -> changed());
        }

        private void changed() {
            if (initialized && !busy) {
                loaded = false;
                message.setText("Bộ lọc đã thay đổi. Nhấn Xem báo cáo để tải số liệu mới.");
            }
        }

        void load() {
            if (busy || !initialized || !session.isValid() || !isShowing()) return;
            DateRange range;
            try { range = new DateRange(LocalDate.parse(from.getText().trim(), DATE),
                    LocalDate.parse(to.getText().trim(), DATE)); }
            catch (RuntimeException e) {
                message.setText("Khoảng ngày không hợp lệ. Nhập dd/MM/yyyy và từ ngày ≤ đến ngày.");
                return;
            }
            FeeGrouping grouping = (FeeGrouping) feeGrouping.getSelectedItem();
            ShipperChoice choice = (ShipperChoice) codShipper.getSelectedItem();
            Integer shipperId = choice == null ? null : choice.id();
            busy = true;
            run.setEnabled(false);
            from.setEnabled(false);
            to.setEnabled(false);
            if (kind == Kind.FEE) feeGrouping.setEnabled(false);
            if (kind == Kind.COD) codShipper.setEnabled(false);
            message.setText("Đang tải báo cáo...");
            new SwingWorker<Object, Void>() {
                @Override protected Object doInBackground() throws Exception {
                    return switch (kind) {
                        case SHIPMENT -> service.getShipmentReport(range, session);
                        case SHIPPER -> service.getShipperPerformance(range, session);
                        case FEE -> service.getFeeReport(range, grouping, session);
                        case COD -> service.getCodReport(
                                new CodReconciliationFilter(shipperId, range.from(), range.to()), session);
                    };
                }
                @Override protected void done() {
                    busy = false;
                    if (!session.isValid() || !isShowing() || tabs.getSelectedComponent() != Tab.this) {
                        loaded = false;
                        return;
                    }
                    run.setEnabled(true);
                    from.setEnabled(true);
                    to.setEnabled(true);
                    if (kind == Kind.FEE) feeGrouping.setEnabled(true);
                    if (kind == Kind.COD) codShipper.setEnabled(true);
                    try {
                        Object value = get();
                        switch (kind) {
                            case SHIPMENT -> showShipment((ShipmentReport) value);
                            case SHIPPER -> showShipper((ShipperPerformance) value);
                            case FEE -> showFee((FeeReport) value);
                            case COD -> showCod((CodReconciliationView) value);
                        }
                        loaded = true;
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        message.setText("Đã ngắt tải báo cáo.");
                    } catch (ExecutionException e) {
                        Throwable cause = e.getCause();
                        message.setText(cause instanceof SQLException
                                ? "Không thể đọc SQL Server. Dữ liệu đã tải trước đó vẫn được giữ."
                                : cause instanceof ReportService.ReportException
                                || cause instanceof com.courier.service.PaymentService.PaymentException
                                ? cause.getMessage() : "Không thể tải báo cáo. Dữ liệu cũ vẫn được giữ.");
                    }
                }
            }.execute();
        }

        private void showShipment(ShipmentReport report) {
            rows.setRowCount(0);
            for (var row : report.rows()) rows.addRow(new Object[]{row.trackingCode(),
                    row.createdAt(), row.serviceCode(), row.status(), row.shippingFee()});
            summary.setText("Đơn tạo trong kỳ, trạng thái tại thời điểm xem — Tổng: " + report.total()
                    + " | Đã giao: " + report.delivered() + " | Đã hoàn: " + report.returned()
                    + " | Đã hủy: " + report.canceled() + " | Đang xử lý: " + report.processing());
            loaded(report.loadedAt());
        }

        private void showShipper(ShipperPerformance report) {
            rows.setRowCount(0);
            for (var row : report.rows()) rows.addRow(new Object[]{"SP" + row.shipperId()
                    + " — " + row.shipperName(), row.delivered(), row.returned(), row.total(),
                    row.successRate()});
            summary.setText("");
            loaded(report.loadedAt());
        }

        private void showFee(FeeReport report) {
            displayedGrouping = report.grouping();
            rows.setRowCount(0);
            for (var row : report.rows()) rows.addRow(new Object[]{row.group(), row.transactions(), row.amount()});
            summary.setText("Chỉ SHIPPING_FEE đã ghi nhận — " + report.transactions()
                    + " khoản | Tổng phí đã thu: " + money(report.total()));
            loaded(report.loadedAt());
        }

        private void showCod(CodReconciliationView report) {
            rows.setRowCount(0);
            for (var row : report.rows()) rows.addRow(new Object[]{row.trackingCode(),
                    "SP" + row.shipperId() + " — " + row.shipperName(),
                    row.collectionRecordedAt(), row.collectedAmount(), row.remittanceRecordedAt(),
                    row.remittedAmount(), row.pendingAmount()});
            missingModel.setRowCount(0);
            for (var row : report.missingCodRows()) missingModel.addRow(new Object[]{row.trackingCode(),
                    "SP" + row.shipperId() + " — " + row.shipperName(), row.deliveredAt(),
                    row.codAmount()});
            codTotals.setText("COD đã thu: " + money(report.totalCollected())
                    + "    Đã nộp: " + money(report.totalRemitted())
                    + "    Còn phải nộp: " + money(report.totalPending()));
            summary.setText("Kỳ theo ngày ghi nhận thu COD; khoản nộp tính đến lúc xem, kể cả nộp khác ngày.");
            ShipperChoice selected = (ShipperChoice) codShipper.getSelectedItem();
            Integer previous = selected == null ? null : selected.id();
            codShipper.removeAllItems();
            codShipper.addItem(new ShipperChoice(null, "Tất cả shipper"));
            for (var shipper : report.shippers()) codShipper.addItem(
                    new ShipperChoice(shipper.shipperId(), "SP" + shipper.shipperId() + " — " + shipper.name()));
            for (int index = 0; index < codShipper.getItemCount(); index++) {
                if (Objects.equals(previous, codShipper.getItemAt(index).id())) {
                    codShipper.setSelectedIndex(index);
                    break;
                }
            }
            loaded(report.loadedAt());
        }

        private void loaded(LocalDateTime time) {
            message.setText("Cập nhật lúc " + DATE_TIME.format(time)
                    + ". Nhấn Xem báo cáo để làm mới; số liệu có thể thay đổi sau thời điểm tải.");
        }
    }

    private void initializeDates() {
        if (initializing || !session.isValid()) return;
        initializing = true;
        new SwingWorker<LocalDate, Void>() {
            @Override protected LocalDate doInBackground() throws Exception {
                return service.databaseDate(session);
            }
            @Override protected void done() {
                initializing = false;
                if (!session.isValid() || !isShowing()) return;
                try {
                    LocalDate today = get();
                    for (Tab page : pages) {
                        page.from.setText(DATE.format(today.minusDays(6)));
                        page.to.setText(DATE.format(today));
                    }
                    initialized = true;
                    pages[tabs.getSelectedIndex()].load();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    pages[tabs.getSelectedIndex()].message.setText(
                            "Không thể lấy ngày từ SQL Server. Vui lòng thử mở lại Báo cáo.");
                }
            }
        }.execute();
    }

    private static JPanel wrap(String title, JTable table) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(BorderFactory.createTitledBorder(title));
        panel.add(new JScrollPane(table), BorderLayout.CENTER);
        return panel;
    }

    private static DefaultTableModel model(String[] headers, Class<?>[] classes) {
        return new DefaultTableModel(headers, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
            @Override public Class<?> getColumnClass(int column) { return classes[column]; }
        };
    }

    private static JTable table(DefaultTableModel rows) {
        JTable table = new JTable(rows);
        table.setRowHeight(24);
        table.setAutoCreateRowSorter(true);
        table.setFillsViewportHeight(true);
        table.setDefaultRenderer(BigDecimal.class, new DefaultTableCellRenderer() {
            @Override protected void setValue(Object value) {
                super.setValue(value instanceof BigDecimal number ? money(number)
                        : "Chưa có dữ liệu");
            }
        });
        table.setDefaultRenderer(LocalDateTime.class, new DefaultTableCellRenderer() {
            @Override protected void setValue(Object value) {
                super.setValue(value instanceof LocalDateTime time ? DATE_TIME.format(time) : "");
            }
        });
        table.setDefaultRenderer(LocalDate.class, new DefaultTableCellRenderer() {
            @Override protected void setValue(Object value) {
                super.setValue(value instanceof LocalDate date ? DATE.format(date) : "");
            }
        });
        table.setDefaultRenderer(YearMonth.class, new DefaultTableCellRenderer() {
            @Override protected void setValue(Object value) {
                super.setValue(value instanceof YearMonth month ? month.toString() : "");
            }
        });
        return table;
    }

    private static String money(BigDecimal value) { return MONEY.format(value) + " đ"; }
}
