package com.courier.ui;

import com.courier.model.ShipmentDetail.TrackingRow;
import com.courier.model.enums.ShipmentStatus;
import com.courier.service.AdminSession;
import com.courier.service.TrackingService;
import com.courier.service.TrackingService.TrackingException;
import com.courier.service.TrackingService.TrackingShipment;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.event.HierarchyEvent;
import java.sql.SQLException;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/** Tracking screen; available transitions come from TrackingService. */
public final class TrackingPanel extends JPanel {
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
    private final TrackingService service;
    private final AdminSession session;
    private List<TrackingShipment> displayed = List.of();
    private boolean firstLoadStarted;
    private boolean busy;
    private boolean loadingTable;
    private boolean outcomeUnknown;
    private boolean needsRefresh;

    private final DefaultTableModel shipmentModel = model("Mã đơn", "Người nhận", "Trạng thái", "Phân công");
    private final DefaultTableModel timelineModel = model("Thời điểm", "Trạng thái cũ",
            "Trạng thái mới", "Ghi chú", "Admin");
    private final JTable shipmentTable = new JTable(shipmentModel);
    private final JTable timelineTable = new JTable(timelineModel);
    private final JComboBox<ShipmentStatus> nextStatus = new JComboBox<>();
    private final JTextField noteField = new JTextField(24);
    private final JButton updateButton = new JButton("Cập nhật");
    private final JButton refreshButton = new JButton("Làm mới");
    private final JLabel progressLabel = new JLabel(" ");

