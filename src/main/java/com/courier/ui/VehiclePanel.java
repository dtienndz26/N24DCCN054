package com.courier.ui;

import com.courier.model.Shipper;
import com.courier.model.Vehicle;
import com.courier.model.enums.VehicleStatus;
import com.courier.model.enums.VehicleType;
import com.courier.service.AdminSession;
import com.courier.service.VehicleService;
import com.courier.service.VehicleService.VehicleDraft;
import com.courier.service.VehicleService.VehicleException;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.event.HierarchyEvent;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/** C05 screen. All database work is delegated to VehicleService on a SwingWorker. */
public final class VehiclePanel extends JPanel {
    private final VehicleService service;
    private final AdminSession session;
    private List<Vehicle> displayedVehicles = List.of();
    private boolean firstLoadStarted;
    private boolean busy;

    private final JTextField searchField = new JTextField(17);
    private final JComboBox<String> typeFilter =
            new JComboBox<>(new String[]{"Tất cả", "Xe máy", "Xe van", "Xe tải"});
    private final JComboBox<String> statusFilter =
            new JComboBox<>(new String[]{"Tất cả", "Hoạt động", "Bảo trì", "Ngừng sử dụng"});
    private final JButton searchButton = new JButton("Tìm kiếm");
    private final JButton refreshButton = new JButton("Làm mới");
    private final JButton addButton = new JButton("Thêm");
    private final JButton editButton = new JButton("Sửa");
    private final JButton detailButton = new JButton("Xem chi tiết");
    private final JButton statusButton = new JButton("Đổi trạng thái");
    private final JLabel statusLabel = new JLabel(" ");
    private final DefaultTableModel tableModel = new DefaultTableModel(
            new Object[]{"Mã xe", "Biển số", "Loại xe", "Tải trọng (kg)", "Trạng thái"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable table = new JTable(tableModel);

    public VehiclePanel(VehicleService service, AdminSession session) {
        this.service = Objects.requireNonNull(service);
        this.session = Objects.requireNonNull(session);
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));

        JLabel title = new JLabel("QUẢN LÝ PHƯƠNG TIỆN");
        title.setFont(new Font("Segoe UI", Font.BOLD, 18));
        JPanel searchRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        searchRow.add(new JLabel("Mã xe / Biển số:"));
        searchRow.add(searchField);
        searchRow.add(searchButton);
        searchRow.add(refreshButton);
        JPanel filterRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filterRow.add(new JLabel("Loại:"));
        typeFilter.setPreferredSize(new Dimension(105, typeFilter.getPreferredSize().height));
        filterRow.add(typeFilter);
        filterRow.add(new JLabel("Trạng thái:"));
        statusFilter.setPreferredSize(new Dimension(130, statusFilter.getPreferredSize().height));
        filterRow.add(statusFilter);
        JPanel filters = new JPanel(new GridLayout(2, 1, 0, 4));
        filters.add(searchRow);
        filters.add(filterRow);
        JPanel top = new JPanel(new BorderLayout(0, 12));
        top.add(title, BorderLayout.NORTH);
        top.add(filters, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        table.setRowSorter(new TableRowSorter<>(tableModel));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(26);
        table.getTableHeader().setReorderingAllowed(false);
        table.getSelectionModel().addListSelectionListener(event -> updateButtons());
        add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.add(addButton);
        actions.add(editButton);
        actions.add(detailButton);
        actions.add(statusButton);
        actions.add(statusLabel);
        add(actions, BorderLayout.SOUTH);

        searchButton.addActionListener(event -> loadVehicles(null, false));
        searchField.addActionListener(event -> loadVehicles(null, false));
        refreshButton.addActionListener(event -> {
            searchField.setText("");
            typeFilter.setSelectedIndex(0);
            statusFilter.setSelectedIndex(0);
            loadVehicles(null, false);
        });
        addButton.addActionListener(event -> openEditor(null));
        editButton.addActionListener(event -> {
            Vehicle original = selectedVehicle();
            if (original != null) openEditor(original);
        });
        detailButton.addActionListener(event -> showDetails());
        statusButton.addActionListener(event -> changeStatus());
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0
                    && isShowing() && !firstLoadStarted && session.isValid()) {
                firstLoadStarted = true;
                loadVehicles(null, false);
            }
        });
        updateButtons();
    }

    private boolean canUpdateUi() { return isDisplayable() && session.isValid(); }

    private void loadVehicles(Integer selectId, boolean afterWrite) {
        String keyword = searchField.getText();
        VehicleType type = switch (typeFilter.getSelectedIndex()) {
            case 1 -> VehicleType.MOTORBIKE;
            case 2 -> VehicleType.VAN;
            case 3 -> VehicleType.TRUCK;
            default -> null;
        };
        VehicleStatus status = switch (statusFilter.getSelectedIndex()) {
            case 1 -> VehicleStatus.ACTIVE;
            case 2 -> VehicleStatus.MAINTENANCE;
            case 3 -> VehicleStatus.INACTIVE;
            default -> null;
        };
        runTask("Đang tải danh sách phương tiện...",
                () -> service.search(keyword, type, status, session), vehicles -> {
                    showVehicles(vehicles);
                    if (selectId != null) selectVehicle(selectId);
                    statusLabel.setText(" " + vehicles.size() + " phương tiện");
                }, afterWrite);
    }

    private void showVehicles(List<Vehicle> vehicles) {
        displayedVehicles = List.copyOf(vehicles);
        tableModel.setRowCount(0);
        for (Vehicle vehicle : displayedVehicles) {
            tableModel.addRow(new Object[]{"XE" + vehicle.getId(), vehicle.getPlateNumber(),
                    typeLabel(vehicle.getType()), vehicle.getCapacityKg(), statusLabel(vehicle.getStatus())});
        }
        table.clearSelection();
        updateButtons();
    }

    private Vehicle selectedVehicle() {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) return null;
        int modelRow = table.convertRowIndexToModel(viewRow);
        return modelRow >= 0 && modelRow < displayedVehicles.size()
                ? displayedVehicles.get(modelRow) : null;
    }

    private void selectVehicle(int vehicleId) {
        for (int modelRow = 0; modelRow < displayedVehicles.size(); modelRow++) {
            if (displayedVehicles.get(modelRow).getId() == vehicleId) {
                int viewRow = table.convertRowIndexToView(modelRow);
                if (viewRow >= 0) {
                    table.setRowSelectionInterval(viewRow, viewRow);
                    table.scrollRectToVisible(table.getCellRect(viewRow, 0, true));
                }
                return;
            }
        }
    }

    private void updateButtons() {
        boolean enabled = !busy && session.isValid();
        boolean selected = selectedVehicle() != null;
        addButton.setEnabled(enabled);
        editButton.setEnabled(enabled && selected);
        detailButton.setEnabled(enabled && selected);
        statusButton.setEnabled(enabled && selected);
        searchButton.setEnabled(enabled);
        refreshButton.setEnabled(enabled);
        searchField.setEnabled(enabled);
        typeFilter.setEnabled(enabled);
        statusFilter.setEnabled(enabled);
    }

    private void openEditor(Vehicle original) {
        JTextField plate = new JTextField(original == null ? "" : original.getPlateNumber(), 22);
        JTextField capacity = new JTextField(original == null ? "" : original.getCapacityKg().toPlainString(), 22);
        JComboBox<VehicleType> type = new JComboBox<>(VehicleType.values());
        if (original != null) type.setSelectedItem(original.getType());
        Object[] fields = {"Biển số:", plate, "Loại xe:", type, "Tải trọng (kg):", capacity};
        int answer = JOptionPane.showConfirmDialog(this, fields,
                original == null ? "Thêm phương tiện" : "Sửa phương tiện XE" + original.getId(),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (answer != JOptionPane.OK_OPTION) return;
        BigDecimal kg;
        try { kg = new BigDecimal(capacity.getText().trim()); }
        catch (NumberFormatException e) {
            showError("Tải trọng phải là số hợp lệ.");
            return;
        }
        VehicleDraft draft = new VehicleDraft(plate.getText(), (VehicleType) type.getSelectedItem(), kg);
        if (original == null) {
            runTask("Đang thêm phương tiện...",
                    () -> service.create(draft.plateNumber(), draft.type(), draft.capacityKg(), session),
                    created -> loadVehicles(created.getId(), true), false);
        } else {
            runTask("Đang lưu phương tiện...",
                    () -> service.update(original.getId(), draft, original, session),
                    updated -> loadVehicles(updated.getId(), true), false);
        }
    }

    private void changeStatus() {
        Vehicle original = selectedVehicle();
        if (original == null) return;
        JComboBox<VehicleStatus> choice = new JComboBox<>(VehicleStatus.values());
        choice.setSelectedItem(original.getStatus());
        int answer = JOptionPane.showConfirmDialog(this, new Object[]{"Trạng thái mới:", choice},
                "Đổi trạng thái XE" + original.getId(), JOptionPane.OK_CANCEL_OPTION);
        if (answer != JOptionPane.OK_OPTION) return;
        VehicleStatus next = (VehicleStatus) choice.getSelectedItem();
        if (next == original.getStatus()) return;
        runTask("Đang đổi trạng thái...",
                () -> service.setStatus(original.getId(), next, original, session),
                updated -> loadVehicles(updated.getId(), true), false);
    }

    private void showDetails() {
        Vehicle selected = selectedVehicle();
        if (selected == null) return;
        runTask("Đang tải chi tiết phương tiện...",
                () -> service.getDetails(selected.getId(), session),
                result -> {
                    if (!isShowing()) return;
                    if (result.isEmpty()) {
                        showError("Phương tiện không còn tồn tại. Hãy bấm Làm mới.");
                        return;
                    }
                    VehicleService.VehicleDetails details = result.get();
                    Vehicle vehicle = details.vehicle();
                    Shipper owner = details.currentShipper();
                    String message = "Mã xe: XE" + vehicle.getId()
                            + "\nBiển số: " + vehicle.getPlateNumber()
                            + "\nLoại xe: " + typeLabel(vehicle.getType())
                            + "\nTải trọng: " + vehicle.getCapacityKg() + " kg"
                            + "\nTrạng thái: " + statusLabel(vehicle.getStatus())
                            + "\nShipper hiện tại: " + (owner == null ? "Chưa gán"
                            : "SP" + owner.getId() + " - " + owner.getName())
                            + "\nTổng tải ACTIVE: " + details.activeWeightKg() + " kg";
                    JOptionPane.showMessageDialog(this, message, "Chi tiết XE" + vehicle.getId(),
                            JOptionPane.INFORMATION_MESSAGE);
                }, false);
    }

    private <T> void runTask(String message, CheckedSupplier<T> task,
                             Consumer<T> onSuccess, boolean afterWrite) {
        if (busy || !session.isValid()) return;
        busy = true;
        statusLabel.setText(" " + message);
        updateButtons();
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return task.get(); }
            @Override protected void done() {
                busy = false;
                if (!canUpdateUi()) return;
                try {
                    T result = get();
                    statusLabel.setText(" Sẵn sàng");
                    onSuccess.accept(result);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    showError(taskErrorMessage(e, afterWrite));
                } catch (CancellationException e) {
                    showError(taskErrorMessage(e, afterWrite));
                } catch (ExecutionException e) {
                    showError(taskErrorMessage(e.getCause(), afterWrite));
                } finally {
                    updateButtons();
                }
            }
        }.execute();
    }

    private void showError(String message) {
        statusLabel.setText(" Có lỗi xảy ra");
        if (isShowing()) JOptionPane.showMessageDialog(this, message,
                "Quản lý phương tiện", JOptionPane.WARNING_MESSAGE);
    }

    static String taskErrorMessage(Throwable error, boolean afterWrite) {
        if (afterWrite) return "Đã lưu thay đổi phương tiện thành công, nhưng chưa tải lại được danh sách. "
                + "Hãy bấm Làm mới để kiểm tra dữ liệu; không thực hiện lại thao tác ghi.";
        if (error instanceof VehicleException vehicle) {
            if (VehicleService.STALE_DATA.equals(vehicle.getCode()))
                return "Dữ liệu phương tiện đã thay đổi. Hãy bấm Làm mới trước khi thao tác lại.";
            return vehicle.getMessage();
        }
        if (error instanceof InterruptedException) return "Tác vụ bị gián đoạn.";
        if (error instanceof CancellationException) return "Tác vụ đã bị hủy.";
        return "Không thể hoàn tất thao tác dữ liệu. Vui lòng thử tải lại sau.";
    }

    private static String typeLabel(VehicleType type) {
        return switch (type) {
            case MOTORBIKE -> "Xe máy";
            case VAN -> "Xe van";
            case TRUCK -> "Xe tải";
        };
    }
    private static String statusLabel(VehicleStatus status) {
        return switch (status) {
            case ACTIVE -> "Hoạt động";
            case MAINTENANCE -> "Bảo trì";
            case INACTIVE -> "Ngừng sử dụng";
        };
    }
    @FunctionalInterface private interface CheckedSupplier<T> { T get() throws Exception; }
}
