package com.courier.ui;

import com.courier.model.Shipment;
import com.courier.model.Vehicle;
import com.courier.service.AdminSession;
import com.courier.service.DispatchService;
import com.courier.service.DispatchService.Candidate;
import com.courier.service.DispatchService.DispatchException;
import com.courier.service.DispatchService.DispatchShipment;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.event.HierarchyEvent;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

public final class DispatchPanel extends JPanel {
    private final DispatchService service;
    private final AdminSession session;
    private List<DispatchShipment> waiting = List.of();
    private List<DispatchShipment> assigned = List.of();
    private List<Candidate> candidates = List.of();
    private boolean firstLoadStarted;
    private boolean busy;
    private boolean outcomeUnknown;
    private boolean needsRefresh;
    private boolean loadingTables;

    private final DefaultTableModel waitingModel = model("Mã đơn", "Người nhận", "Kg", "Trạng thái");
    private final DefaultTableModel candidateModel = model("Mã SP", "Shipper", "Xe hiện tại",
            "Đơn ACTIVE", "Tải đang nhận / tối đa (kg)", "Đánh giá");
    private final DefaultTableModel assignedModel = model("Mã đơn", "Người nhận", "Mã SP",
            "Mã xe", "Mã phân công");
    private final JTable waitingTable = table(waitingModel);
    private final JTable candidateTable = table(candidateModel);
    private final JTable assignedTable = table(assignedModel);
    private final JButton assignButton = new JButton("Phân công");
    private final JButton unassignButton = new JButton("Bỏ phân công");
    private final JButton refreshButton = new JButton("Làm mới");
    private final JLabel progressLabel = new JLabel(" ");

