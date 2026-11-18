package com.courier.ui;

import com.courier.model.Customer;
import com.courier.model.ServiceType;
import com.courier.model.Shipment;
import com.courier.model.enums.ShipmentStatus;
import com.courier.service.AdminSession;
import com.courier.service.CustomerService;
import com.courier.service.ShipmentService;
import com.courier.service.ShipmentService.FeeQuote;
import com.courier.service.ShipmentService.ShipmentFilter;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.event.HierarchyEvent;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/** S03 shipment list and fee preview. Writes wait for the S04 transaction API. */
public final class ShipmentPanel extends JPanel {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final String[] STATUS_NAMES = {"Tất cả", "Chờ phân công", "Đã phân công",
            "Đã lấy hàng", "Đang giao", "Đã giao", "Giao thất bại", "Chờ hoàn hàng",
            "Đã hoàn hàng", "Đã hủy"};
    private static final ShipmentStatus[] STATUSES = {null, ShipmentStatus.CHO_PHAN_CONG,
            ShipmentStatus.DA_PHAN_CONG, ShipmentStatus.DA_LAY_HANG, ShipmentStatus.DANG_GIAO,
            ShipmentStatus.DA_GIAO, ShipmentStatus.GIAO_THAT_BAI, ShipmentStatus.CHO_HOAN_HANG,
            ShipmentStatus.DA_HOAN_HANG, ShipmentStatus.DA_HUY};

    private final ShipmentService shipments;
    private final CustomerService customers;
    private final AdminSession session;
    private List<Shipment> displayed = List.of();
    private List<Customer> customerChoices = List.of();
    private List<ServiceType> serviceChoices = List.of();
    private Map<Integer, String> customerNames = Map.of();
    private Map<Integer, String> serviceNames = Map.of();
    private boolean firstLoadStarted;
    private boolean busy;

    private final JTextField codeField = new JTextField(10);
    private final JTextField recipientField = new JTextField(13);
    private final JTextField fromField = new JTextField(10);
    private final JTextField toField = new JTextField(10);
    private final JComboBox<String> statusFilter = new JComboBox<>(STATUS_NAMES);
    private final JButton searchButton = new JButton("Tìm kiếm");
    private final JButton refreshButton = new JButton("Làm mới");
    private final JButton createButton = new JButton("Tạo đơn");
    private final JButton detailButton = new JButton("Xem chi tiết");
    private final JButton editButton = new JButton("Sửa");
    private final JButton cancelButton = new JButton("Hủy đơn");
    private final JLabel progressLabel = new JLabel(" ");
    private final DefaultTableModel tableModel = new DefaultTableModel(
            new Object[]{"Mã đơn", "Người gửi", "Người nhận", "Dịch vụ", "Kg", "Phí", "Trạng thái"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
        @Override public Class<?> getColumnClass(int column) {
            return column == 4 || column == 5 ? BigDecimal.class : String.class;
        }
    };
    private final JTable table = new JTable(tableModel);

    public ShipmentPanel(ShipmentService shipments, CustomerService customers, AdminSession session) {
        this.shipments = Objects.requireNonNull(shipments);
        this.customers = Objects.requireNonNull(customers);
        this.session = Objects.requireNonNull(session);
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));

