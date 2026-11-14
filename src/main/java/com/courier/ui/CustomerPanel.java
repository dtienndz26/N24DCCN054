package com.courier.ui;

import com.courier.model.Customer;
import com.courier.service.AdminSession;
import com.courier.service.CustomerService;
import com.courier.service.CustomerService.CustomerDraft;
import com.courier.service.CustomerService.CustomerException;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.event.HierarchyEvent;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

public class CustomerPanel extends JPanel {
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final CustomerService service;
    private final AdminSession session;
    private List<Customer> displayedCustomers = List.of();
    private boolean firstLoadStarted;
    private boolean busy;

    private final JTextField searchField = new JTextField(25);
    private final JComboBox<String> activeFilter = new JComboBox<>(
            new String[]{"Tất cả", "Hoạt động", "Ngừng hoạt động"});
    private final JButton searchButton = new JButton("Tìm kiếm");
    private final JButton refreshButton = new JButton("Làm mới");
    private final JButton addButton = new JButton("Thêm");
    private final JButton editButton = new JButton("Sửa");
    private final JButton detailButton = new JButton("Xem chi tiết");
    private final JButton statusButton = new JButton("Ngừng hoạt động");
    private final JLabel statusLabel = new JLabel(" ");
    private final DefaultTableModel tableModel = new DefaultTableModel(
            new Object[]{"Mã KH", "Họ và tên", "Số điện thoại", "Email", "Địa chỉ", "Trạng thái"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable table = new JTable(tableModel);

    public CustomerPanel(CustomerService service, AdminSession session) {
        this.service = Objects.requireNonNull(service);
        this.session = Objects.requireNonNull(session);
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));

        JLabel title = new JLabel("QUẢN LÝ KHÁCH HÀNG");
        title.setFont(new Font("Segoe UI", Font.BOLD, 18));
        JPanel searchPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        searchPanel.add(new JLabel("Mã / Tên / SĐT:"));
        searchPanel.add(searchField);
        searchPanel.add(new JLabel("Trạng thái:"));
        activeFilter.setPreferredSize(new Dimension(145, activeFilter.getPreferredSize().height));
        searchPanel.add(activeFilter);
        searchPanel.add(searchButton);
        searchPanel.add(refreshButton);
        JPanel topPanel = new JPanel(new BorderLayout(0, 12));
        topPanel.add(title, BorderLayout.NORTH);
        topPanel.add(searchPanel, BorderLayout.SOUTH);
        add(topPanel, BorderLayout.NORTH);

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
            Customer selected = selectedCustomer();
            if (selected != null) openEditor(selected);
        });
        detailButton.addActionListener(event -> showDetails());
        statusButton.addActionListener(event -> toggleStatus());
        searchButton.addActionListener(event -> loadCustomers(null, false));
        searchField.addActionListener(event -> loadCustomers(null, false));
        refreshButton.addActionListener(event -> {
            searchField.setText("");
            activeFilter.setSelectedIndex(0);
            loadCustomers(null, false);
        });
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0
                    && isShowing() && !firstLoadStarted && session.isValid()) {
                firstLoadStarted = true;
                loadCustomers(null, false);
            }
        });
        updateButtons();
    }

    private boolean canUpdateUi() {
        return isDisplayable() && session.isValid();
    }

    private void loadCustomers(Integer selectId, boolean afterWrite) {
        String keyword = searchField.getText();
        Boolean active = switch (activeFilter.getSelectedIndex()) {
            case 1 -> true;
            case 2 -> false;
            default -> null;
        };
        runTask("Đang tải dữ liệu...", () -> service.search(keyword, active, session), customers -> {
            showCustomers(customers);
            if (selectId != null) selectCustomer(selectId);
            statusLabel.setText(" " + customers.size() + " khách hàng");
        }, null, afterWrite);
    }

    private void showCustomers(List<Customer> customers) {
        displayedCustomers = List.copyOf(customers);
        tableModel.setRowCount(0);
        for (Customer customer : displayedCustomers) {
            tableModel.addRow(new Object[]{"KH" + customer.getCustomerId(), customer.getName(),
                    customer.getPhone(), customer.getEmail(), customer.getAddress(),
                    customer.isActive() ? "Hoạt động" : "Ngừng hoạt động"});
        }
        table.clearSelection();
        updateButtons();
    }

    private Customer selectedCustomer() {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) return null;
        int modelRow = table.convertRowIndexToModel(viewRow);
        return modelRow >= 0 && modelRow < displayedCustomers.size()
                ? displayedCustomers.get(modelRow) : null;
    }

    private void selectCustomer(int customerId) {
        for (int modelRow = 0; modelRow < displayedCustomers.size(); modelRow++) {
            if (displayedCustomers.get(modelRow).getCustomerId() == customerId) {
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
        Customer selected = selectedCustomer();
        addButton.setEnabled(!busy);
        editButton.setEnabled(!busy && selected != null);
        detailButton.setEnabled(!busy && selected != null);
        statusButton.setEnabled(!busy && selected != null);
        statusButton.setText(selected != null && !selected.isActive()
                ? "Kích hoạt lại" : "Ngừng hoạt động");
    }

    private void setBusy(boolean value, CustomerDialog dialog) {
        busy = value;
        searchField.setEnabled(!value);
        activeFilter.setEnabled(!value);
        searchButton.setEnabled(!value);
        refreshButton.setEnabled(!value);
        table.setEnabled(!value);
        if (dialog != null && dialog.isDisplayable()) dialog.setBusy(value);
        updateButtons();
    }

    private void openEditor(Customer original) {
        if (busy) return;
        CustomerDialog dialog = new CustomerDialog(original, false);
        dialog.saveButton.addActionListener(event -> {
            CustomerDraft draft = dialog.getDraft();
            runTask("Đang lưu khách hàng...",
                    () -> original == null ? service.create(draft, session)
                            : service.update(original.getCustomerId(), draft, original, session),
                    saved -> {
                        dialog.dispose();
                        if (original == null) {
                            searchField.setText("");
                            activeFilter.setSelectedIndex(0);
                        }
                        loadCustomers(saved.getCustomerId(), true);
                    }, dialog, false);
        });
        dialog.setVisible(true);
    }

    private void showDetails() {
        Customer selected = selectedCustomer();
        if (busy || selected == null) return;
        runTask("Đang tải chi tiết...", () -> service.getById(selected.getCustomerId(), session),
                current -> {
                    if (current.isPresent()) {
                        statusLabel.setText(" " + displayedCustomers.size() + " khách hàng");
                        new CustomerDialog(current.get(), true).setVisible(true);
                    } else {
                        statusLabel.setText(" Không tìm thấy khách hàng");
                        table.clearSelection();
                        JOptionPane.showMessageDialog(this, "Không tìm thấy khách hàng. Vui lòng tải lại.",
                                "Khách hàng", JOptionPane.INFORMATION_MESSAGE);
                    }
                }, null, false);
    }

    private void toggleStatus() {
        Customer original = selectedCustomer();
        if (busy || original == null) return;
        String action = original.isActive() ? "ngừng hoạt động" : "kích hoạt lại";
        int choice = JOptionPane.showConfirmDialog(this,
                "Bạn có muốn " + action + " khách hàng " + original.getName() + "?",
                "Xác nhận", JOptionPane.YES_NO_OPTION);
        if (choice != JOptionPane.YES_OPTION) return;
        runTask("Đang cập nhật trạng thái...",
                () -> service.setActive(original.getCustomerId(), !original.isActive(), original, session),
                saved -> loadCustomers(saved.getCustomerId(), true), null, false);
    }

    private <T> void runTask(String progress, Callable<T> action, Consumer<T> onSuccess,
                             CustomerDialog dialog, boolean afterWrite) {
        if (busy || !canUpdateUi()) return;
        setBusy(true, dialog);
        statusLabel.setText(" " + progress);
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return action.call();
            }

            @Override
            protected void done() {
                T result = null;
                Throwable failure = null;
                try {
                    result = get();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    failure = e;
                } catch (ExecutionException e) {
                    failure = e.getCause();
                } catch (CancellationException e) {
                    failure = e;
                }
                busy = false;
                if (!canUpdateUi()) return;
                setBusy(false, dialog);
                if (failure != null) showFailure(failure, dialog, afterWrite);
                else onSuccess.accept(result);
            }
        }.execute();
    }

    private void showFailure(Throwable failure, CustomerDialog dialog, boolean afterWrite) {
        statusLabel.setText(" Không hoàn tất thao tác");
        if (failure instanceof CustomerException error) {
            if (CustomerService.VALIDATION_ERROR.equals(error.getCode())
                    && dialog != null && dialog.isDisplayable()) {
                dialog.showValidation(error);
                return;
            }
            if (CustomerService.STALE_DATA.equals(error.getCode()) && dialog != null) dialog.dispose();
            JOptionPane.showMessageDialog(this, error.getMessage(), "Khách hàng", JOptionPane.WARNING_MESSAGE);
        } else {
            String message = afterWrite
                    ? "Đã lưu thay đổi nhưng chưa tải được danh sách. Nhấn Làm mới để kiểm tra."
                    : "Không thể truy cập dữ liệu khách hàng. Vui lòng thử lại.";
            JOptionPane.showMessageDialog(this, message, "Lỗi dữ liệu", JOptionPane.ERROR_MESSAGE);
        }
    }

    private final class CustomerDialog extends JDialog {
        private final JTextField nameField = new JTextField(25);
        private final JTextField phoneField = new JTextField(25);
        private final JTextField emailField = new JTextField(25);
        private final JTextField addressField = new JTextField(25);
        private final JButton saveButton = new JButton("Lưu");
        private final JButton closeButton;

        CustomerDialog(Customer customer, boolean detailsOnly) {
            super(SwingUtilities.getWindowAncestor(CustomerPanel.this),
                    detailsOnly ? "Chi tiết khách hàng" : customer == null ? "Thêm khách hàng" : "Sửa khách hàng",
                    ModalityType.APPLICATION_MODAL);
            setDefaultCloseOperation(DISPOSE_ON_CLOSE);

            JPanel fields = new JPanel(new GridBagLayout());
            fields.setBorder(BorderFactory.createEmptyBorder(15, 15, 10, 15));
            GridBagConstraints constraints = new GridBagConstraints();
            constraints.insets = new Insets(5, 5, 5, 5);
            constraints.anchor = GridBagConstraints.WEST;
            constraints.fill = GridBagConstraints.HORIZONTAL;

            int row = 0;
            if (detailsOnly) addField(fields, constraints, row++, "Mã khách hàng:",
                    new JLabel("KH" + customer.getCustomerId()));
            addField(fields, constraints, row++, "Họ và tên:", nameField);
            addField(fields, constraints, row++, "Số điện thoại:", phoneField);
            addField(fields, constraints, row++, "Email:", emailField);
            addField(fields, constraints, row++, "Địa chỉ:", addressField);
            if (detailsOnly) {
                addField(fields, constraints, row++, "Trạng thái:",
                        new JLabel(customer.isActive() ? "Hoạt động" : "Ngừng hoạt động"));
                addField(fields, constraints, row, "Ngày tạo:",
                        new JLabel(customer.getCreatedAt().format(DATE_FORMAT)));
            }
            if (customer != null) {
                nameField.setText(customer.getName());
                phoneField.setText(customer.getPhone());
                emailField.setText(customer.getEmail() == null ? "" : customer.getEmail());
                addressField.setText(customer.getAddress());
            }
            if (detailsOnly) {
                nameField.setEditable(false);
                phoneField.setEditable(false);
                emailField.setEditable(false);
                addressField.setEditable(false);
            }

            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
            if (!detailsOnly) {
                buttons.add(saveButton);
                getRootPane().setDefaultButton(saveButton);
            }
            closeButton = new JButton(detailsOnly ? "Đóng" : "Hủy");
            closeButton.addActionListener(event -> dispose());
            buttons.add(closeButton);

            add(fields, BorderLayout.CENTER);
            add(buttons, BorderLayout.SOUTH);
            pack();
            setMinimumSize(new Dimension(440, getHeight()));
            setLocationRelativeTo(CustomerPanel.this);
        }

        CustomerDraft getDraft() {
            return new CustomerDraft(nameField.getText(), phoneField.getText(),
                    emailField.getText(), addressField.getText());
        }

        void setBusy(boolean value) {
            setDefaultCloseOperation(value ? DO_NOTHING_ON_CLOSE : DISPOSE_ON_CLOSE);
            nameField.setEnabled(!value);
            phoneField.setEnabled(!value);
            emailField.setEnabled(!value);
            addressField.setEnabled(!value);
            saveButton.setEnabled(!value);
            closeButton.setEnabled(!value);
        }

        void showValidation(CustomerException error) {
            JTextField field = switch (error.getField() == null ? "" : error.getField()) {
                case "name" -> nameField;
                case "phone" -> phoneField;
                case "email" -> emailField;
                case "address" -> addressField;
                default -> null;
            };
            JOptionPane.showMessageDialog(this, error.getMessage(), "Dữ liệu không hợp lệ",
                    JOptionPane.WARNING_MESSAGE);
            if (field != null) field.requestFocusInWindow();
        }
    }

    private static void addField(JPanel panel, GridBagConstraints constraints, int row,
                                 String label, JComponent component) {
        constraints.gridy = row;
        constraints.gridx = 0;
        constraints.weightx = 0;
        panel.add(new JLabel(label), constraints);
        constraints.gridx = 1;
        constraints.weightx = 1;
        panel.add(component, constraints);
    }
}
