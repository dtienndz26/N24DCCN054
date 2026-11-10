package com.courier.ui;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public class CustomerPanel extends JPanel {
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Pattern PHONE_PATTERN = Pattern.compile("(?:0\\d{9}|\\+84\\d{9})");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    private final List<Customer> customers = new ArrayList<>();
    private final JTextField searchField = new JTextField(25);
    private final DefaultTableModel tableModel = new DefaultTableModel(
            new Object[]{"Mã KH", "Họ và tên", "Số điện thoại", "Email", "Địa chỉ", "Trạng thái"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable table = new JTable(tableModel);
    private final TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(tableModel);
    private final JButton editButton = new JButton("Sửa");
    private final JButton detailButton = new JButton("Xem chi tiết");
    private final JButton statusButton = new JButton("Ngừng hoạt động");
    private int nextId = 1;

    public CustomerPanel() {
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));

        JLabel title = new JLabel("QUẢN LÝ KHÁCH HÀNG");
        title.setFont(new Font("Segoe UI", Font.BOLD, 18));

        JPanel searchPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        searchPanel.add(new JLabel("Mã / Tên / SĐT:"));
        searchPanel.add(searchField);
        JButton searchButton = new JButton("Tìm kiếm");
        JButton refreshButton = new JButton("Làm mới");
        searchPanel.add(searchButton);
        searchPanel.add(refreshButton);

        JPanel topPanel = new JPanel(new BorderLayout(0, 12));
        topPanel.add(title, BorderLayout.NORTH);
        topPanel.add(searchPanel, BorderLayout.SOUTH);
        add(topPanel, BorderLayout.NORTH);

        table.setRowSorter(sorter);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(26);
        table.getTableHeader().setReorderingAllowed(false);
        table.getSelectionModel().addListSelectionListener(event -> updateButtons());
        add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        JButton addButton = new JButton("Thêm");
        actions.add(addButton);
        actions.add(editButton);
        actions.add(detailButton);
        actions.add(statusButton);
        add(actions, BorderLayout.SOUTH);

        addButton.addActionListener(event -> addCustomer());
        editButton.addActionListener(event -> editCustomer());
        detailButton.addActionListener(event -> showDetails());
        statusButton.addActionListener(event -> toggleStatus());
        searchButton.addActionListener(event -> applySearch());
        searchField.addActionListener(event -> applySearch());
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) { applySearch(); }

            @Override
            public void removeUpdate(DocumentEvent event) { applySearch(); }

            @Override
            public void changedUpdate(DocumentEvent event) { applySearch(); }
        });
        refreshButton.addActionListener(event -> {
            searchField.setText("");
            table.clearSelection();
            refreshTable();
        });

        addSample("Hồ Gia Nguyễn", "0901234567", "nguyen@gmail.com", "1 Lê Văn Việt, Quận 9, TP.HCM", true);
        addSample("Lâm Quốc Thịnh", "0912345678", "thinh@gmail.com", "2 Man Thiện, Quận 9, TP.HCM", true);
        addSample("Phạm Duy Tiến", "0334455667", "tien@ptit.com", "3 Nguyễn Duy Trinh, Quận 2, TP.HCM", false);
        addSample("Nguyễn Văn Trường", "0666777222", "dung@student.com", "4 Hoàng Diệu, Quận 9, TP.HCM", true);
        refreshTable();
    }

    private void addSample(String name, String phone, String email, String address, boolean active) {
        customers.add(new Customer(newId(), name, phone, email, address, active, LocalDate.now()));
    }

    private String newId() {
        return String.format("KH%04d", nextId++);
    }

    private void refreshTable() {
        tableModel.setRowCount(0);
        for (Customer customer : customers) {
            tableModel.addRow(new Object[]{customer.id, customer.name, customer.phone,
                    customer.email, customer.address, customer.active ? "Hoạt động" : "Ngừng hoạt động"});
        }
        updateButtons();
    }

    private void applySearch() {
        String query = normalize(searchField.getText().trim());
        sorter.setRowFilter(query.isEmpty() ? null : new RowFilter<DefaultTableModel, Integer>() {
            @Override
            public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> entry) {
                return normalize(entry.getStringValue(0)).contains(query)
                        || normalize(entry.getStringValue(1)).contains(query)
                        || normalize(entry.getStringValue(2)).contains(query);
            }
        });
        updateButtons();
    }

    private static String normalize(String text) {
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd').replace('Đ', 'D');
        return normalized.toLowerCase(Locale.ROOT);
    }

    private Customer selectedCustomer() {
        int selectedRow = table.getSelectedRow();
        if (selectedRow < 0) {
            return null;
        }
        String id = (String) tableModel.getValueAt(table.convertRowIndexToModel(selectedRow), 0);
        for (Customer customer : customers) {
            if (customer.id.equals(id)) {
                return customer;
            }
        }
        return null;
    }

    private void updateButtons() {
        Customer selected = selectedCustomer();
        editButton.setEnabled(selected != null);
        detailButton.setEnabled(selected != null);
        statusButton.setEnabled(selected != null);
        statusButton.setText(selected != null && !selected.active ? "Kích hoạt lại" : "Ngừng hoạt động");
    }

    private void selectCustomer(String id) {
        for (int modelRow = 0; modelRow < tableModel.getRowCount(); modelRow++) {
            if (id.equals(tableModel.getValueAt(modelRow, 0))) {
                int viewRow = table.convertRowIndexToView(modelRow);
                if (viewRow >= 0) {
                    table.setRowSelectionInterval(viewRow, viewRow);
                    table.scrollRectToVisible(table.getCellRect(viewRow, 0, true));
                }
                return;
            }
        }
    }

    private void addCustomer() {
        CustomerDialog dialog = new CustomerDialog(null, false);
        dialog.setVisible(true);
        if (dialog.saved) {
            Customer customer = new Customer(newId(), dialog.nameField.getText().trim(),
                    dialog.phoneField.getText().trim(), dialog.emailField.getText().trim(),
                    dialog.addressField.getText().trim(), true, LocalDate.now());
            customers.add(customer);
            searchField.setText("");
            refreshTable();
            selectCustomer(customer.id);
        }
    }

    private void editCustomer() {
        Customer customer = selectedCustomer();
        if (customer == null) {
            return;
        }
        CustomerDialog dialog = new CustomerDialog(customer, false);
        dialog.setVisible(true);
        if (dialog.saved) {
            customer.name = dialog.nameField.getText().trim();
            customer.phone = dialog.phoneField.getText().trim();
            customer.email = dialog.emailField.getText().trim();
            customer.address = dialog.addressField.getText().trim();
            refreshTable();
            selectCustomer(customer.id);
        }
    }

    private void showDetails() {
        Customer customer = selectedCustomer();
        if (customer != null) {
            new CustomerDialog(customer, true).setVisible(true);
        }
    }

    private void toggleStatus() {
        Customer customer = selectedCustomer();
        if (customer == null) {
            return;
        }
        String action = customer.active ? "ngừng hoạt động" : "kích hoạt lại";
        int choice = JOptionPane.showConfirmDialog(this,
                "Bạn có muốn " + action + " khách hàng " + customer.name + "?",
                "Xác nhận", JOptionPane.YES_NO_OPTION);
        if (choice == JOptionPane.YES_OPTION) {
            customer.active = !customer.active;
            refreshTable();
            selectCustomer(customer.id);
        }
    }

    private class CustomerDialog extends JDialog {
        private final JTextField nameField = new JTextField(25);
        private final JTextField phoneField = new JTextField(25);
        private final JTextField emailField = new JTextField(25);
        private final JTextField addressField = new JTextField(25);
        private boolean saved;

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
            if (detailsOnly) {
                addField(fields, constraints, row++, "Mã khách hàng:", new JLabel(customer.id));
            }
            addField(fields, constraints, row++, "Họ và tên:", nameField);
            addField(fields, constraints, row++, "Số điện thoại:", phoneField);
            addField(fields, constraints, row++, "Email:", emailField);
            addField(fields, constraints, row++, "Địa chỉ:", addressField);
            if (detailsOnly) {
                addField(fields, constraints, row++, "Trạng thái:",
                        new JLabel(customer.active ? "Hoạt động" : "Ngừng hoạt động"));
                addField(fields, constraints, row, "Ngày tạo:",
                        new JLabel(customer.createdAt.format(DATE_FORMAT)));
            }

            if (customer != null) {
                nameField.setText(customer.name);
                phoneField.setText(customer.phone);
                emailField.setText(customer.email);
                addressField.setText(customer.address);
            }
            if (detailsOnly) {
                nameField.setEditable(false);
                phoneField.setEditable(false);
                emailField.setEditable(false);
                addressField.setEditable(false);
            }

            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
            if (!detailsOnly) {
                JButton saveButton = new JButton("Lưu");
                saveButton.addActionListener(event -> save());
                buttons.add(saveButton);
                getRootPane().setDefaultButton(saveButton);
            }
            JButton closeButton = new JButton(detailsOnly ? "Đóng" : "Hủy");
            closeButton.addActionListener(event -> dispose());
            buttons.add(closeButton);

            add(fields, BorderLayout.CENTER);
            add(buttons, BorderLayout.SOUTH);
            pack();
            setMinimumSize(new Dimension(440, getHeight()));
            setLocationRelativeTo(CustomerPanel.this);
        }

        private void save() {
            String name = nameField.getText().trim();
            String phone = phoneField.getText().trim();
            String email = emailField.getText().trim();
            String address = addressField.getText().trim();
            if (name.length() < 2) {
                showError("Tên khách hàng phải có ít nhất 2 ký tự.", nameField);
            } else if (!PHONE_PATTERN.matcher(phone).matches()) {
                showError("Số điện thoại phải có 10 chữ số bắt đầu bằng 0 hoặc +84 và 9 chữ số.", phoneField);
            } else if (address.isEmpty()) {
                showError("Địa chỉ không được để trống.", addressField);
            } else if (!email.isEmpty() && !EMAIL_PATTERN.matcher(email).matches()) {
                showError("Email không đúng định dạng.", emailField);
            } else {
                saved = true;
                dispose();
            }
        }

        private void showError(String message, JTextField field) {
            JOptionPane.showMessageDialog(this, message, "Dữ liệu không hợp lệ", JOptionPane.WARNING_MESSAGE);
            field.requestFocusInWindow();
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

    private static class Customer {
        private final String id;
        private String name;
        private String phone;
        private String email;
        private String address;
        private boolean active;
        private final LocalDate createdAt;

        Customer(String id, String name, String phone, String email, String address,
                 boolean active, LocalDate createdAt) {
            this.id = id;
            this.name = name;
            this.phone = phone;
            this.email = email;
            this.address = address;
            this.active = active;
            this.createdAt = createdAt;
        }
    }
}