        JLabel title = new JLabel("QUẢN LÝ VẬN ĐƠN");
        title.setFont(new Font("Segoe UI", Font.BOLD, 18));
        JPanel firstRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        firstRow.add(new JLabel("Mã đơn:")); firstRow.add(codeField);
        firstRow.add(new JLabel("Người nhận:")); firstRow.add(recipientField);
        firstRow.add(searchButton); firstRow.add(refreshButton);
        JPanel secondRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        secondRow.add(new JLabel("Trạng thái:")); secondRow.add(statusFilter);
        secondRow.add(new JLabel("Từ (yyyy-MM-dd):")); secondRow.add(fromField);
        secondRow.add(new JLabel("Đến:")); secondRow.add(toField);
        JPanel filters = new JPanel(new GridLayout(2, 1, 0, 5));
        filters.add(firstRow); filters.add(secondRow);
        JPanel top = new JPanel(new BorderLayout(0, 12));
        top.add(title, BorderLayout.NORTH); top.add(filters, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        table.setRowSorter(new TableRowSorter<>(tableModel));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(26);
        table.getTableHeader().setReorderingAllowed(false);
        table.getSelectionModel().addListSelectionListener(event -> updateButtons());
        DefaultTableCellRenderer moneyRenderer = new DefaultTableCellRenderer() {
            @Override protected void setValue(Object value) {
                setText(value instanceof BigDecimal money ? money(money) : "");
            }
            @Override public Component getTableCellRendererComponent(JTable source, Object value,
                    boolean selected, boolean focused, int row, int column) {
                super.getTableCellRendererComponent(source, value, selected, focused, row, column);
                setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 8));
                return this;
            }
        };
        moneyRenderer.setHorizontalAlignment(SwingConstants.RIGHT);
        table.getColumnModel().getColumn(5).setCellRenderer(moneyRenderer);
        DefaultTableCellRenderer statusRenderer = new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable source, Object value,
                    boolean selected, boolean focused, int row, int column) {
                super.getTableCellRendererComponent(source, value, selected, focused, row, column);
                setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 2));
                return this;
            }
        };
        table.getColumnModel().getColumn(6).setCellRenderer(statusRenderer);
        int[] widths = {75, 135, 125, 150, 55, 95, 120};
        for (int column = 0; column < widths.length; column++) {
            table.getColumnModel().getColumn(column).setPreferredWidth(widths[column]);
        }
        add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.add(createButton); actions.add(detailButton);
        actions.add(editButton); actions.add(cancelButton); actions.add(progressLabel);
        add(actions, BorderLayout.SOUTH);
        searchButton.addActionListener(event -> loadShipments());
        codeField.addActionListener(event -> loadShipments());
        recipientField.addActionListener(event -> loadShipments());
        refreshButton.addActionListener(event -> {
            codeField.setText(""); recipientField.setText("");
            fromField.setText(""); toField.setText(""); statusFilter.setSelectedIndex(0);
            loadShipments();
        });
        createButton.addActionListener(event -> openEditor(null));
        editButton.addActionListener(event -> openEditor(selectedShipment()));
        cancelButton.addActionListener(event -> showPendingWrite());
        detailButton.addActionListener(event -> showDetails());
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0
                    && isShowing() && !firstLoadStarted && session.isValid()) {
                firstLoadStarted = true;
                loadShipments();
            }
        });
        updateButtons();
    }

    private void loadShipments() {
        if (busy || !canUpdateUi()) return;
        ShipmentFilter filter;
        try {
            filter = new ShipmentFilter(null, codeField.getText(), recipientField.getText(),
                    STATUSES[statusFilter.getSelectedIndex()], parseDate(fromField.getText()),
                    parseDate(toField.getText()));
        } catch (DateTimeParseException error) {
            JOptionPane.showMessageDialog(this, "Ngày cần có dạng yyyy-MM-dd.",
                    "Bộ lọc vận đơn", JOptionPane.WARNING_MESSAGE);
            return;
        }
        runTask("Đang tải vận đơn...", () -> new PanelData(shipments.search(filter, session),
                customers.search("", null, session), shipments.listAllServices(session)), this::showData);
    }

    private static LocalDate parseDate(String text) {
        return text.isBlank() ? null : LocalDate.parse(text.trim(), DATE);
    }

    private void showData(PanelData data) {
        displayed = List.copyOf(data.shipments());
        customerChoices = List.copyOf(data.customers());
        serviceChoices = List.copyOf(data.services());
        Map<Integer, String> senders = new HashMap<>();
        for (Customer customer : customerChoices) senders.put(customer.getCustomerId(), customer.getName());
        customerNames = Map.copyOf(senders);
        Map<Integer, String> services = new HashMap<>();
        for (ServiceType service : serviceChoices) services.put(service.serviceTypeId(), service.name());
        serviceNames = Map.copyOf(services);
        tableModel.setRowCount(0);
        for (Shipment row : displayed) {
            tableModel.addRow(new Object[]{row.trackingCode(), customerName(row.senderCustomerId()),
                    row.recipientName(), serviceName(row.serviceTypeId()), row.weightKg(),
                    row.shippingFee(), statusName(row.status())});
        }
        table.clearSelection();
        progressLabel.setText(" " + displayed.size() + " vận đơn");
        updateButtons();
    }

    private Shipment selectedShipment() {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) return null;
        int modelRow = table.convertRowIndexToModel(viewRow);
        return modelRow >= 0 && modelRow < displayed.size() ? displayed.get(modelRow) : null;
    }

    private void updateButtons() {
        Shipment selected = selectedShipment();
        boolean ready = !busy && session.isValid();
        createButton.setEnabled(ready);
        detailButton.setEnabled(ready && selected != null);
        editButton.setEnabled(ready && selected != null
                && selected.status() == ShipmentStatus.CHO_PHAN_CONG);
        cancelButton.setEnabled(ready && selected != null
                && (selected.status() == ShipmentStatus.CHO_PHAN_CONG
                    || selected.status() == ShipmentStatus.DA_PHAN_CONG));
        editButton.setToolTipText("Chỉ đơn chờ phân công được sửa; thao tác lưu chờ S04.");
        cancelButton.setToolTipText("Chỉ đơn chưa lấy hàng được hủy; thao tác hủy chờ S04.");
    }

    private void setBusy(boolean value) {
        busy = value;
        for (JComponent component : new JComponent[]{codeField, recipientField, fromField, toField,
                statusFilter, searchButton, refreshButton, table}) component.setEnabled(!value);
        updateButtons();
    }

    private boolean canUpdateUi() { return isDisplayable() && session.isValid(); }

    private <T> void runTask(String progress, Callable<T> action, Consumer<T> success) {
        if (busy || !canUpdateUi()) return;
        setBusy(true);
        progressLabel.setText(" " + progress);
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return action.call(); }

            @Override protected void done() {
                T value = null;
                Throwable failure = null;
                try { value = get(); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); failure = e; }
                catch (ExecutionException e) { failure = e.getCause(); }
                catch (CancellationException e) { failure = e; }
                busy = false;
                if (!canUpdateUi()) return;
                setBusy(false);
                if (failure == null) success.accept(value);
                else showFailure(failure);
            }
        }.execute();
    }

    private void showFailure(Throwable failure) {
        progressLabel.setText(" Không tải được dữ liệu");
        String message = failure instanceof ShipmentService.ShipmentException error
                ? error.getMessage() : "Không thể truy cập dữ liệu vận đơn. Vui lòng thử lại.";
        JOptionPane.showMessageDialog(this, message, "Vận đơn", JOptionPane.WARNING_MESSAGE);
    }

    private void showDetails() {
        Shipment selected = selectedShipment();
        if (selected == null || busy) return;
        runTask("Đang tải chi tiết...", () -> shipments.getById(selected.shipmentId(), session), result -> {
            if (result.isEmpty()) {
                JOptionPane.showMessageDialog(this, "Không tìm thấy vận đơn. Vui lòng làm mới.",
                        "Vận đơn", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            Shipment row = result.get();
            JTextArea details = new JTextArea(17, 48);
            details.setEditable(false);
            details.setText("Mã vận đơn: " + row.trackingCode() + "\nNgày tạo: " + DATE_TIME.format(row.createdAt())
                    + "\nTrạng thái: " + statusName(row.status())
                    + "\nNgười gửi: " + customerName(row.senderCustomerId())
                    + "\nNgười nhận: " + row.recipientName() + " — " + row.recipientPhone()
                    + "\nĐịa chỉ lấy: " + row.pickupAddress()
                    + "\nĐịa chỉ giao: " + row.deliveryAddress()
                    + "\nHàng hóa: " + row.goodsDescription()
                    + "\nDịch vụ: " + serviceName(row.serviceTypeId())
                    + "\nTrọng lượng: " + row.weightKg().toPlainString() + " kg"
                    + "\nPhí đã lưu: " + money(row.shippingFee())
                    + "\nCOD: " + money(row.codAmount())
                    + "\nGhi chú: " + (row.notes() == null ? "" : row.notes()));
            details.setCaretPosition(0);
            JOptionPane.showMessageDialog(this, new JScrollPane(details), "Chi tiết " + row.trackingCode(),
                    JOptionPane.PLAIN_MESSAGE);
        });
    }

    private void openEditor(Shipment original) {
        if (busy || !canUpdateUi()) return;
        new ShipmentDialog(original).setVisible(true);
    }

    private void showPendingWrite() {
        JOptionPane.showMessageDialog(this,
                "Chức năng ghi vận đơn đang chờ S04 để lưu vận đơn và lịch sử trong cùng transaction.",
                "Vận đơn", JOptionPane.INFORMATION_MESSAGE);
    }

    private String customerName(int id) { return customerNames.getOrDefault(id, "KH" + id); }
    private String serviceName(int id) { return serviceNames.getOrDefault(id, "Dịch vụ #" + id); }

    private static String money(BigDecimal amount) {
        return NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN")).format(amount) + " đ";
    }

    private static String statusName(ShipmentStatus status) {
        for (int i = 1; i < STATUSES.length; i++) {
            if (STATUSES[i] == status) return STATUS_NAMES[i];
        }
        return status.name();
    }

    private record PanelData(List<Shipment> shipments, List<Customer> customers,
                             List<ServiceType> services) { }

    private final class ShipmentDialog extends JDialog {
        private final Shipment original;
        private final JComboBox<Customer> senderBox = new JComboBox<>();
        private final JTextField recipientName = new JTextField(29);
        private final JTextField recipientPhone = new JTextField(29);
        private final JTextField pickup = new JTextField(29);
        private final JTextField delivery = new JTextField(29);
        private final JTextField goods = new JTextField(29);
        private final JTextField weight = new JTextField(12);
        private final JComboBox<ServiceType> serviceBox = new JComboBox<>();
        private final JTextField cod = new JTextField("0", 12);
        private final JTextArea notes = new JTextArea(3, 29);
        private final JLabel quoteLabel = new JLabel("Chọn dịch vụ và nhập trọng lượng.");
        private final Timer quoteTimer = new Timer(350, event -> requestQuote());
        private FeeQuote currentQuote;
        private int quoteVersion;

        ShipmentDialog(Shipment original) {
            super(SwingUtilities.getWindowAncestor(ShipmentPanel.this),
                    original == null ? "Tạo vận đơn" : "Sửa " + original.trackingCode(),
                    ModalityType.APPLICATION_MODAL);
            this.original = original;
            quoteTimer.setRepeats(false);
            setDefaultCloseOperation(DISPOSE_ON_CLOSE);
            JPanel form = new JPanel(new GridBagLayout());
            form.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
            int row = 0;
            addField(form, row++, "Khách hàng gửi:", senderBox);
            addField(form, row++, "Người nhận:", recipientName);
            addField(form, row++, "SĐT người nhận:", recipientPhone);
            addField(form, row++, "Địa chỉ lấy hàng:", pickup);
            addField(form, row++, "Địa chỉ giao hàng:", delivery);
            addField(form, row++, "Mô tả hàng hóa:", goods);
            addField(form, row++, "Trọng lượng (kg):", weight);
            addField(form, row++, "Dịch vụ:", serviceBox);
            addField(form, row++, "Tiền COD (đ):", cod);
            addField(form, row++, "Ghi chú:", new JScrollPane(notes));
            if (original != null) addField(form, row++, "Phí đã lưu:",
                    new JLabel(money(original.shippingFee())));
            addField(form, row++, "Phí dự kiến:", quoteLabel);
            GridBagConstraints filler = new GridBagConstraints();
            filler.gridx = 0; filler.gridy = row; filler.weighty = 1;
            form.add(Box.createVerticalGlue(), filler);
            senderBox.setRenderer(new ChoiceRenderer());
            serviceBox.setRenderer(new ChoiceRenderer());
            for (Customer customer : customerChoices) {
                if (original != null || customer.isActive()) senderBox.addItem(customer);
            }
            for (ServiceType service : serviceChoices) {
                if (service.active()) serviceBox.addItem(service);
            }
            if (original != null) {
                senderBox.setSelectedIndex(-1);
                serviceBox.setSelectedIndex(-1);
                for (int i = 0; i < senderBox.getItemCount(); i++) {
                    if (senderBox.getItemAt(i).getCustomerId() == original.senderCustomerId())
                        senderBox.setSelectedIndex(i);
                }
                for (int i = 0; i < serviceBox.getItemCount(); i++) {
                    if (serviceBox.getItemAt(i).serviceTypeId() == original.serviceTypeId())
                        serviceBox.setSelectedIndex(i);
                }
                senderBox.setEnabled(false);
                recipientName.setText(original.recipientName());
                recipientPhone.setText(original.recipientPhone());
                pickup.setText(original.pickupAddress());
                delivery.setText(original.deliveryAddress());
                goods.setText(original.goodsDescription());
                weight.setText(original.weightKg().toPlainString());
                cod.setText(original.codAmount().toPlainString());
                notes.setText(original.notes() == null ? "" : original.notes());
            }
            senderBox.addActionListener(event -> {
                if (original == null && senderBox.getSelectedItem() instanceof Customer customer)
                    pickup.setText(customer.getAddress());
            });
            if (original == null && senderBox.getSelectedItem() instanceof Customer customer)
                pickup.setText(customer.getAddress());
            serviceBox.addActionListener(event -> scheduleQuote());
            weight.getDocument().addDocumentListener(new DocumentListener() {
                @Override public void insertUpdate(DocumentEvent e) { scheduleQuote(); }
                @Override public void removeUpdate(DocumentEvent e) { scheduleQuote(); }
                @Override public void changedUpdate(DocumentEvent e) { scheduleQuote(); }
            });

            JButton validateButton = new JButton("Kiểm tra dữ liệu");
            JButton saveButton = new JButton("Lưu (chờ S04)");
            saveButton.setEnabled(false);
            saveButton.setToolTipText("S04 sẽ bổ sung transaction lưu vận đơn và tracking log.");
            JButton closeButton = new JButton("Đóng");
            validateButton.addActionListener(event -> validateForm());
            closeButton.addActionListener(event -> dispose());
            JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT));
            footer.add(validateButton); footer.add(saveButton); footer.add(closeButton);
            add(new JScrollPane(form), BorderLayout.CENTER);
            add(footer, BorderLayout.SOUTH);
            setSize(650, 480);
            setLocationRelativeTo(ShipmentPanel.this);
            if (original != null) scheduleQuote();
        }

        private void addField(JPanel form, int row, String label, JComponent component) {
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0; c.gridy = row; c.anchor = GridBagConstraints.WEST;
            c.insets = new Insets(4, 4, 4, 10);
            form.add(new JLabel(label), c);
            c.gridx = 1; c.weightx = 1; c.fill = GridBagConstraints.HORIZONTAL;
            form.add(component, c);
        }

        private void scheduleQuote() {
            currentQuote = null;
            quoteVersion++;
            quoteLabel.setText("Đang kiểm tra...");
            quoteTimer.restart();
        }

        private void requestQuote() {
            if (!isDisplayable() || !canUpdateUi()) return;
            ServiceType service = (ServiceType) serviceBox.getSelectedItem();
            if (service == null || weight.getText().isBlank()) {
                quoteLabel.setText("Chọn dịch vụ và nhập trọng lượng.");
                return;
            }
            BigDecimal kilograms;
            try { kilograms = new BigDecimal(weight.getText().trim()); }
            catch (NumberFormatException e) {
                quoteLabel.setText("Trọng lượng không hợp lệ.");
                return;
            }
            int version = quoteVersion;
            quoteLabel.setText("Đang tính phí...");
            new SwingWorker<FeeQuote, Void>() {
                @Override protected FeeQuote doInBackground() throws SQLException, ShipmentService.ShipmentException {
                    return shipments.quoteFee(kilograms, service.serviceTypeId(), session);
                }

                @Override protected void done() {
                    FeeQuote value = null;
                    Throwable failure = null;
                    try { value = get(); }
                    catch (InterruptedException e) { Thread.currentThread().interrupt(); failure = e; }
                    catch (ExecutionException e) { failure = e.getCause(); }
                    catch (CancellationException e) { failure = e; }
                    if (version != quoteVersion || !isDisplayable() || !canUpdateUi()) return;
                    if (failure == null) {
                        currentQuote = value;
                        quoteLabel.setText(money(value.totalFee()));
                    } else if (failure instanceof ShipmentService.ShipmentException business) {
                        quoteLabel.setText(business.getMessage());
                    } else {
                        quoteLabel.setText("Không thể đọc bảng giá. Thử lại sau.");
                    }
                }
            }.execute();
        }

        private void validateForm() {
            String error = validationError();
            JOptionPane.showMessageDialog(this, error == null
                            ? "Dữ liệu hợp lệ. Chức năng lưu đang chờ S04."
                            : error,
                    "Kiểm tra vận đơn", error == null
                            ? JOptionPane.INFORMATION_MESSAGE : JOptionPane.WARNING_MESSAGE);
        }

        private String validationError() {
            if (senderBox.getSelectedItem() == null) return "Chọn khách hàng gửi đang hoạt động.";
            if (required(recipientName, 100) || required(recipientPhone, 20)
                    || required(pickup, 255) || required(delivery, 255) || required(goods, 255))
                return "Điền đủ thông tin người nhận, địa chỉ và hàng hóa đúng giới hạn ký tự.";
            if (!recipientPhone.getText().trim().matches("(?:0[0-9]{9}|\\+84[0-9]{9})"))
                return "Số điện thoại người nhận không hợp lệ.";
            if (notes.getText().length() > 500) return "Ghi chú không quá 500 ký tự.";
            try {
                BigDecimal amount = new BigDecimal(cod.getText().trim());
                if (amount.signum() < 0 || amount.stripTrailingZeros().scale() > 0
                        || amount.precision() > 12) return "Tiền COD phải là số nguyên không âm, tối đa 12 chữ số.";
            } catch (NumberFormatException e) { return "Tiền COD không hợp lệ."; }
            if (serviceBox.getSelectedItem() == null) return "Chọn dịch vụ đang hoạt động.";
            if (currentQuote == null) return "Chưa có phí hợp lệ. Kiểm tra trọng lượng, dịch vụ hoặc đợi tính phí.";
            return null;
        }

        private boolean required(JTextField field, int maxLength) {
            int length = field.getText().trim().length();
            return length == 0 || length > maxLength;
        }

        private final class ChoiceRenderer extends DefaultListCellRenderer {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean selected, boolean focused) {
                super.getListCellRendererComponent(list, value, index, selected, focused);
                if (value instanceof Customer customer)
                    setText("KH" + customer.getCustomerId() + " — " + customer.getName());
                else if (value instanceof ServiceType service)
                    setText(service.name());
                return this;
            }
        }
    }
}