    public TrackingPanel(TrackingService service, AdminSession session) {
        this.service = Objects.requireNonNull(service);
        this.session = Objects.requireNonNull(session);
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));
        JLabel title = new JLabel("THEO DÕI VẬN ĐƠN");
        title.setFont(new Font("Segoe UI", Font.BOLD, 18));
        add(title, BorderLayout.NORTH);

        shipmentTable.setRowSorter(new TableRowSorter<>(shipmentModel));
        shipmentTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        shipmentTable.setRowHeight(26);
        shipmentTable.getTableHeader().setReorderingAllowed(false);
        timelineTable.setRowHeight(26);
        timelineTable.getTableHeader().setReorderingAllowed(false);
        JPanel shipments = new JPanel(new BorderLayout(5, 5));
        shipments.add(new JLabel("Vận đơn và trạng thái hiện tại"), BorderLayout.NORTH);
        shipments.add(new JScrollPane(shipmentTable), BorderLayout.CENTER);
        JPanel history = new JPanel(new BorderLayout(5, 5));
        history.add(new JLabel("Lịch sử trạng thái của vận đơn được chọn"), BorderLayout.NORTH);
        history.add(new JScrollPane(timelineTable), BorderLayout.CENTER);
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, shipments, history);
        split.setResizeWeight(0.53);
        add(split, BorderLayout.CENTER);

        nextStatus.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean selected, boolean focused) {
                super.getListCellRendererComponent(list, value, index, selected, focused);
                if (value instanceof ShipmentStatus status) setText(label(status));
                return this;
            }
        });
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        controls.add(new JLabel("Trạng thái tiếp theo:"));
        controls.add(nextStatus);
        controls.add(new JLabel("Ghi chú:"));
        controls.add(noteField);
        controls.add(updateButton);
        controls.add(refreshButton);
        JPanel footer = new JPanel(new BorderLayout(0, 5));
        footer.add(controls, BorderLayout.NORTH);
        footer.add(progressLabel, BorderLayout.SOUTH);
        add(footer, BorderLayout.SOUTH);

        shipmentTable.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && !loadingTable) loadSelected();
        });
        nextStatus.addActionListener(event -> updateButtons());
        updateButton.addActionListener(event -> updateStatus());
        refreshButton.addActionListener(event -> refresh(false));
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0
                    && isShowing() && !firstLoadStarted && session.isValid()) {
                firstLoadStarted = true;
                refresh(false);
            }
        });
        updateButtons();
    }

    private static DefaultTableModel model(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
    }

    private static String label(ShipmentStatus status) {
        return switch (status) {
            case DA_PHAN_CONG -> "Đã phân công";
            case DA_LAY_HANG -> "Đã lấy hàng";
            case DANG_GIAO -> "Đang giao";
            case CHO_HOAN_HANG -> "Chờ hoàn hàng";
            case DA_GIAO -> "Đã giao";
            case GIAO_THAT_BAI -> "Giao thất bại";
            case DA_HOAN_HANG -> "Đã hoàn hàng";
            default -> status.name();
        };
    }

    private boolean canUpdateUi() { return isDisplayable() && session.isValid(); }

    private void refresh(boolean afterWrite) {
        runTask("Đang tải vận đơn...", () -> service.listShipments(session), rows -> {
            displayed = rows;
            loadingTable = true;
            try {
                shipmentModel.setRowCount(0);
                for (TrackingShipment row : rows) {
                    shipmentModel.addRow(new Object[]{row.shipment().trackingCode(),
                            row.shipment().recipientName(), label(row.shipment().status()),
                            row.assignmentId() == null ? "—" : "#" + row.assignmentId()});
                }
                shipmentTable.clearSelection();
            } finally {
                loadingTable = false;
            }
            timelineModel.setRowCount(0);
            nextStatus.removeAllItems();
            outcomeUnknown = false;
            needsRefresh = false;
            progressLabel.setText(" " + rows.size() + " vận đơn"
                    + (afterWrite ? " — đã lưu và làm mới" : ""));
        }, afterWrite);
    }

    private void loadSelected() {
        TrackingShipment selected = selectedShipment();
        nextStatus.removeAllItems();
        timelineModel.setRowCount(0);
        updateButtons();
        if (selected == null || busy) return;
        int id = selected.shipment().shipmentId();
        runTask("Đang tải lịch sử...", () -> new SelectionData(
                service.getAllowedNextStates(id, session), service.getTimeline(id, session)), data -> {
            TrackingShipment current = selectedShipment();
            if (current == null || current.shipment().shipmentId() != id) return;
            for (ShipmentStatus status : data.allowed()) nextStatus.addItem(status);
            for (TrackingRow log : data.timeline()) {
                timelineModel.addRow(new Object[]{DATE_TIME.format(log.changedAt()),
                        log.oldStatus() == null ? "Bắt đầu" : label(log.oldStatus()),
                        label(log.newStatus()), log.note() == null ? "" : log.note(),
                        "Admin #" + log.adminId()});
            }
            progressLabel.setText(" " + current.shipment().trackingCode() + " — "
                    + data.timeline().size() + " sự kiện");
        }, false);
    }

    private void updateStatus() {
        TrackingShipment selected = selectedShipment();
        ShipmentStatus target = (ShipmentStatus) nextStatus.getSelectedItem();
        if (selected == null || target == null || selected.assignmentId() == null
                || outcomeUnknown || needsRefresh) return;
        String note = noteField.getText();
        if (note.length() > 500) {
            JOptionPane.showMessageDialog(this, "Ghi chú không quá 500 ký tự.");
            return;
        }
        if (JOptionPane.showConfirmDialog(this,
                "Chuyển " + selected.shipment().trackingCode() + " sang " + label(target) + "?",
                "Xác nhận cập nhật", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        TrackingService.StatusChangeCommand command = new TrackingService.StatusChangeCommand(
                selected.shipment().shipmentId(), selected.shipment().status(),
                selected.lastTrackingId(), selected.assignmentId(), target, note);
        runTask("Đang cập nhật trạng thái...", () -> service.updateStatus(command, session), result -> {
            needsRefresh = true;
            progressLabel.setText(" Đã lưu " + label(result.status()) + ". Đang làm mới...");
            refresh(true);
        }, false);
    }

    private TrackingShipment selectedShipment() {
        int view = shipmentTable.getSelectedRow();
        int model = view < 0 ? -1 : shipmentTable.convertRowIndexToModel(view);
        return model >= 0 && model < displayed.size() ? displayed.get(model) : null;
    }

    private void updateButtons() {
        shipmentTable.setEnabled(!busy && session.isValid());
        nextStatus.setEnabled(!busy && session.isValid() && nextStatus.getItemCount() > 0);
        noteField.setEnabled(!busy && session.isValid());
        updateButton.setEnabled(!busy && !outcomeUnknown && !needsRefresh && session.isValid()
                && selectedShipment() != null && selectedShipment().assignmentId() != null
                && nextStatus.getSelectedItem() != null);
        refreshButton.setEnabled(!busy && session.isValid());
    }

    private <T> void runTask(String progress, Callable<T> action, Consumer<T> success,
                             boolean afterWrite) {
        if (busy || !session.isValid()) return;
        busy = true;
        progressLabel.setText(" " + progress);
        updateButtons();
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return action.call(); }
            @Override protected void done() {
                busy = false;
                if (!canUpdateUi()) return;
                try {
                    success.accept(get());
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
        if (failure instanceof TrackingException error) {
            if (TrackingService.OUTCOME_UNKNOWN.equals(error.getCode())) outcomeUnknown = true;
            message = error.getMessage();
        } else if (failure instanceof SQLException) {
            message = "Không thể truy cập SQL Server. Vui lòng kiểm tra kết nối và làm mới.";
        } else {
            message = "Không thể hoàn tất thao tác. Vui lòng làm mới.";
        }
        if (afterWrite) message = "Trạng thái đã lưu nhưng chưa tải lại danh sách. " + message;
        progressLabel.setText(" " + message);
        JOptionPane.showMessageDialog(this, message, "Theo dõi", JOptionPane.ERROR_MESSAGE);
    }

    private record SelectionData(List<ShipmentStatus> allowed, List<TrackingRow> timeline) { }
}
