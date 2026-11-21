package com.courier.ui;

import com.courier.model.enums.PaymentMethodCode;
import com.courier.model.enums.ShipmentStatus;
import com.courier.service.AdminSession;
import com.courier.service.PaymentService;
import com.courier.service.PaymentService.FeeReceiptCommand;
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
import java.util.concurrent.ExecutionException;

/** P01 fee receipt screen. All JDBC work runs off the Swing event thread. */
public final class PaymentPanel extends JPanel {
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private final PaymentService service;
    private final AdminSession session;
    private List<ShippingFeeRow> rows = List.of();
    private boolean firstLoadStarted;
    private boolean busy;
    private boolean outcomeUnknown;
    private boolean refreshAfterWrite;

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

    public PaymentPanel(PaymentService service, AdminSession session) {
        this.service = Objects.requireNonNull(service);
        this.session = Objects.requireNonNull(session);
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

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Phí vận chuyển", feeTab);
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

    private void refresh() {
        if (busy || !session.isValid()) return;
        runTask("Đang tải danh sách phí...", () -> service.listShippingFeeRows(session), loaded -> {
            outcomeUnknown = false;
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

    private void filterRows() {
        if (!(table.getRowSorter() instanceof TableRowSorter<?> sorter)) return;
        String text = searchField.getText().trim();
        sorter.setRowFilter(text.isEmpty() ? null : RowFilter.regexFilter("(?i)" + java.util.regex.Pattern.quote(text)));
    }

    private ShippingFeeRow selectedRow() {
        int view = table.getSelectedRow();
        int index = view < 0 ? -1 : table.convertRowIndexToModel(view);
        return index >= 0 && index < rows.size() ? rows.get(index) : null;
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

    private void updateButtons() {
        boolean canSave = !busy && !outcomeUnknown && session.isValid()
                && PaymentService.canRecordShippingFee(selectedRow());
        receiveButton.setEnabled(canSave);
        refreshButton.setEnabled(!busy && session.isValid());
        searchField.setEnabled(!busy && session.isValid());
        table.setEnabled(!busy && session.isValid());
        methodBox.setEnabled(!busy && session.isValid());
        referenceField.setEnabled(!busy && session.isValid());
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
        runTask("Đang ghi nhận khoản thu...", () -> service.recordShippingFee(command, session), result -> {
            refreshAfterWrite = true;
            statusLabel.setText(" Đã lưu. Đang làm mới danh sách...");
            refresh();
        }, true);
    }

    private <T> void runTask(String message, ThrowingSupplier<T> task,
                             java.util.function.Consumer<T> onSuccess, boolean afterWrite) {
        busy = true;
        statusLabel.setText(" " + message);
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
                    showError(e, afterWrite);
                } catch (CancellationException | ExecutionException e) {
                    showError(e instanceof ExecutionException ? e.getCause() : e, afterWrite);
                } finally {
                    updateButtons();
                }
            }
        }.execute();
    }

    private void showError(Throwable failure, boolean afterWrite) {
        String message;
        boolean refreshFailedAfterWrite = refreshAfterWrite;
        if (refreshFailedAfterWrite) {
            message = "Đã lưu khoản thu phí, nhưng chưa tải lại được danh sách. Bấm Làm mới để kiểm tra; đừng ghi lại khoản này.";
            refreshAfterWrite = false;
        } else if (failure instanceof PaymentException payment) {
            if (PaymentService.OUTCOME_UNKNOWN.equals(payment.getCode())) outcomeUnknown = true;
            message = payment.getMessage();
        } else if (failure instanceof SQLException) {
            message = "Không thể truy cập SQL Server. Kiểm tra kết nối rồi bấm Làm mới.";
        } else if (afterWrite) {
            message = "Không xác định được kết quả ghi. Hãy bấm Làm mới để kiểm tra trước khi thao tác tiếp.";
            outcomeUnknown = true;
        } else {
            message = "Không thể tải danh sách phí. Vui lòng thử Làm mới.";
        }
        if (afterWrite && !outcomeUnknown && !refreshFailedAfterWrite) message = "Chưa ghi được khoản thu. " + message;
        statusLabel.setText(" " + message);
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

    private static String ineligibleReason(ShippingFeeRow row) {
        if (row.alreadyRecorded()) return "đã được ghi nhận trước đó";
        if (row.shippingFee() == null || row.shippingFee().signum() <= 0) return "phí đã chốt không lớn hơn 0";
        return switch (row.status()) {
            case CHO_PHAN_CONG, DA_PHAN_CONG, DA_HUY -> "trạng thái " + statusLabel(row.status())
                    + " không cho phép ghi nhận";
            default -> "dữ liệu vận đơn cần được tải lại";
        };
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
