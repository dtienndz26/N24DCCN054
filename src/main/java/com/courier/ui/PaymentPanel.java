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
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.event.HierarchyEvent;
import java.sql.SQLException;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;

/** P01 fee receipt screen. All JDBC work runs off the Swing event thread. */
public final class PaymentPanel extends JPanel {
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private final PaymentService service;
    private final AdminSession session;
    private final Callable<List<ShippingFeeRow>> feeRowsLoader;
    private final Callable<List<CodRow>> codRowsLoader;
    private List<ShippingFeeRow> rows = List.of();
    private List<CodRow> codRows = List.of();
    private boolean firstLoadStarted;
    private boolean codFirstLoadStarted;
    private boolean busy;
    private boolean feeOutcomeUnknown;
    private boolean codOutcomeUnknown;
    private boolean refreshAfterWrite;
    private boolean refreshCodAfterWrite;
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

    public PaymentPanel(PaymentService service, AdminSession session) {
        this(service, session, () -> service.listShippingFeeRows(session),
                () -> service.listCodRows(session));
    }

    PaymentPanel(PaymentService service, AdminSession session,
                 Callable<List<ShippingFeeRow>> feeRowsLoader,
                 Callable<List<CodRow>> codRowsLoader) {
        this.service = Objects.requireNonNull(service);
        this.session = Objects.requireNonNull(session);
        this.feeRowsLoader = Objects.requireNonNull(feeRowsLoader);
        this.codRowsLoader = Objects.requireNonNull(codRowsLoader);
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
        tabs.addChangeListener(event -> {
            if (tabs.getSelectedIndex() == 1 && !codFirstLoadStarted && session.isValid()) {
                refreshCod();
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
        boolean canSave = !busy && !feeOutcomeUnknown && !codOutcomeUnknown && session.isValid()
                && PaymentService.canRecordShippingFee(selectedRow());
        receiveButton.setEnabled(canSave);
        codConfirmButton.setEnabled(!busy && !feeOutcomeUnknown && !codOutcomeUnknown && session.isValid()
                && PaymentService.canRecordCod(selectedCodRow()));
        refreshButton.setEnabled(!busy && session.isValid());
        codRefreshButton.setEnabled(!busy && session.isValid());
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
        String message = "Ghi nhận đã thu phí vận chuyển?\n"
                + "Vận đơn: " + row.trackingCode() + "\nNgười gửi: " + row.senderName()
                + "\nSố tiền đã chốt: " + row.shippingFee() + "\nPhương thức: " + methodLabel(method);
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
        String message = "Xác nhận shipper đã thu COD?\n"
                + "Vận đơn: " + row.trackingCode() + "\nShipper giao thành công: "
                + row.deliveredShipperName() + "\nSố COD đã chốt: " + row.codAmount()
                + "\nPhương thức: " + methodLabel(method);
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
                }
            }
        }.execute();
    }

    private void showError(JLabel taskStatus, Throwable failure, boolean afterWrite) {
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
