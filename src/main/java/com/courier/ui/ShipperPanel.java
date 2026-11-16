package com.courier.ui;

import com.courier.model.Shipper;
import com.courier.model.ShipperActiveShipment;
import com.courier.model.Vehicle;
import com.courier.model.enums.ShipperWorkStatus;
import com.courier.service.AdminSession;
import com.courier.service.ShipperService;
import com.courier.service.VehicleService;
import com.courier.service.ShipperService.ShipperDraft;
import com.courier.service.ShipperService.ShipperException;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.event.HierarchyEvent;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

public final class ShipperPanel extends JPanel {
    private final ShipperService service;
    private final VehicleService vehicles;
    private final AdminSession session;
    private List<Shipper> displayedShippers = List.of();
    private boolean firstLoadStarted;
    private boolean busy;

    private final JTextField searchField = new JTextField(20);
    private final JComboBox<String> statusFilter = new JComboBox<>(
            new String[]{"Tất cả", "Hoạt động", "Tạm nghỉ"});
    private final JButton searchButton = new JButton("Tìm kiếm");
    private final JButton refreshButton = new JButton("Làm mới");
    private final JButton addButton = new JButton("Thêm");
    private final JButton editButton = new JButton("Sửa");
    private final JButton detailButton = new JButton("Xem chi tiết");
    private final JButton activeShipmentsButton = new JButton("Xem đơn đang nhận");
    private final JButton statusButton = new JButton("Tạm nghỉ");
    private final JButton assignVehicleButton = new JButton("Gán / Đổi xe");
    private final JButton unassignVehicleButton = new JButton("Bỏ xe");
    private final JLabel statusLabel = new JLabel(" ");
    private final DefaultTableModel tableModel = new DefaultTableModel(
            new Object[]{"Mã SP", "Họ và tên", "Số điện thoại", "Khu vực", "Trạng thái",
                    "Giới hạn", "Đang nhận", "Còn trống", "Mã xe"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable table = new JTable(tableModel);

    public ShipperPanel(ShipperService service, AdminSession session) {
        this(service, new VehicleService(), session);
    }

    public ShipperPanel(ShipperService service, VehicleService vehicles, AdminSession session) {
        this.service = Objects.requireNonNull(service);
        this.vehicles = Objects.requireNonNull(vehicles);
        this.session = Objects.requireNonNull(session);
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));

        JLabel title = new JLabel("QUẢN LÝ SHIPPER");
        title.setFont(new Font("Segoe UI", Font.BOLD, 18));
        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filters.add(new JLabel("Mã SP / Tên / SĐT:"));
        filters.add(searchField);
        filters.add(new JLabel("Trạng thái:"));
        statusFilter.setPreferredSize(new Dimension(130, statusFilter.getPreferredSize().height));
        filters.add(statusFilter);
        filters.add(searchButton);
        filters.add(refreshButton);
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
        actions.add(activeShipmentsButton);
        JPanel vehicleActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        vehicleActions.add(assignVehicleButton);
        vehicleActions.add(unassignVehicleButton);
        vehicleActions.add(statusLabel);
        JPanel footer = new JPanel(new GridLayout(2, 1, 0, 4));
        footer.add(actions);
        footer.add(vehicleActions);
        add(footer, BorderLayout.SOUTH);

        addButton.addActionListener(event -> openEditor(null));
        editButton.addActionListener(event -> {
            Shipper selected = selectedShipper();
            if (selected != null) openEditor(selected);
        });
        detailButton.addActionListener(event -> showDetails());
        activeShipmentsButton.addActionListener(event -> loadActiveShipments());
        statusButton.addActionListener(event -> toggleStatus());
        assignVehicleButton.addActionListener(event -> chooseVehicle());
        unassignVehicleButton.addActionListener(event -> unassignVehicle());
        searchButton.addActionListener(event -> loadShippers(null, false));
        searchField.addActionListener(event -> loadShippers(null, false));
        refreshButton.addActionListener(event -> {
            searchField.setText("");
            statusFilter.setSelectedIndex(0);
            loadShippers(null, false);
        });
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0
                    && isShowing() && !firstLoadStarted && session.isValid()) {
                firstLoadStarted = true;
                loadShippers(null, false);
            }
        });
        updateButtons();
    }

    private boolean canUpdateUi() { return isDisplayable() && session.isValid(); }

    private void loadShippers(Integer selectId, boolean afterWrite) {
        String keyword = searchField.getText();
        ShipperWorkStatus status = switch (statusFilter.getSelectedIndex()) {
            case 1 -> ShipperWorkStatus.ACTIVE;
            case 2 -> ShipperWorkStatus.ON_LEAVE;
            default -> null;
        };
        runTask("Đang tải danh sách shipper...",
                () -> service.search(keyword, status, session), shippers -> {
                    showShippers(shippers);
                    if (selectId != null) selectShipper(selectId);
                    statusLabel.setText(" " + shippers.size() + " shipper");
                }, afterWrite);
    }

    private void showShippers(List<Shipper> shippers) {
        displayedShippers = List.copyOf(shippers);
        tableModel.setRowCount(0);
        for (Shipper shipper : displayedShippers) {
            tableModel.addRow(new Object[]{"SP" + shipper.getId(), shipper.getName(), shipper.getPhone(),
                    shipper.getServiceArea() == null ? "" : shipper.getServiceArea(),
                    shipper.isWorking() ? "Hoạt động" : "Tạm nghỉ",
                    shipper.getMaxActiveShipments(), shipper.getActiveCount(),
                    shipper.getRemainingSlots(), shipper.getCurrentVehicleId() == null
                    ? "Chưa gán" : "XE" + shipper.getCurrentVehicleId()});
        }
        table.clearSelection();
        updateButtons();
    }

    private Shipper selectedShipper() {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) return null;
        int modelRow = table.convertRowIndexToModel(viewRow);
        return modelRow >= 0 && modelRow < displayedShippers.size()
                ? displayedShippers.get(modelRow) : null;
    }

    private void selectShipper(int shipperId) {
        for (int modelRow = 0; modelRow < displayedShippers.size(); modelRow++) {
            if (displayedShippers.get(modelRow).getId() == shipperId) {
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
        boolean selected = selectedShipper() != null;
        editButton.setEnabled(selected && !busy);
        detailButton.setEnabled(selected && !busy);
        statusButton.setEnabled(selected && !busy);
        activeShipmentsButton.setEnabled(selected && !busy && session.isValid());
        assignVehicleButton.setEnabled(selected && !busy && session.isValid());
        unassignVehicleButton.setEnabled(selected && selectedShipper().getVehicleId() != null
                && !busy && session.isValid());
        addButton.setEnabled(!busy && session.isValid());
        searchButton.setEnabled(!busy && session.isValid());
        refreshButton.setEnabled(!busy && session.isValid());
        statusButton.setText(selected && selectedShipper().isWorking() ? "Tạm nghỉ" : "Kích hoạt lại");
    }

    private void showDetails() {
        Shipper shipper = selectedShipper();
        if (shipper == null) return;
        String message = "Mã: SP" + shipper.getId()
                + "\nHọ tên: " + shipper.getName()
                + "\nSố điện thoại: " + shipper.getPhone()
                + "\nKhu vực phụ trách: " + (shipper.getServiceArea() == null ? "Chưa cập nhật" : shipper.getServiceArea())
                + "\nTrạng thái: " + (shipper.isWorking() ? "Hoạt động" : "Tạm nghỉ")
                + "\nGiới hạn đơn: " + shipper.getMaxActiveShipments()
                + "\nĐang phụ trách: " + shipper.getActiveCount()
                + "\nSố suất còn lại: " + shipper.getRemainingSlots()
                + "\nPhương tiện hiện tại: " + (shipper.getCurrentVehicleId() == null
                ? "Chưa gán" : "XE" + shipper.getCurrentVehicleId());
        JOptionPane.showMessageDialog(this, message, "Chi tiết shipper SP" + shipper.getId(),
                JOptionPane.INFORMATION_MESSAGE);
    }

    private void toggleStatus() {
        Shipper selected = selectedShipper();
        if (selected == null) return;
        ShipperWorkStatus next = selected.isWorking()
                ? ShipperWorkStatus.ON_LEAVE : ShipperWorkStatus.ACTIVE;
        String label = next == ShipperWorkStatus.ON_LEAVE ? "Tạm nghỉ" : "Kích hoạt lại";
        int answer = JOptionPane.showConfirmDialog(this,
                "Bạn có chắc muốn " + label.toLowerCase() + " shipper SP" + selected.getId() + "?",
                "Xác nhận thay đổi trạng thái", JOptionPane.YES_NO_OPTION);
        if (answer != JOptionPane.YES_OPTION) return;
        runTask("Đang cập nhật trạng thái...",
                () -> service.setWorkStatus(selected.getId(), next, selected, session),
                updated -> loadShippers(updated.getId(), true), false);
    }

    private void chooseVehicle() {
        Shipper selected = selectedShipper();
        if (selected == null) return;
        runTask("Đang tải xe khả dụng...", () -> vehicles.listAvailable(session),
                available -> {
                    if (!isShowing()) return;
                    if (available.isEmpty()) {
                        JOptionPane.showMessageDialog(this, "Hiện không có xe ACTIVE chưa được gán.",
                                "Chọn phương tiện", JOptionPane.INFORMATION_MESSAGE);
                        return;
                    }
                    JComboBox<VehicleChoice> choices = new JComboBox<>(
                            available.stream().map(VehicleChoice::new).toArray(VehicleChoice[]::new));
                    int answer = JOptionPane.showConfirmDialog(this,
                            new Object[]{"Chọn xe cho SP" + selected.getId() + ":", choices},
                            selected.getVehicleId() == null ? "Gán phương tiện" : "Đổi phương tiện",
                            JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
                    if (answer != JOptionPane.OK_OPTION) return;
                    VehicleChoice choice = (VehicleChoice) choices.getSelectedItem();
                    if (choice == null) return;
                    int confirmation = JOptionPane.showConfirmDialog(this,
                            "Xác nhận " + (selected.getVehicleId() == null ? "gán" : "đổi")
                                    + " sang XE" + choice.vehicle().getId() + " cho SP" + selected.getId() + "?",
                            "Xác nhận phương tiện", JOptionPane.YES_NO_OPTION);
                    if (confirmation != JOptionPane.YES_OPTION) return;
                    runTask("Đang cập nhật phương tiện...",
                            () -> service.changeCurrentVehicle(selected.getId(), choice.vehicle().getId(),
                                    selected.getVehicleId(), session),
                            updated -> loadShippers(updated.getId(), true), false);
                }, false);
    }

    private void unassignVehicle() {
        Shipper selected = selectedShipper();
        if (selected == null || selected.getVehicleId() == null) return;
        int answer = JOptionPane.showConfirmDialog(this,
                "Bỏ XE" + selected.getVehicleId() + " khỏi SP" + selected.getId() + "?",
                "Xác nhận bỏ phương tiện", JOptionPane.YES_NO_OPTION);
        if (answer != JOptionPane.YES_OPTION) return;
        runTask("Đang bỏ phương tiện...",
                () -> service.changeCurrentVehicle(selected.getId(), null, selected.getVehicleId(), session),
                updated -> loadShippers(updated.getId(), true), false);
    }

    private record VehicleChoice(Vehicle vehicle) {
        @Override public String toString() {
            return "XE" + vehicle.getId() + " - " + vehicle.getPlateNumber()
                    + " (" + vehicle.getType() + ", " + vehicle.getCapacityKg() + " kg)";
        }
    }

    private void openEditor(Shipper original) {
        ShipperEditor editor = new ShipperEditor(SwingUtilities.getWindowAncestor(this), original);
        editor.setVisible(true);
        if (!editor.isConfirmed()) return;
        ShipperDraft draft = editor.toDraft();
        if (original == null) {
            runTask("Đang thêm shipper...", () -> service.create(draft, session),
                    created -> loadShippers(created.getId(), true), false);
        } else {
            runTask("Đang lưu hồ sơ...", () -> service.update(original.getId(), draft, original, session),
                    updated -> loadShippers(updated.getId(), true), false);
        }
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
        JOptionPane.showMessageDialog(this, message == null ? "Không thể hoàn tất thao tác." : message,
                "Quản lý shipper", JOptionPane.WARNING_MESSAGE);
    }

    // afterWrite means a committed write's refresh, never the write itself.
    static String taskErrorMessage(Throwable error, boolean afterWrite) {
        if (afterWrite) {
            return "Đã lưu thay đổi Shipper thành công, nhưng chưa tải lại được danh sách. "
                    + "Hãy bấm Làm mới để kiểm tra dữ liệu; không thực hiện lại thao tác ghi.";
        }
        if (error instanceof ShipperException) return error.getMessage();
        if (error instanceof InterruptedException) return "Tác vụ bị gián đoạn.";
        if (error instanceof CancellationException) return "Tác vụ đã bị hủy.";
        return "Không thể hoàn tất thao tác dữ liệu. Vui lòng thử tải lại sau.";
    }

    private void loadActiveShipments() {
        Shipper selected = selectedShipper();
        if (selected == null) return;
        int shipperId = selected.getId();
        runTask("Đang tải đơn đang nhận...", () -> service.getActiveShipments(shipperId, session),
                rows -> showActiveShipments(shipperId, rows), false);
    }

    static DefaultTableModel activeShipmentsModel(List<ShipperActiveShipment> rows) {
        DefaultTableModel model = new DefaultTableModel(new Object[]{"Mã vận đơn", "Người nhận",
                "Địa chỉ giao", "Khối lượng (kg)", "Trạng thái", "Mã xe", "Ngày phân công"}, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        for (ShipperActiveShipment row : rows) {
            model.addRow(new Object[]{row.trackingCode(), row.recipientName(), row.deliveryAddress(),
                    row.weightKg(), row.status(), "XE" + row.vehicleId(), row.assignedAt()});
        }
        return model;
    }

    private void showActiveShipments(int shipperId, List<ShipperActiveShipment> rows) {
        JTable list = new JTable(activeShipmentsModel(rows));
        list.setAutoCreateRowSorter(true);
        list.setRowHeight(26);
        JPanel content = new JPanel(new BorderLayout(0, 8));
        content.add(new JLabel(rows.isEmpty() ? "Shipper không có đơn đang nhận."
                : rows.size() + " đơn đang nhận (assignment ACTIVE)"), BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(list);
        scroll.setPreferredSize(new Dimension(780, 280));
        content.add(scroll, BorderLayout.CENTER);
        JOptionPane.showMessageDialog(this, content, "Đơn đang nhận của SP" + shipperId,
                JOptionPane.PLAIN_MESSAGE);
        if (canUpdateUi()) statusLabel.setText(" " + rows.size() + " đơn đang nhận của SP" + shipperId);
    }

    @FunctionalInterface private interface CheckedSupplier<T> { T get() throws Exception; }
    private static final class ShipperEditor extends JDialog {
        private final JTextField nameField = new JTextField(24);
        private final JTextField phoneField = new JTextField(24);
        private final JTextField areaField = new JTextField(24);
        private final JSpinner maxSpinner = new JSpinner(new SpinnerNumberModel(5, 1, Integer.MAX_VALUE, 1));
        private boolean confirmed;

        ShipperEditor(Window owner, Shipper original) {
            super(owner, original == null ? "Thêm shipper" : "Sửa shipper SP" + original.getId(),
                    ModalityType.APPLICATION_MODAL);
            setLayout(new BorderLayout(10, 10));
            JPanel fields = new JPanel(new GridBagLayout());
            fields.setBorder(BorderFactory.createEmptyBorder(15, 15, 5, 15));
            GridBagConstraints c = new GridBagConstraints();
            c.insets = new Insets(5, 5, 5, 5);
            c.anchor = GridBagConstraints.WEST;
            c.fill = GridBagConstraints.HORIZONTAL;
            addField(fields, c, 0, "Họ và tên:", nameField);
            addField(fields, c, 1, "Số điện thoại:", phoneField);
            addField(fields, c, 2, "Khu vực phụ trách:", areaField);
            addField(fields, c, 3, "Số đơn tối đa:", maxSpinner);
            if (original != null) {
                nameField.setText(original.getName());
                phoneField.setText(original.getPhone());
                areaField.setText(original.getServiceArea() == null ? "" : original.getServiceArea());
                maxSpinner.setValue(original.getMaxActiveShipments());
            }
            add(fields, BorderLayout.CENTER);
            JButton save = new JButton("Lưu");
            JButton cancel = new JButton("Hủy");
            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
            buttons.add(save);
            buttons.add(cancel);
            add(buttons, BorderLayout.SOUTH);
            save.addActionListener(event -> {
                if (nameField.getText().trim().isEmpty()) {
                    JOptionPane.showMessageDialog(this, "Vui lòng nhập họ tên.", "Dữ liệu không hợp lệ",
                            JOptionPane.WARNING_MESSAGE);
                    nameField.requestFocus();
                    return;
                }
                confirmed = true;
                dispose();
            });
            cancel.addActionListener(event -> dispose());
            getRootPane().setDefaultButton(save);
            pack();
            setResizable(false);
            setLocationRelativeTo(owner);
        }

        private static void addField(JPanel panel, GridBagConstraints c, int row,
                                     String label, JComponent field) {
            c.gridx = 0; c.gridy = row; c.weightx = 0;
            panel.add(new JLabel(label), c);
            c.gridx = 1; c.weightx = 1;
            panel.add(field, c);
        }

        boolean isConfirmed() { return confirmed; }
        ShipperDraft toDraft() {
            return new ShipperDraft(nameField.getText(), phoneField.getText(), areaField.getText(),
                    (Integer) maxSpinner.getValue());
        }
    }
}
