package com.courier.ui;

import com.courier.model.enums.PaymentMethodCode;
import com.courier.model.enums.ShipmentStatus;
import com.courier.service.AdminSession;
import com.courier.service.PaymentService;
import com.courier.service.PaymentService.FeeReceiptCommand;
import com.courier.service.PaymentService.CodCollectionCommand;
import com.courier.service.PaymentService.CodRow;
import com.courier.service.PaymentService.PaymentException;
import com.courier.service.PaymentService.ShippingFeeRow;
import com.courier.service.PaymentService.PendingRemittanceRow;
import com.courier.service.PaymentService.RemittanceItem;
import com.courier.service.PaymentService.CodRemittanceBatchCommand;
import com.courier.service.PaymentService.CodReconciliationFilter;
import com.courier.service.PaymentService.CodReconciliationView;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.event.HierarchyEvent;
import java.sql.SQLException;
import java.time.format.DateTimeFormatter;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;

/** P01 fee receipt screen. All JDBC work runs off the Swing event thread. */
public final class PaymentPanel extends JPanel {
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);
    private final PaymentService service;
    private final AdminSession session;
    private final Callable<List<ShippingFeeRow>> feeRowsLoader;
    private final Callable<List<CodRow>> codRowsLoader;
    private final Callable<List<PendingRemittanceRow>> remittanceRowsLoader;
    private final RemittanceOutcomeReader remittanceOutcomeReader;
    private final ReconciliationLoader reconciliationLoader;
    private List<ShippingFeeRow> rows = List.of();
    private List<CodRow> codRows = List.of();
    private boolean firstLoadStarted;
    private boolean codFirstLoadStarted;
    private boolean remittanceFirstLoadStarted;
    private boolean reconciliationFirstLoadStarted;
    private boolean busy;
    private boolean feeOutcomeUnknown;
    private boolean codOutcomeUnknown;
    private boolean remittanceOutcomeUnknown;
    private boolean refreshAfterWrite;
    private boolean refreshCodAfterWrite;
    private boolean refreshRemittanceAfterWrite;
    private List<RemittanceItem> uncertainRemittanceItems = List.of();
    private List<PendingRemittanceRow> remittanceRows = List.of();
    private final JTabbedPane tabs = new JTabbedPane();

    private final JTextField searchField = new JTextField(18);
    private final JComboBox<PaymentMethodCode> methodBox = new JComboBox<>(PaymentMethodCode.values());
    private final JTextField referenceField = new JTextField(18);
    private final JButton refreshButton = new JButton("Làm mới");
    private final JButton receiveButton = new JButton("Xác nhận đã thu phí");
    private final JLabel detailLabel = new JLabel("Chọn vận đơn để xem số phí đã chốt.");
    private final JLabel statusLabel = new JLabel(" Sẵn sàng");
    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{"Mã vận đơn", "Người gửi", "Trạng thái", "Phí đã chốt", "Thu phí", "Ngày ghi nhận"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable table = new JTable(model);

    private final JTextField codSearchField = new JTextField(18);
    private final JComboBox<PaymentMethodCode> codMethodBox = new JComboBox<>(PaymentMethodCode.values());
    private final JTextField codReferenceField = new JTextField(18);
    private final JButton codRefreshButton = new JButton("Làm mới");
    private final JButton codConfirmButton = new JButton("Xác nhận shipper đã thu COD");
    private final JLabel codDetailLabel = new JLabel("Chọn vận đơn để xem COD đã chốt.");
    private final JLabel codStatusLabel = new JLabel(" Sẵn sàng");
    private final DefaultTableModel codModel = new DefaultTableModel(
            new Object[]{"Mã vận đơn", "Trạng thái", "Shipper giao thành công", "COD đã chốt", "Thu COD", "Ngày ghi nhận"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable codTable = new JTable(codModel);

    private record ShipperChoice(int id, String name) {
        @Override public String toString() { return id == 0 ? name : name + " (SP" + id + ")"; }
    }
    private final JComboBox<ShipperChoice> remittanceShipper = new JComboBox<>();
    private final JTextField remittanceSearch = new JTextField(16);
    private final JButton remittanceRefresh = new JButton("Làm mới");
    private final JComboBox<PaymentMethodCode> remittanceMethod = new JComboBox<>(PaymentMethodCode.values());
    private final JTextField remittanceReference = new JTextField(16);
    private final JButton remittanceConfirm = new JButton("Xác nhận COD đã nộp");
    private final JLabel remittanceTotal = new JLabel("Đã chọn: 0 đơn | Tổng COD: 0 đ");
    private final JLabel remittanceStatus = new JLabel(" Sẵn sàng");
    private final DefaultTableModel remittanceModel = new DefaultTableModel(
            new Object[]{"Chọn", "Mã vận đơn", "Shipper đã giao", "COD đã thu", "Ngày thu", "Nộp COD"}, 0) {
        @Override public Class<?> getColumnClass(int column) { return column == 0 ? Boolean.class : Object.class; }
        @Override public boolean isCellEditable(int row, int column) { return column == 0 && !busy && !remittanceOutcomeUnknown; }
    };
    private final JTable remittanceTable = new JTable(remittanceModel);

    private final JComboBox<ShipperChoice> reconciliationShipper = new JComboBox<>();
    private final JTextField reconciliationFrom = new JTextField(10);
    private final JTextField reconciliationTo = new JTextField(10);
    private final JButton reconciliationQuery = new JButton("Xem đối soát");
    private final JButton reconciliationRefresh = new JButton("Làm mới");
    private final JLabel reconciliationTotals = new JLabel("COD đã thu: 0 đ | Đã nộp: 0 đ | Còn phải nộp: 0 đ");
    private final JLabel reconciliationStatus = new JLabel(" Chọn kỳ thu COD và bấm Xem đối soát.");
    private final DefaultTableModel reconciliationModel = new DefaultTableModel(
            new Object[]{"Mã đơn", "Ngày thu COD", "Shipper đã giao", "Đã thu", "Đã nộp", "Còn nộp", "Ngày nộp"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
        @Override public Class<?> getColumnClass(int column) {
            return switch (column) {
                case 1, 6 -> LocalDateTime.class;
                case 3, 4, 5 -> BigDecimal.class;
                default -> String.class;
            };
        }
    };
    private final JTable reconciliationTable = new JTable(reconciliationModel);
    private final DefaultTableModel missingCodModel = new DefaultTableModel(
            new Object[]{"Mã đơn", "Shipper đã giao", "COD phải thu", "Ngày giao"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
        @Override public Class<?> getColumnClass(int column) {
            return column == 2 ? BigDecimal.class : column == 3 ? LocalDateTime.class : String.class;
        }
    };
    private final JTable missingCodTable = new JTable(missingCodModel);

    public PaymentPanel(PaymentService service, AdminSession session) {
        this(service, session, () -> service.listShippingFeeRows(session),
                () -> service.listCodRows(session), () -> service.listCodPendingRemittance(null, session),
                items -> service.reconcileCodRemittance(items, session),
                filter -> service.getCodReconciliation(filter, session));
    }

    PaymentPanel(PaymentService service, AdminSession session,
                 Callable<List<ShippingFeeRow>> feeRowsLoader,
                 Callable<List<CodRow>> codRowsLoader) {
        this(service, session, feeRowsLoader, codRowsLoader,
                () -> service.listCodPendingRemittance(null, session),
                items -> service.reconcileCodRemittance(items, session),
                filter -> service.getCodReconciliation(filter, session));
    }

    @FunctionalInterface interface RemittanceOutcomeReader {
        PaymentService.RemittanceOutcome read(List<RemittanceItem> items) throws Exception;
    }
    @FunctionalInterface interface ReconciliationLoader {
        CodReconciliationView load(CodReconciliationFilter filter) throws Exception;
    }

    PaymentPanel(PaymentService service, AdminSession session,
                 Callable<List<ShippingFeeRow>> feeRowsLoader,
                 Callable<List<CodRow>> codRowsLoader,
                 Callable<List<PendingRemittanceRow>> remittanceRowsLoader,
                 RemittanceOutcomeReader remittanceOutcomeReader) {
        this(service, session, feeRowsLoader, codRowsLoader, remittanceRowsLoader,
                remittanceOutcomeReader, filter -> service.getCodReconciliation(filter, session));
    }

    PaymentPanel(PaymentService service, AdminSession session,
                 Callable<List<ShippingFeeRow>> feeRowsLoader,
                 Callable<List<CodRow>> codRowsLoader,
                 Callable<List<PendingRemittanceRow>> remittanceRowsLoader,
                 RemittanceOutcomeReader remittanceOutcomeReader,
                 ReconciliationLoader reconciliationLoader) {
        this.service = Objects.requireNonNull(service);
        this.session = Objects.requireNonNull(session);
        this.feeRowsLoader = Objects.requireNonNull(feeRowsLoader);
        this.codRowsLoader = Objects.requireNonNull(codRowsLoader);
        this.remittanceRowsLoader = Objects.requireNonNull(remittanceRowsLoader);
        this.remittanceOutcomeReader = Objects.requireNonNull(remittanceOutcomeReader);
        this.reconciliationLoader = Objects.requireNonNull(reconciliationLoader);
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));

        JLabel title = new JLabel("GHI NHẬN PHÍ VẬN CHUYỂN");
        title.setFont(new Font("Segoe UI", Font.BOLD, 18));
        JPanel feeTab = new JPanel(new BorderLayout(10, 10));
        feeTab.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        JPanel search = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        search.add(new JLabel("Mã vận đơn / người gửi:"));
        search.add(searchField);
        search.add(refreshButton);
        JPanel top = new JPanel(new BorderLayout(0, 10));
        top.add(title, BorderLayout.NORTH);
        top.add(search, BorderLayout.SOUTH);
        feeTab.add(top, BorderLayout.NORTH);

        table.setRowSorter(new TableRowSorter<>(model));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(26);
        table.getTableHeader().setReorderingAllowed(false);
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) updateSelection();
        });
        feeTab.add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel entry = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        entry.add(detailLabel);
        entry.add(new JLabel("Phương thức:"));
        entry.add(methodBox);
        entry.add(new JLabel("Mã tham chiếu:"));
        entry.add(referenceField);
        entry.add(receiveButton);
        JPanel footer = new JPanel(new BorderLayout(0, 6));
        footer.add(entry, BorderLayout.NORTH);
        footer.add(statusLabel, BorderLayout.SOUTH);
        feeTab.add(footer, BorderLayout.SOUTH);

        tabs.addTab("Phí vận chuyển", feeTab);
        tabs.addTab("Thu COD", buildCodTab());
        tabs.addTab("Nộp COD", buildRemittanceTab());
        tabs.addTab("Đối soát COD", buildReconciliationTab());
        tabs.addChangeListener(event -> {
            if (tabs.getSelectedIndex() == 1 && !codFirstLoadStarted && session.isValid()) {
                refreshCod();
            } else if (tabs.getSelectedIndex() == 2 && !remittanceFirstLoadStarted && session.isValid()) {
                refreshRemittance();
            } else if (tabs.getSelectedIndex() == 3 && !reconciliationFirstLoadStarted && session.isValid()) {
                refreshReconciliation();
            }
        });
        add(tabs, BorderLayout.CENTER);

        refreshButton.addActionListener(e -> refresh());
        receiveButton.addActionListener(e -> confirmReceipt());
        methodBox.addActionListener(e -> updateButtons());
        methodBox.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean selected, boolean focused) {
                super.getListCellRendererComponent(list, value, index, selected, focused);
                if (value instanceof PaymentMethodCode code) setText(methodLabel(code));
                return this;
            }
        });
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { filterRows(); }
            @Override public void removeUpdate(DocumentEvent e) { filterRows(); }
            @Override public void changedUpdate(DocumentEvent e) { filterRows(); }
        });
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0
                    && isShowing() && !firstLoadStarted && session.isValid()) {
                firstLoadStarted = true;
                refresh();
            }
        });
        updateButtons();
    }

    private JPanel buildCodTab() {
        JPanel codTab = new JPanel(new BorderLayout(10, 10));
        codTab.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        JLabel title = new JLabel("XÁC NHẬN COD ĐÃ THU");
        title.setFont(new Font("Segoe UI", Font.BOLD, 18));
        JPanel search = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        search.add(new JLabel("Mã vận đơn / shipper:"));
        search.add(codSearchField);
        search.add(codRefreshButton);
        JPanel top = new JPanel(new BorderLayout(0, 10));
        top.add(title, BorderLayout.NORTH);
        top.add(search, BorderLayout.SOUTH);
        codTab.add(top, BorderLayout.NORTH);

        codTable.setRowSorter(new TableRowSorter<>(codModel));
        codTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        codTable.setRowHeight(26);
        codTable.getTableHeader().setReorderingAllowed(false);
        codTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) updateCodSelection();
        });
        codTab.add(new JScrollPane(codTable), BorderLayout.CENTER);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        controls.add(new JLabel("Phương thức:"));
        controls.add(codMethodBox);
        controls.add(new JLabel("Mã tham chiếu:"));
        controls.add(codReferenceField);
        controls.add(codConfirmButton);
        JPanel entry = new JPanel(new BorderLayout(0, 4));
        entry.add(codDetailLabel, BorderLayout.NORTH);
        entry.add(controls, BorderLayout.SOUTH);
        JPanel footer = new JPanel(new BorderLayout(0, 6));
        footer.add(entry, BorderLayout.NORTH);
        footer.add(codStatusLabel, BorderLayout.SOUTH);
        codTab.add(footer, BorderLayout.SOUTH);

        codRefreshButton.addActionListener(e -> refreshCod());
        codConfirmButton.addActionListener(e -> confirmCodCollection());
        codMethodBox.addActionListener(e -> updateButtons());
        codMethodBox.setRenderer(methodRenderer());
        codSearchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { filterCodRows(); }
            @Override public void removeUpdate(DocumentEvent e) { filterCodRows(); }
            @Override public void changedUpdate(DocumentEvent e) { filterCodRows(); }
        });
        return codTab;
    }

    private JPanel buildRemittanceTab() {
        JPanel tab = new JPanel(new BorderLayout(10, 10));
        tab.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        JLabel title = new JLabel("XÁC NHẬN SHIPPER ĐÃ NỘP COD VỀ CHI NHÁNH");
        title.setFont(new Font("Segoe UI", Font.BOLD, 18));
        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filters.add(new JLabel("Shipper:"));
        filters.add(remittanceShipper);
        filters.add(new JLabel("Mã vận đơn:"));
        filters.add(remittanceSearch);
        filters.add(remittanceRefresh);
        JPanel top = new JPanel(new BorderLayout(0, 10));
        top.add(title, BorderLayout.NORTH);
        top.add(filters, BorderLayout.SOUTH);
        tab.add(top, BorderLayout.NORTH);

        remittanceTable.setRowSorter(new TableRowSorter<>(remittanceModel));
        remittanceTable.setRowHeight(26);
        remittanceTable.getTableHeader().setReorderingAllowed(false);
        remittanceModel.addTableModelListener(e -> {
            if (e.getColumn() == 0) updateRemittanceTotal();
        });
        tab.add(new JScrollPane(remittanceTable), BorderLayout.CENTER);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        controls.add(new JLabel("Phương thức:"));
        controls.add(remittanceMethod);
        controls.add(new JLabel("Mã tham chiếu:"));
        controls.add(remittanceReference);
        controls.add(remittanceConfirm);
        JPanel footer = new JPanel(new BorderLayout(0, 5));
        footer.add(remittanceTotal, BorderLayout.NORTH);
        footer.add(controls, BorderLayout.CENTER);
        footer.add(remittanceStatus, BorderLayout.SOUTH);
        tab.add(footer, BorderLayout.SOUTH);

        remittanceMethod.setRenderer(methodRenderer());
        remittanceRefresh.addActionListener(e -> refreshRemittance());
        remittanceConfirm.addActionListener(e -> confirmRemittance());
        remittanceShipper.addActionListener(e -> filterRemittance());
        remittanceSearch.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { filterRemittance(); }
            @Override public void removeUpdate(DocumentEvent e) { filterRemittance(); }
            @Override public void changedUpdate(DocumentEvent e) { filterRemittance(); }
        });
        return tab;
    }

    private JPanel buildReconciliationTab() {
        JPanel tab = new JPanel(new BorderLayout(8, 8));
        tab.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JLabel title = new JLabel("ĐỐI SOÁT COD THEO NGÀY ADMIN GHI NHẬN THU");
        title.setFont(new Font("Segoe UI", Font.BOLD, 17));
        reconciliationShipper.addItem(new ShipperChoice(0, "Tất cả shipper"));
        reconciliationShipper.setPreferredSize(new Dimension(190, 26));
        LocalDate today = LocalDate.now();
        reconciliationFrom.setText(DATE.format(today.withDayOfMonth(1)));
        reconciliationTo.setText(DATE.format(today));
        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        filters.add(new JLabel("Shipper:"));
        filters.add(reconciliationShipper);
        filters.add(new JLabel("Từ ngày thu:"));
        filters.add(reconciliationFrom);
        filters.add(new JLabel("Đến:"));
        filters.add(reconciliationTo);
        filters.add(reconciliationQuery);
        filters.add(reconciliationRefresh);
        JPanel top = new JPanel(new BorderLayout(0, 5));
        top.add(title, BorderLayout.NORTH);
        top.add(filters, BorderLayout.CENTER);
        top.add(new JLabel("Kỳ thu theo COD_COLLECTED; khoản nộp ngày khác vẫn tính vào kỳ thu."),
                BorderLayout.SOUTH);
        tab.add(top, BorderLayout.NORTH);

        reconciliationTable.setRowSorter(new TableRowSorter<>(reconciliationModel));
        reconciliationTable.setDefaultRenderer(BigDecimal.class, moneyRenderer());
        reconciliationTable.setDefaultRenderer(LocalDateTime.class, dateRenderer("Chưa nộp"));
        reconciliationTable.setRowHeight(25);
        reconciliationTable.getTableHeader().setReorderingAllowed(false);
        missingCodTable.setRowSorter(new TableRowSorter<>(missingCodModel));
        missingCodTable.setDefaultRenderer(BigDecimal.class, moneyRenderer());
        missingCodTable.setDefaultRenderer(LocalDateTime.class, dateRenderer("—"));
        missingCodTable.setRowHeight(25);
        missingCodTable.getTableHeader().setReorderingAllowed(false);
        JScrollPane detailScroll = new JScrollPane(reconciliationTable);
        detailScroll.setBorder(BorderFactory.createTitledBorder("COD đã xác nhận thu trong kỳ"));
        JScrollPane missingScroll = new JScrollPane(missingCodTable);
        missingScroll.setBorder(BorderFactory.createTitledBorder(
                "Đã giao — Chưa xác nhận thu COD (không áp dụng kỳ thu bên trên)"));
        JSplitPane tables = new JSplitPane(JSplitPane.VERTICAL_SPLIT, detailScroll, missingScroll);
        tables.setResizeWeight(0.68);
        tables.setDividerLocation(0.68);
        tab.add(tables, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(0, 4));
        footer.add(reconciliationTotals, BorderLayout.NORTH);
        footer.add(reconciliationStatus, BorderLayout.SOUTH);
        tab.add(footer, BorderLayout.SOUTH);
        reconciliationQuery.addActionListener(e -> refreshReconciliation());
        reconciliationRefresh.addActionListener(e -> refreshReconciliation());
        reconciliationShipper.addActionListener(e -> markReconciliationFilterChanged());
        DocumentListener changed = new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { markReconciliationFilterChanged(); }
            @Override public void removeUpdate(DocumentEvent e) { markReconciliationFilterChanged(); }
            @Override public void changedUpdate(DocumentEvent e) { markReconciliationFilterChanged(); }
        };
        reconciliationFrom.getDocument().addDocumentListener(changed);
        reconciliationTo.getDocument().addDocumentListener(changed);
        return tab;
    }

    private void markReconciliationFilterChanged() {
        if (reconciliationFirstLoadStarted && !busy) {
            reconciliationStatus.setText(" Bộ lọc đã đổi. Bấm Xem đối soát để tải số liệu mới.");
        }
    }

    private void refreshReconciliation() {
        if (busy || !session.isValid()) return;
        final LocalDate from;
        final LocalDate to;
        try {
            from = LocalDate.parse(reconciliationFrom.getText().trim(), DATE);
            to = LocalDate.parse(reconciliationTo.getText().trim(), DATE);
            if (from.isAfter(to)) throw new IllegalArgumentException("Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.");
        } catch (java.time.format.DateTimeParseException e) {
            reconciliationStatus.setText(" Ngày không hợp lệ; nhập theo dd/MM/yyyy.");
            return;
        } catch (IllegalArgumentException e) {
            reconciliationStatus.setText(" " + e.getMessage());
            return;
        }
        ShipperChoice choice = (ShipperChoice) reconciliationShipper.getSelectedItem();
        Integer shipperId = choice == null || choice.id() == 0 ? null : choice.id();
        CodReconciliationFilter filter = new CodReconciliationFilter(shipperId, from, to);
        reconciliationFirstLoadStarted = true;
        runTask(reconciliationStatus, "Đang tải đối soát COD...",
                () -> reconciliationLoader.load(filter), this::showReconciliation, false);
    }

    private void showReconciliation(CodReconciliationView view) {
        reconciliationModel.setRowCount(0);
        for (var row : view.rows()) {
            reconciliationModel.addRow(new Object[]{row.trackingCode(), row.collectionRecordedAt(),
                    row.shipperName() + " (SP" + row.shipperId() + ")", row.collectedAmount(),
                    row.remittedAmount(), row.pendingAmount(), row.remittanceRecordedAt()});
        }
        missingCodModel.setRowCount(0);
        for (var row : view.missingCodRows()) {
            missingCodModel.addRow(new Object[]{row.trackingCode(), row.shipperName() + " (SP" + row.shipperId() + ")",
                    row.codAmount(), row.deliveredAt()});
        }
        Integer previousId = reconciliationShipper.getSelectedItem() instanceof ShipperChoice selected
                ? selected.id() : 0;
        reconciliationShipper.removeAllItems();
        reconciliationShipper.addItem(new ShipperChoice(0, "Tất cả shipper"));
        for (var option : view.shippers()) {
            reconciliationShipper.addItem(new ShipperChoice(option.shipperId(), option.name()));
        }
        for (int i = 0; i < reconciliationShipper.getItemCount(); i++) {
            if (reconciliationShipper.getItemAt(i).id() == previousId) {
                reconciliationShipper.setSelectedIndex(i);
                break;
            }
        }
        reconciliationTotals.setText("COD đã thu: " + money(view.totalCollected()) + " | Đã nộp: "
                + money(view.totalRemitted()) + " | Còn phải nộp: " + money(view.totalPending()));
        reconciliationStatus.setText(" Đã tải " + view.rows().size() + " khoản thu; "
                + view.missingCodRows().size() + " đơn chưa xác nhận thu. Lúc " + DATE_TIME.format(view.loadedAt()) + ".");
    }

    private static String money(BigDecimal amount) {
        return java.text.NumberFormat.getIntegerInstance(java.util.Locale.forLanguageTag("vi-VN"))
                .format(amount) + " đ";
    }

    private static DefaultTableCellRenderer moneyRenderer() {
        return new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable table, Object value,
                    boolean selected, boolean focused, int row, int column) {
                super.getTableCellRendererComponent(table, value, selected, focused, row, column);
                setHorizontalAlignment(SwingConstants.RIGHT);
                setText(value instanceof BigDecimal amount ? money(amount) : "");
                return this;
            }
        };
    }

    private static DefaultTableCellRenderer dateRenderer(String emptyText) {
        return new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable table, Object value,
                    boolean selected, boolean focused, int row, int column) {
                super.getTableCellRendererComponent(table, value, selected, focused, row, column);
                setText(value instanceof LocalDateTime date ? DATE_TIME.format(date) : emptyText);
                return this;
            }
        };
    }

    private void refresh() {
        if (busy || !session.isValid()) return;
        runTask(statusLabel, "Đang tải danh sách phí...", feeRowsLoader::call, loaded -> {
            feeOutcomeUnknown = false;
            rows = loaded;
            model.setRowCount(0);
            for (ShippingFeeRow row : rows) {
                model.addRow(new Object[]{row.trackingCode(), row.senderName(), statusLabel(row.status()),
                        row.shippingFee(), row.alreadyRecorded() ? "Đã thu" : "Chưa thu",
                        row.recordedAt() == null ? "" : DATE_TIME.format(row.recordedAt())});
            }
            updateSelection();
            statusLabel.setText(" " + rows.size() + " vận đơn");
            if (refreshAfterWrite) {
                refreshAfterWrite = false;
                JOptionPane.showMessageDialog(this, "Đã lưu khoản thu phí.",
                        "Thanh toán", JOptionPane.INFORMATION_MESSAGE);
            }
        }, refreshAfterWrite);
    }

    private void refreshCod() {
        if (busy || !session.isValid()) return;
        codFirstLoadStarted = true;
        runTask(codStatusLabel, "Đang tải danh sách COD...", codRowsLoader::call, loaded -> {
            codOutcomeUnknown = false;
            codRows = loaded;
            codModel.setRowCount(0);
            for (CodRow row : codRows) {
                codModel.addRow(new Object[]{row.trackingCode(), statusLabel(row.status()),
                        row.deliveredShipperName() == null ? "Chưa xác định" : row.deliveredShipperName(),
                        row.codAmount(), row.alreadyCollected() ? "Đã thu" : "Chưa thu",
                        row.recordedAt() == null ? "" : DATE_TIME.format(row.recordedAt())});
            }
            updateCodSelection();
            codStatusLabel.setText(" " + codRows.size() + " vận đơn");
            if (refreshCodAfterWrite) {
                refreshCodAfterWrite = false;
                JOptionPane.showMessageDialog(this, "Đã lưu khoản thu COD.",
                        "Thanh toán", JOptionPane.INFORMATION_MESSAGE);
            }
        }, refreshCodAfterWrite);
    }

    private record RemittanceLoad(List<PendingRemittanceRow> rows,
                                  PaymentService.RemittanceOutcome outcome) { }

    private void refreshRemittance() {
        if (busy || !session.isValid()) return;
        remittanceFirstLoadStarted = true;
        List<RemittanceItem> toReconcile = remittanceOutcomeUnknown ? uncertainRemittanceItems : List.of();
        runTask(remittanceStatus, "Đang tải danh sách nộp COD...", () -> {
            PaymentService.RemittanceOutcome outcome = toReconcile.isEmpty() ? null
                    : remittanceOutcomeReader.read(toReconcile);
            return new RemittanceLoad(remittanceRowsLoader.call(), outcome);
        }, loaded -> {
            remittanceRows = loaded.rows();
            remittanceOutcomeUnknown = false;
            uncertainRemittanceItems = List.of();
            remittanceModel.setRowCount(0);
            for (PendingRemittanceRow row : remittanceRows) {
                remittanceModel.addRow(new Object[]{false, row.trackingCode(), row.shipperName(),
                        row.amount(), DATE_TIME.format(row.collectedAt()), "Chưa nộp"});
            }
            Integer previousId = remittanceShipper.getSelectedItem() instanceof ShipperChoice choice
                    ? choice.id() : null;
            LinkedHashMap<Integer, String> shippers = new LinkedHashMap<>();
            for (PendingRemittanceRow row : remittanceRows) shippers.putIfAbsent(row.shipperId(), row.shipperName());
            remittanceShipper.removeAllItems();
            for (var shipper : shippers.entrySet()) {
                remittanceShipper.addItem(new ShipperChoice(shipper.getKey(), shipper.getValue()));
            }
            if (previousId != null) {
                for (int i = 0; i < remittanceShipper.getItemCount(); i++) {
                    if (remittanceShipper.getItemAt(i).id() == previousId) {
                        remittanceShipper.setSelectedIndex(i);
                        break;
                    }
                }
            }
            filterRemittance();
            String detail = loaded.outcome() == null ? "" : loaded.outcome() == PaymentService.RemittanceOutcome.APPLIED
                    ? " | Lô trước đã được ghi nhận" : " | Lô trước chưa được ghi nhận";
            remittanceStatus.setText(" " + remittanceRows.size() + " đơn chưa nộp" + detail);
            if (refreshRemittanceAfterWrite) {
                refreshRemittanceAfterWrite = false;
                JOptionPane.showMessageDialog(this, "Đã ghi nhận shipper nộp COD về chi nhánh.",
                        "Thanh toán", JOptionPane.INFORMATION_MESSAGE);
            }
        }, refreshRemittanceAfterWrite);
    }

    private void filterRemittance() {
        @SuppressWarnings("unchecked")
        TableRowSorter<DefaultTableModel> sorter =
                (TableRowSorter<DefaultTableModel>) remittanceTable.getRowSorter();
        if (sorter == null) return;
        for (int i = 0; i < remittanceModel.getRowCount(); i++) remittanceModel.setValueAt(false, i, 0);
        ShipperChoice choice = (ShipperChoice) remittanceShipper.getSelectedItem();
        String text = remittanceSearch.getText().trim();
        sorter.setRowFilter(new RowFilter<DefaultTableModel, Integer>() {
            @Override public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> entry) {
                int index = entry.getIdentifier();
                if (index < 0 || index >= remittanceRows.size()) return false;
                PendingRemittanceRow row = remittanceRows.get(index);
                return choice != null && row.shipperId() == choice.id()
                        && row.trackingCode().toLowerCase(java.util.Locale.ROOT)
                        .contains(text.toLowerCase(java.util.Locale.ROOT));
            }
        });
        updateRemittanceTotal();
    }

    private List<PendingRemittanceRow> selectedRemittanceRows() {
        List<PendingRemittanceRow> selected = new ArrayList<>();
        for (int view = 0; view < remittanceTable.getRowCount(); view++) {
            int modelIndex = remittanceTable.convertRowIndexToModel(view);
            if (Boolean.TRUE.equals(remittanceModel.getValueAt(modelIndex, 0))) {
                selected.add(remittanceRows.get(modelIndex));
            }
        }
        return selected;
    }

    private void updateRemittanceTotal() {
        List<PendingRemittanceRow> selected = selectedRemittanceRows();
        BigDecimal total = selected.stream().map(PendingRemittanceRow::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        remittanceTotal.setText("Đã chọn: " + selected.size() + " đơn | Tổng COD: " + total + " đ");
        updateButtons();
    }

    private void confirmRemittance() {
        List<PendingRemittanceRow> selected = selectedRemittanceRows();
        ShipperChoice shipper = (ShipperChoice) remittanceShipper.getSelectedItem();
        PaymentMethodCode method = (PaymentMethodCode) remittanceMethod.getSelectedItem();
        if (selected.isEmpty() || shipper == null || busy || remittanceOutcomeUnknown) return;
        if (!referenceIsValid(method, remittanceReference, remittanceStatus)) return;
        String reference = remittanceReference.getText().trim();
        if (reference.isEmpty()) reference = null;
        BigDecimal total = selected.stream().map(PendingRemittanceRow::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        StringBuilder message = new StringBuilder("Xác nhận shipper đã nộp COD về chi nhánh?\n")
                .append("Shipper: ").append(shipper).append("\nSố vận đơn: ").append(selected.size()).append('\n');
        for (PendingRemittanceRow row : selected) {
            message.append(row.trackingCode()).append(": ").append(row.amount()).append(" đ\n");
        }
        message.append("Tổng: ").append(total).append(" đ\nPhương thức: ").append(methodLabel(method));
        if (reference != null) message.append("\nMã tham chiếu: ").append(reference);
        JTextArea details = new JTextArea(message.toString(), Math.min(16, selected.size() + 6), 42);
        details.setEditable(false);
        details.setLineWrap(true);
        details.setWrapStyleWord(true);
        if (JOptionPane.showConfirmDialog(this, new JScrollPane(details), "Xác nhận nộp COD",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE) != JOptionPane.OK_OPTION) return;
        List<RemittanceItem> items = selected.stream()
                .map(row -> new RemittanceItem(row.shipmentId(), row.collectedPaymentId())).toList();
        CodRemittanceBatchCommand command = new CodRemittanceBatchCommand(shipper.id(), items, method, reference);
        uncertainRemittanceItems = items;
        runTask(remittanceStatus, "Đang ghi nhận nộp COD...",
                () -> service.recordCodRemittanceBatch(command, session), result -> {
                    refreshRemittanceAfterWrite = true;
                    remittanceStatus.setText(" Đã lưu. Đang làm mới danh sách...");
                    refreshRemittance();
                }, true);
    }

    private void filterRows() {
        if (!(table.getRowSorter() instanceof TableRowSorter<?> sorter)) return;
        String text = searchField.getText().trim();
        sorter.setRowFilter(text.isEmpty() ? null : RowFilter.regexFilter("(?i)" + java.util.regex.Pattern.quote(text)));
    }

    private void filterCodRows() {
        if (!(codTable.getRowSorter() instanceof TableRowSorter<?> sorter)) return;
        String text = codSearchField.getText().trim();
        sorter.setRowFilter(text.isEmpty() ? null : RowFilter.regexFilter("(?i)" + java.util.regex.Pattern.quote(text)));
    }

    private ShippingFeeRow selectedRow() {
        int view = table.getSelectedRow();
        int index = view < 0 ? -1 : table.convertRowIndexToModel(view);
        return index >= 0 && index < rows.size() ? rows.get(index) : null;
    }

    private CodRow selectedCodRow() {
        int view = codTable.getSelectedRow();
        int index = view < 0 ? -1 : codTable.convertRowIndexToModel(view);
        return index >= 0 && index < codRows.size() ? codRows.get(index) : null;
    }

    private void updateSelection() {
        ShippingFeeRow row = selectedRow();
        if (row == null) detailLabel.setText("Chọn vận đơn để xem số phí đã chốt.");
        else if (row.alreadyRecorded()) detailLabel.setText("Vận đơn " + row.trackingCode()
                + " đã thu phí bằng " + methodLabel(row.method())
                + (row.referenceCode() == null ? "." : " | Mã tham chiếu: " + row.referenceCode()));
        else if (!PaymentService.canRecordShippingFee(row)) detailLabel.setText("Chưa thể thu phí cho vận đơn "
                + row.trackingCode() + ": " + ineligibleReason(row));
        else detailLabel.setText("Phí vận đơn " + row.trackingCode() + ": " + row.shippingFee());
        updateButtons();
    }

    private void updateCodSelection() {
        CodRow row = selectedCodRow();
        if (row == null) codDetailLabel.setText("Chọn vận đơn để xem COD đã chốt.");
        else if (row.alreadyCollected()) codDetailLabel.setText("Vận đơn " + row.trackingCode()
                + " đã ghi nhận thu COD bằng " + methodLabel(row.method())
                + (row.referenceCode() == null ? "." : " | Mã tham chiếu: " + row.referenceCode()));
        else if (!PaymentService.canRecordCod(row)) codDetailLabel.setText("Chưa thể ghi nhận COD cho vận đơn "
                + row.trackingCode() + ": " + ineligibleCodReason(row));
        else codDetailLabel.setText("COD vận đơn " + row.trackingCode() + " do "
                + row.deliveredShipperName() + " thu: " + row.codAmount());
        updateButtons();
    }

    private void updateButtons() {
        boolean canSave = !busy && !feeOutcomeUnknown && !codOutcomeUnknown
                && !remittanceOutcomeUnknown && session.isValid()
                && PaymentService.canRecordShippingFee(selectedRow());
        receiveButton.setEnabled(canSave);
        codConfirmButton.setEnabled(!busy && !feeOutcomeUnknown && !codOutcomeUnknown
                && !remittanceOutcomeUnknown && session.isValid()
                && PaymentService.canRecordCod(selectedCodRow()));
        remittanceConfirm.setEnabled(!busy && !feeOutcomeUnknown && !codOutcomeUnknown
                && !remittanceOutcomeUnknown && session.isValid() && !selectedRemittanceRows().isEmpty());
        refreshButton.setEnabled(!busy && session.isValid());
        codRefreshButton.setEnabled(!busy && session.isValid());
        remittanceRefresh.setEnabled(!busy && session.isValid());
        remittanceShipper.setEnabled(!busy && session.isValid());
        remittanceSearch.setEnabled(!busy && session.isValid());
        remittanceTable.setEnabled(!busy && session.isValid());
        remittanceMethod.setEnabled(!busy && session.isValid());
        remittanceReference.setEnabled(!busy && session.isValid());
        reconciliationQuery.setEnabled(!busy && session.isValid());
        reconciliationRefresh.setEnabled(!busy && session.isValid());
        reconciliationShipper.setEnabled(!busy && session.isValid());
        reconciliationFrom.setEnabled(!busy && session.isValid());
        reconciliationTo.setEnabled(!busy && session.isValid());
        searchField.setEnabled(!busy && session.isValid());
        table.setEnabled(!busy && session.isValid());
        methodBox.setEnabled(!busy && session.isValid());
        referenceField.setEnabled(!busy && session.isValid());
        codSearchField.setEnabled(!busy && session.isValid());
        codTable.setEnabled(!busy && session.isValid());
        codMethodBox.setEnabled(!busy && session.isValid());
        codReferenceField.setEnabled(!busy && session.isValid());
    }

    private void confirmReceipt() {
        ShippingFeeRow row = selectedRow();
        PaymentMethodCode method = (PaymentMethodCode) methodBox.getSelectedItem();
        if (row == null || method == null || !PaymentService.canRecordShippingFee(row)) return;
        if (!referenceIsValid(method, referenceField, statusLabel)) return;
        String reference = referenceField.getText().trim();
        String message = "Ghi nhận đã thu phí vận chuyển?\n"
                + "Người gửi: " + row.senderName() + " → Chi nhánh\nVận đơn: " + row.trackingCode()
                + "\nSố tiền đã chốt: " + row.shippingFee() + "\nPhương thức: " + methodLabel(method)
                + (reference.isEmpty() ? "" : "\nMã tham chiếu: " + reference);
        if (JOptionPane.showConfirmDialog(this, message, "Xác nhận thu phí",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE) != JOptionPane.OK_OPTION) return;
        FeeReceiptCommand command = new FeeReceiptCommand(row.shipmentId(), method, referenceField.getText());
        runTask(statusLabel, "Đang ghi nhận khoản thu...", () -> service.recordShippingFee(command, session), result -> {
            refreshAfterWrite = true;
            statusLabel.setText(" Đã lưu. Đang làm mới danh sách...");
            refresh();
        }, true);
    }

    private void confirmCodCollection() {
        CodRow row = selectedCodRow();
        PaymentMethodCode method = (PaymentMethodCode) codMethodBox.getSelectedItem();
        if (row == null || method == null || !PaymentService.canRecordCod(row)
                || row.deliveredAssignmentId() == null) return;
        if (!referenceIsValid(method, codReferenceField, codStatusLabel)) return;
        String reference = codReferenceField.getText().trim();
        String message = "Xác nhận shipper đã thu COD?\n"
                + "Người nhận → Shipper giao thành công: "
                + row.deliveredShipperName() + "\nVận đơn: " + row.trackingCode()
                + "\nSố COD đã chốt: " + row.codAmount()
                + "\nPhương thức: " + methodLabel(method)
                + (reference.isEmpty() ? "" : "\nMã tham chiếu: " + reference);
        if (JOptionPane.showConfirmDialog(this, message, "Xác nhận thu COD",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE) != JOptionPane.OK_OPTION) return;
        CodCollectionCommand command = new CodCollectionCommand(row.shipmentId(),
                row.deliveredAssignmentId(), method, codReferenceField.getText());
        runTask(codStatusLabel, "Đang ghi nhận thu COD...", () -> service.recordCodCollection(command, session), result -> {
            refreshCodAfterWrite = true;
            codStatusLabel.setText(" Đã lưu. Đang làm mới danh sách...");
            refreshCod();
        }, true);
    }

    private boolean referenceIsValid(PaymentMethodCode method, JTextField field, JLabel status) {
        try {
            PaymentService.validateReference(method, field.getText());
            return true;
        } catch (PaymentException e) {
            status.setText(" " + e.getMessage());
            field.requestFocusInWindow();
            return false;
        }
    }

    private <T> void runTask(String message, ThrowingSupplier<T> task,
                             java.util.function.Consumer<T> onSuccess, boolean afterWrite) {
        runTask(statusLabel, message, task, onSuccess, afterWrite);
    }

    private <T> void runTask(JLabel taskStatus, String message, ThrowingSupplier<T> task,
                             java.util.function.Consumer<T> onSuccess, boolean afterWrite) {
        busy = true;
        taskStatus.setText(" " + message);
        updateButtons();
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return task.get(); }
            @Override protected void done() {
                busy = false;
                if (!isDisplayable() || !session.isValid()) return;
                try {
                    onSuccess.accept(get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    showError(taskStatus, e, afterWrite);
                } catch (CancellationException | ExecutionException e) {
                    showError(taskStatus, e instanceof ExecutionException ? e.getCause() : e, afterWrite);
                } finally {
                    updateButtons();
                    if (!busy && !codFirstLoadStarted && tabs.getSelectedIndex() == 1
                            && session.isValid()) refreshCod();
                    if (!busy && !remittanceFirstLoadStarted && tabs.getSelectedIndex() == 2
                            && session.isValid()) refreshRemittance();
                    if (!busy && !reconciliationFirstLoadStarted && tabs.getSelectedIndex() == 3
                            && session.isValid()) refreshReconciliation();
                }
            }
        }.execute();
    }

    private void showError(JLabel taskStatus, Throwable failure, boolean afterWrite) {
        if (taskStatus == reconciliationStatus) {
            String message = failure instanceof PaymentException payment ? payment.getMessage()
                    : failure instanceof SQLException ? "Không thể đọc đối soát từ SQL Server."
                    : "Không thể tải đối soát COD.";
            reconciliationStatus.setText(" Lỗi tải; dữ liệu cũ đang hiển thị. " + message);
            return;
        }
        if (taskStatus == remittanceStatus) {
            showRemittanceError(failure, afterWrite);
            return;
        }
        String message;
        boolean codTab = taskStatus == codStatusLabel;
        boolean refreshFailedAfterWrite = codTab ? refreshCodAfterWrite : refreshAfterWrite;
        if (refreshFailedAfterWrite) {
            message = codTab
                    ? "Đã lưu khoản thu COD, nhưng chưa tải lại được danh sách. Bấm Làm mới để kiểm tra; đừng ghi lại khoản này."
                    : "Đã lưu khoản thu phí, nhưng chưa tải lại được danh sách. Bấm Làm mới để kiểm tra; đừng ghi lại khoản này.";
            if (codTab) refreshCodAfterWrite = false;
            else refreshAfterWrite = false;
        } else if (failure instanceof PaymentException payment) {
            if (PaymentService.OUTCOME_UNKNOWN.equals(payment.getCode())) {
                if (codTab) codOutcomeUnknown = true;
                else feeOutcomeUnknown = true;
            }
            message = payment.getMessage();
        } else if (failure instanceof SQLException) {
            message = "Không thể truy cập SQL Server. Kiểm tra kết nối rồi bấm Làm mới.";
        } else if (afterWrite) {
            message = "Không xác định được kết quả ghi. Hãy bấm Làm mới để kiểm tra trước khi thao tác tiếp.";
            if (codTab) codOutcomeUnknown = true;
            else feeOutcomeUnknown = true;
        } else {
            message = codTab ? "Không thể tải danh sách COD. Vui lòng thử Làm mới."
                    : "Không thể tải danh sách phí. Vui lòng thử Làm mới.";
        }
        if (afterWrite && !feeOutcomeUnknown && !codOutcomeUnknown && !refreshFailedAfterWrite)
            message = "Chưa ghi được khoản thu. " + message;
        taskStatus.setText(" " + message);
        JOptionPane.showMessageDialog(this, message, "Thanh toán", JOptionPane.WARNING_MESSAGE);
    }

    private void showRemittanceError(Throwable failure, boolean afterWrite) {
        String message;
        if (refreshRemittanceAfterWrite) {
            refreshRemittanceAfterWrite = false;
            message = "Đã ghi nhận nộp COD, nhưng chưa tải lại được danh sách. Bấm Làm mới; đừng ghi lại lô này.";
        } else if (failure instanceof PaymentException payment) {
            if (PaymentService.OUTCOME_UNKNOWN.equals(payment.getCode())) remittanceOutcomeUnknown = true;
            message = payment.getMessage();
        } else if (afterWrite) {
            remittanceOutcomeUnknown = true;
            message = "Không rõ kết quả nộp COD. Làm mới tab Nộp COD để đối chiếu từng đơn; không tự ghi lại.";
        } else if (failure instanceof SQLException) {
            message = "Không thể tải dữ liệu nộp COD từ SQL Server. Vui lòng thử Làm mới.";
        } else {
            message = "Không thể đối chiếu lô COD. Vui lòng kiểm tra dữ liệu trước khi ghi tiếp.";
        }
        remittanceStatus.setText(" " + message);
        JOptionPane.showMessageDialog(this, message, "Thanh toán", JOptionPane.WARNING_MESSAGE);
    }

    private static String methodLabel(PaymentMethodCode code) {
        if (code == null) return "";
        return switch (code) {
            case CASH -> "Tiền mặt";
            case BANK_TRANSFER -> "Chuyển khoản";
            case E_WALLET -> "Ví điện tử";
        };
    }

    private static ListCellRenderer<? super PaymentMethodCode> methodRenderer() {
        return new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean selected, boolean focused) {
                super.getListCellRendererComponent(list, value, index, selected, focused);
                if (value instanceof PaymentMethodCode code) setText(methodLabel(code));
                return this;
            }
        };
    }

    private static String ineligibleReason(ShippingFeeRow row) {
        if (row.alreadyRecorded()) return "đã được ghi nhận trước đó";
        if (row.shippingFee() == null || row.shippingFee().signum() <= 0) return "phí đã chốt không lớn hơn 0";
        return switch (row.status()) {
            case CHO_PHAN_CONG, DA_PHAN_CONG, DA_HUY -> "trạng thái " + statusLabel(row.status())
                    + " không cho phép ghi nhận";
            default -> "dữ liệu vận đơn cần được tải lại";
        };
    }

    private static String ineligibleCodReason(CodRow row) {
        if (row.alreadyCollected()) return "đã được ghi nhận trước đó";
        if (row.status() != ShipmentStatus.DA_GIAO) return "trạng thái chưa phải Đã giao";
        if (row.codAmount() == null || row.codAmount().signum() <= 0) return "COD đã chốt không lớn hơn 0";
        if (row.deliveredAssignmentCount() == 0) return "không có lần phân công giao thành công";
        if (row.deliveredAssignmentCount() != 1 || row.deliveredAssignmentId() == null)
            return "dữ liệu có nhiều lần giao thành công, cần kiểm tra";
        return "dữ liệu vận đơn cần được tải lại";
    }

    private static String statusLabel(ShipmentStatus status) {
        return switch (status) {
            case CHO_PHAN_CONG -> "Chờ phân công";
            case DA_PHAN_CONG -> "Đã phân công";
            case DA_LAY_HANG -> "Đã lấy hàng";
            case DANG_GIAO -> "Đang giao";
            case DA_GIAO -> "Đã giao";
            case GIAO_THAT_BAI -> "Giao thất bại";
            case CHO_HOAN_HANG -> "Chờ hoàn hàng";
            case DA_HOAN_HANG -> "Đã hoàn hàng";
            case DA_HUY -> "Đã hủy";
        };
    }

    @FunctionalInterface private interface ThrowingSupplier<T> { T get() throws Exception; }
}
