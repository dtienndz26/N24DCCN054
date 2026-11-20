package com.courier.ui;

import com.courier.model.Shipment;
import com.courier.model.ShipmentDetail;
import com.courier.model.ShipmentDetail.AssignmentRow;
import com.courier.model.ShipmentDetail.PaymentRow;
import com.courier.model.ShipmentDetail.PaymentSummary;
import com.courier.model.ShipmentDetail.TrackingRow;
import com.courier.service.AdminSession;
import com.courier.service.ShipmentService;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Window;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;
import javax.swing.table.DefaultTableModel;

/** Four read-only S05 tabs. */
public final class ShipmentDetailDialog extends JDialog {
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private final ShipmentService service;
    private final AdminSession session;
    private final int shipmentId;
    private final JLabel state = new JLabel(" Đang tải...");
    private final JButton refreshButton = new JButton("Làm mới");
    private final JTextArea info = new JTextArea();
    private final JTextArea totals = new JTextArea(7, 38);
    private final JLabel assignmentState = new JLabel(" ");
    private final JLabel trackingState = new JLabel(" ");
    private final JLabel paymentState = new JLabel(" ");
    private final DefaultTableModel assignmentModel = model("ID", "Shipper", "Phương tiện", "Phân công",
            "Kết thúc", "Trạng thái", "Lý do kết thúc");
    private final DefaultTableModel trackingModel = model("Thời điểm", "Trạng thái cũ",
            "Trạng thái mới", "Ghi chú", "Admin");
    private final DefaultTableModel paymentModel = model("Thời điểm", "Loại", "Số tiền",
            "Phương thức", "Mã tham chiếu", "Phân công", "Admin");
    private int generation;