    public DispatchPanel(DispatchService service, AdminSession session) {
        this.service = Objects.requireNonNull(service);
        this.session = Objects.requireNonNull(session);
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));
        JLabel title = new JLabel("ĐIỀU PHỐI VẬN ĐƠN");
        title.setFont(new Font("Segoe UI", Font.BOLD, 18));
        add(title, BorderLayout.NORTH);

        JPanel waitingPane = new JPanel(new BorderLayout(5, 5));
        waitingPane.add(new JLabel("Vận đơn chờ phân công"), BorderLayout.NORTH);
        waitingPane.add(new JScrollPane(waitingTable), BorderLayout.CENTER);
        JPanel candidatesPane = new JPanel(new BorderLayout(5, 5));
        candidatesPane.add(new JLabel("Shipper / xe ứng viên"), BorderLayout.NORTH);
        candidatesPane.add(new JScrollPane(candidateTable), BorderLayout.CENTER);
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, waitingPane, candidatesPane);
        split.setResizeWeight(0.45);
        JPanel assignActions = new JPanel(new FlowLayout(FlowLayout.LEFT));
        assignActions.add(assignButton);
        JPanel waitingTab = new JPanel(new BorderLayout(5, 5));
        waitingTab.add(split, BorderLayout.CENTER);
        waitingTab.add(assignActions, BorderLayout.SOUTH);

        JPanel assignedTab = new JPanel(new BorderLayout(5, 5));
        assignedTab.add(new JScrollPane(assignedTable), BorderLayout.CENTER);
        JPanel unassignActions = new JPanel(new FlowLayout(FlowLayout.LEFT));
        unassignActions.add(unassignButton);
        assignedTab.add(unassignActions, BorderLayout.SOUTH);
        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Chờ phân công", waitingTab);
        tabs.addTab("Đã phân công", assignedTab);
        add(tabs, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.add(refreshButton, BorderLayout.WEST);
        footer.add(progressLabel, BorderLayout.CENTER);
        add(footer, BorderLayout.SOUTH);

        waitingTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                candidates = List.of();
                candidateModel.setRowCount(0);
                updateButtons();
                DispatchShipment selected = selectedWaiting();
                if (selected != null && !busy && !loadingTables) loadCandidates(selected.shipment().shipmentId());
            }
        });
        candidateTable.getSelectionModel().addListSelectionListener(e -> updateButtons());
        assignedTable.getSelectionModel().addListSelectionListener(e -> updateButtons());
        assignButton.addActionListener(e -> assign());
        unassignButton.addActionListener(e -> unassign());
        refreshButton.addActionListener(e -> refresh(false));
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0
                    && isShowing() && !firstLoadStarted && session.isValid()) {
                firstLoadStarted = true;
                refresh(false);
            }
        });
        updateButtons();
    }

    private static DefaultTableModel model(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override public boolean isCellEditable(int row, int col) { return false; }
        };
    }

    private static JTable table(DefaultTableModel model) {
        JTable table = new JTable(model);
        table.setRowSorter(new TableRowSorter<>(model));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(26);
        table.getTableHeader().setReorderingAllowed(false);
        return table;
    }

    private boolean canUpdateUi() { return isDisplayable() && session.isValid(); }

    private void refresh(boolean afterWrite) {
        runTask("Đang tải điều phối...", () ->
                new Lists(service.listWaiting(session), service.listAssigned(session)), lists -> {
            waiting = lists.waiting();
            assigned = lists.assigned();
            candidates = List.of();
            loadingTables = true;
            try {
                waitingModel.setRowCount(0);
                for (DispatchShipment row : waiting) {
                    Shipment s = row.shipment();
                    waitingModel.addRow(new Object[]{s.trackingCode(), s.recipientName(), s.weightKg(), s.status()});
                }
                assignedModel.setRowCount(0);
                for (DispatchShipment row : assigned) {
                    Shipment s = row.shipment();
                    assignedModel.addRow(new Object[]{s.trackingCode(), s.recipientName(),
                            row.shipperId() == null ? "?" : "SP" + row.shipperId(),
                            row.vehicleId() == null ? "?" : "XE" + row.vehicleId(), row.assignmentId()});
                }
                candidateModel.setRowCount(0);
            } finally {
                loadingTables = false;
            }
            outcomeUnknown = false;
            needsRefresh = false;
            progressLabel.setText(" " + waiting.size() + " đơn chờ; " + assigned.size() + " đơn đã phân công"
                    + (afterWrite ? " — đã lưu và làm mới" : ""));
        }, afterWrite);
    }

    private void loadCandidates(int shipmentId) {
        runTask("Đang kiểm tra ứng viên...", () -> service.findCandidates(shipmentId, session), rows -> {
            DispatchShipment current = selectedWaiting();
            if (current == null || current.shipment().shipmentId() != shipmentId) return;
            candidates = rows;
            candidateModel.setRowCount(0);
            for (Candidate row : rows) {
                Vehicle vehicle = row.vehicle();
                candidateModel.addRow(new Object[]{"SP" + row.shipper().getId(), row.shipper().getName(),
                        vehicle == null ? "—" : "XE" + vehicle.getId() + " / " + vehicle.getPlateNumber(),
                        row.shipper().getActiveCount() + " / " + row.shipper().getMaxActiveShipments(),
                        vehicle == null ? "—" : row.activeWeightKg() + " / " + vehicle.getCapacityKg(),
                        row.eligible() ? "Phù hợp" : row.reason()});
            }
            progressLabel.setText(" " + rows.size() + " shipper");
        }, false);
    }

    private void assign() {
        DispatchShipment shipment = selectedWaiting();
        Candidate candidate = selectedCandidate();
        if (shipment == null || candidate == null || !candidate.eligible() || outcomeUnknown || needsRefresh) return;
        if (JOptionPane.showConfirmDialog(this,
                "Phân công " + shipment.shipment().trackingCode() + " cho " + candidate.shipper().getName() + "?",
                "Xác nhận phân công", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        runTask("Đang phân công...", () -> service.assign(shipment.shipment().shipmentId(),
                candidate.shipper().getId(), shipment.stamp(), session), result -> {
            needsRefresh = true;
            progressLabel.setText(" Đã lưu phân công #" + result.assignmentId() + ". Đang làm mới...");
            refresh(true);
        }, false);
    }

    private void unassign() {
        DispatchShipment shipment = selectedAssigned();
        if (shipment == null || shipment.assignmentId() == null || outcomeUnknown || needsRefresh) return;
        String note = JOptionPane.showInputDialog(this,
                "Lý do bỏ phân công " + shipment.shipment().trackingCode() + ":", "Bỏ phân công",
                JOptionPane.QUESTION_MESSAGE);
        if (note == null) return;
        if (note.isBlank() || note.trim().length() > 500) {
            JOptionPane.showMessageDialog(this, "Nhập lý do từ 1 đến 500 ký tự.");
            return;
        }
        if (JOptionPane.showConfirmDialog(this, "Xác nhận bỏ phân công?",
                "Xác nhận", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        runTask("Đang bỏ phân công...", () -> service.unassign(shipment.shipment().shipmentId(),
                shipment.stamp(), shipment.assignmentId(), note, session), result -> {
            needsRefresh = true;
            progressLabel.setText(" Đã lưu bỏ phân công. Đang làm mới...");
            refresh(true);
        }, false);
    }

    private DispatchShipment selectedWaiting() {
        int view = waitingTable.getSelectedRow();
        int model = view < 0 ? -1 : waitingTable.convertRowIndexToModel(view);
        return model >= 0 && model < waiting.size() ? waiting.get(model) : null;
    }

    private Candidate selectedCandidate() {
        int view = candidateTable.getSelectedRow();
        int model = view < 0 ? -1 : candidateTable.convertRowIndexToModel(view);
        return model >= 0 && model < candidates.size() ? candidates.get(model) : null;
    }

    private DispatchShipment selectedAssigned() {
        int view = assignedTable.getSelectedRow();
        int model = view < 0 ? -1 : assignedTable.convertRowIndexToModel(view);
        return model >= 0 && model < assigned.size() ? assigned.get(model) : null;
    }

    private void updateButtons() {
        waitingTable.setEnabled(!busy && session.isValid());
        candidateTable.setEnabled(!busy && session.isValid());
        assignedTable.setEnabled(!busy && session.isValid());
        Candidate candidate = selectedCandidate();
        assignButton.setEnabled(!busy && !outcomeUnknown && !needsRefresh && session.isValid()
                && selectedWaiting() != null && candidate != null && candidate.eligible());
        DispatchShipment row = selectedAssigned();
        unassignButton.setEnabled(!busy && !outcomeUnknown && !needsRefresh && session.isValid()
                && row != null && row.assignmentId() != null);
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
        if (failure instanceof DispatchException error) {
            if (DispatchService.OUTCOME_UNKNOWN.equals(error.getCode())) outcomeUnknown = true;
            message = error.getMessage();
        } else if (failure instanceof SQLException) {
            message = "Không thể truy cập SQL Server. Vui lòng kiểm tra kết nối và làm mới.";
        } else {
            message = "Không thể hoàn tất thao tác. Vui lòng làm mới.";
        }
        if (afterWrite) message = "Thao tác đã lưu nhưng chưa tải lại danh sách. " + message;
        progressLabel.setText(" " + message);
        JOptionPane.showMessageDialog(this, message, "Điều phối", JOptionPane.ERROR_MESSAGE);
    }

    private record Lists(List<DispatchShipment> waiting, List<DispatchShipment> assigned) { }
}
