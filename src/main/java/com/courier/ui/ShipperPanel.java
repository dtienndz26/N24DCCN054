package com.courier.ui;

import com.courier.model.Shipper;
import com.courier.model.enums.ShipperWorkStatus;
import com.courier.service.AdminSession;
import com.courier.service.ShipperService;
import com.courier.service.ShipperService.ShipperDraft;
import com.courier.service.ShipperService.ShipperException;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.event.HierarchyEvent;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

public final class ShipperPanel extends JPanel {
    private final ShipperService service;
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
    private final JButton statusButton = new JButton("Tạm nghỉ");
    private final JLabel statusLabel = new JLabel(" ");
    private final DefaultTableModel tableModel = new DefaultTableModel(
            new Object[]{"Mã SP", "Họ và tên", "Số điện thoại", "Khu vực", "Trạng thái",
                    "Giới hạn", "Đang nhận", "Còn trống", "Mã xe"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable table = new JTable(tableModel);

    public ShipperPanel(ShipperService service, AdminSession session) {
        this.service = Objects.requireNonNull(service);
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
        actions.add(statusLabel);
        add(actions, BorderLayout.SOUTH);

        addButton.addActionListener(event -> openEditor(null));
        editButton.addActionListener(event -> {
            Shipper selected = selectedShipper();
            if (selected != null) openEditor(selected);
        });
        detailButton.addActionListener(event -> showDetails());
        statusButton.addActionListener(event -> toggleStatus());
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
                updated -> loadShippers(updated.getId(), true), true);
    }

    private void openEditor(Shipper original) {
        ShipperEditor editor = new ShipperEditor(SwingUtilities.getWindowAncestor(this), original);
        editor.setVisible(true);
        if (!editor.isConfirmed()) return;
        ShipperDraft draft = editor.toDraft();
        if (original == null) {
            runTask("Đang thêm shipper...", () -> service.create(draft, session),
                    created -> loadShippers(created.getId(), true), true);
        } else {
            runTask("Đang lưu hồ sơ...", () -> service.update(original.getId(), draft, original, session),
                    updated -> loadShippers(updated.getId(), true), true);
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
                    onSuccess.accept(result);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    showError("Tác vụ bị gián đoạn.");
                } catch (CancellationException e) {
                    showError("Tác vụ đã bị hủy.");
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof ShipperException business) showError(business.getMessage());
                    else if (cause instanceof SQLException sql) showError(sql.getMessage());
                    else showError(cause == null ? "Có lỗi không xác định." : cause.getMessage());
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