    public ShipmentDetailDialog(Window owner, ShipmentService service, AdminSession session, int shipmentId) {
        super(owner, "Chi tiết vận đơn", ModalityType.MODELESS);
        this.service = service;
        this.session = session;
        this.shipmentId = shipmentId;
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));
        JTabbedPane tabs = new JTabbedPane();
        info.setEditable(false);
        info.setMargin(new java.awt.Insets(10, 10, 10, 10));
        tabs.addTab("Thông tin", new JScrollPane(info));
        JTable assignmentTable = new JTable(assignmentModel);
        assignmentTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        int[] widths = {50, 190, 160, 130, 130, 100, 120};
        for (int i = 0; i < widths.length; i++) {
            assignmentTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        tabs.addTab("Phân công", tableTab(assignmentTable, assignmentState));
        tabs.addTab("Lịch sử", tableTab(new JTable(trackingModel), trackingState));
        totals.setEditable(false);
        JPanel paymentTab = tableTab(new JTable(paymentModel), paymentState);
        paymentTab.add(new JScrollPane(totals), BorderLayout.NORTH);
        tabs.addTab("Thanh toán", paymentTab);
        add(tabs, BorderLayout.CENTER);
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        footer.add(state);
        refreshButton.addActionListener(event -> refresh());
        footer.add(refreshButton);
        JButton close = new JButton("Đóng");
        close.addActionListener(event -> dispose());
        footer.add(close);
        add(footer, BorderLayout.SOUTH);
        setSize(760, 540);
        setLocationRelativeTo(owner);
        javax.swing.SwingUtilities.invokeLater(this::refresh);
    }

    private void refresh() {
        if (!isDisplayable() || !session.isValid()) return;
        int request = ++generation;
        refreshButton.setEnabled(false);
        state.setText(" Đang tải...");
        new SwingWorker<Optional<ShipmentDetail>, Void>() {
            @Override protected Optional<ShipmentDetail> doInBackground() throws Exception {
                return service.getDetail(shipmentId, session);
            }

            @Override protected void done() {
                Optional<ShipmentDetail> value = Optional.empty();
                Throwable failure = null;
                try { value = get(); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); failure = e; }
                catch (ExecutionException e) { failure = e.getCause(); }
                catch (CancellationException e) { failure = e; }
                if (request != generation || !isDisplayable() || !session.isValid()) return;
                refreshButton.setEnabled(true);
                if (failure != null) {
                    clearData();
                    assignmentState.setText("Lỗi tải dữ liệu.");
                    state.setText(" Lỗi tải dữ liệu. Có thể bấm Làm mới.");
                } else if (value.isEmpty()) {
                    state.setText(" Không tìm thấy vận đơn.");
                    clearData();
                } else {
                    showDetail(value.get());
                    state.setText(" Đã tải " + value.get().shipment().trackingCode());
                }
            }
        }.execute();
    }

    private void showDetail(ShipmentDetail detail) {
        Shipment row = detail.shipment();
        setTitle("Chi tiết " + row.trackingCode());
        info.setText("ID: " + row.shipmentId() + "\nMã vận đơn: " + row.trackingCode()
                + "\nNgày tạo: " + date(row.createdAt()) + "\nTrạng thái: " + row.status()
                + "\nNgười gửi: " + detail.sender().getName() + " — " + detail.sender().getPhone()
                + "\nNgười nhận: " + row.recipientName() + " — " + row.recipientPhone()
                + "\nĐịa chỉ lấy: " + row.pickupAddress() + "\nĐịa chỉ giao: " + row.deliveryAddress()
                + "\nHàng hóa: " + row.goodsDescription() + "\nTrọng lượng: " + row.weightKg() + " kg"
                + "\nDịch vụ: " + detail.serviceType().name() + "\nPhí đã chốt: " + money(row.shippingFee())
                + "\nCOD: " + money(row.codAmount())
                + "\nGhi chú: " + display(row.notes()));
        info.setCaretPosition(0);
        assignmentModel.setRowCount(0);
        for (AssignmentRow assignment : detail.assignments()) {
            assignmentModel.addRow(new Object[]{
                    assignment.assignmentId(),
                    "SP" + assignment.shipperId() + " — " + assignment.shipperName(),
                    "XE" + assignment.vehicleId() + " — " + assignment.plateNumber(),
                    date(assignment.assignedAt()),
                    assignment.endedAt() == null ? "—" : date(assignment.endedAt()),
                    assignment.status(),
                    assignment.endReason() == null ? "—" : assignment.endReason()});
        }
        assignmentState.setText(detail.assignments().isEmpty()
                ? "Chưa có lịch sử phân công" : " ");
        trackingModel.setRowCount(0);
        for (TrackingRow log : detail.tracking()) {
            trackingModel.addRow(new Object[]{date(log.changedAt()),
                    log.oldStatus() == null ? "Bắt đầu" : log.oldStatus(), log.newStatus(),
                    display(log.note()), "Admin #" + log.adminId()});
        }
        trackingState.setText(detail.tracking().isEmpty() ? "Chưa có lịch sử trạng thái." : " ");
        PaymentSummary summary = detail.paymentSummary();
        totals.setText("Phí phải thu: " + money(summary.feeDue())
                + "\nPhí đã thu: " + money(summary.feePaid())
                + "\nCOD phải thu: " + money(summary.codDue())
                + "\nCOD đã xác nhận thu: " + money(summary.codCollected())
                + "\nCOD đã nộp: " + money(summary.codRemitted())
                + "\nCOD đã thu còn phải nộp: " + money(summary.codPendingRemittance()));
        totals.setCaretPosition(0);
        paymentModel.setRowCount(0);
        for (PaymentRow payment : detail.payments()) {
            paymentModel.addRow(new Object[]{date(payment.recordedAt()), payment.type(),
                    money(payment.amount()), payment.method(), display(payment.referenceCode()),
                    payment.assignmentId() == null ? "" : payment.assignmentId(),
                    "Admin #" + payment.adminId()});
        }
        paymentState.setText(detail.payments().isEmpty() ? "Chưa có giao dịch thanh toán." : " ");
    }

    private void clearData() {
        info.setText("");
        totals.setText("");
        assignmentModel.setRowCount(0);
        trackingModel.setRowCount(0);
        paymentModel.setRowCount(0);
        assignmentState.setText(" ");
        trackingState.setText(" ");
        paymentState.setText(" ");
    }

    private static JPanel tableTab(JTable table, JLabel message) {
        table.setFillsViewportHeight(true);
        table.setRowHeight(25);
        table.getTableHeader().setReorderingAllowed(false);
        JPanel panel = new JPanel(new BorderLayout(5, 5));
        panel.add(new JScrollPane(table), BorderLayout.CENTER);
        panel.add(message, BorderLayout.SOUTH);
        return panel;
    }

    private static DefaultTableModel model(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
    }

    private static String date(LocalDateTime value) { return DATE_TIME.format(value); }
    private static String display(String value) { return value == null ? "" : value; }
    private static String money(BigDecimal value) {
        return NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN")).format(value) + " đ";
    }
}
