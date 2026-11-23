package com.courier.ui;

import com.courier.service.AdminSession;
import com.courier.service.ReportService;
import java.awt.Component;
import java.awt.Container;
import java.lang.reflect.Constructor;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;

/** Headless Swing layout and typed sorting checks; no JDBC calls. */
public final class ReportPanelSmoke {
    private static int checks;
    private ReportPanelSmoke() { }

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        SwingUtilities.invokeAndWait(() -> {
            try {
                Constructor<AdminSession> constructor = AdminSession.class
                        .getDeclaredConstructor(int.class, String.class);
                constructor.setAccessible(true);
                AdminSession session = constructor.newInstance(1, "offline-admin");
                ReportService service = new ReportService();
                DashboardPanel dashboard = new DashboardPanel(service, session);
                ReportPanel report = new ReportPanel(service, session);
                check(find(dashboard, JTable.class).size() == 2, "Dashboard has two work tables");
                check(find(dashboard, JButton.class).stream()
                        .filter(button -> "Làm mới".equals(button.getText())).count() == 1,
                        "Dashboard has one refresh button");
                List<JTabbedPane> tabbed = find(report, JTabbedPane.class);
                check(tabbed.size() == 1 && tabbed.getFirst().getTabCount() == 4,
                        "ReportPanel has four report tabs");
                check(find(report, JTable.class).size() == 5, "COD has separate reconciliation and missing-COD tables");
                List<JButton> actions = find(report, JButton.class).stream()
                        .filter(button -> button.getText() != null && !button.getText().isBlank()).toList();
                check(actions.size() == 4, "each tab has one read-only report action");
                for (JButton button : actions) {
                    check("Xem báo cáo".equals(button.getText()), "no payment write action in reports");
                }
                JTable shipment = find(tabbed.getFirst().getComponentAt(0), JTable.class).getFirst();
                DefaultTableModel shipmentModel = (DefaultTableModel) shipment.getModel();
                check(shipmentModel.getColumnClass(1) == LocalDateTime.class, "shipment date is typed");
                shipmentModel.addRow(new Object[]{"VD1", LocalDateTime.of(2026, 11, 22, 10, 0),
                        "STANDARD", "DA_GIAO", new BigDecimal("100000")});
                shipmentModel.addRow(new Object[]{"VD2", LocalDateTime.of(2026, 11, 17, 10, 0),
                        "STANDARD", "DA_GIAO", new BigDecimal("9000")});
                shipment.getRowSorter().toggleSortOrder(1);
                check(shipment.convertRowIndexToModel(0) == 1, "date sort is chronological");
                JTable shipper = find(tabbed.getFirst().getComponentAt(1), JTable.class).getFirst();
                DefaultTableModel shipperModel = (DefaultTableModel) shipper.getModel();
                shipperModel.addRow(new Object[]{"SP1", 1, 1, 2, new BigDecimal("50.0")});
                shipperModel.addRow(new Object[]{"SP2", 0, 0, 0, null});
                JLabel rate = (JLabel) shipper.getCellRenderer(0, 4)
                        .getTableCellRendererComponent(shipper, shipper.getValueAt(0, 4),
                                false, false, 0, 4);
                check("50%".equals(rate.getText()), "success rate renders as percent, not money");
                JLabel noRate = (JLabel) shipper.getCellRenderer(1, 4)
                        .getTableCellRendererComponent(shipper, shipper.getValueAt(1, 4),
                                false, false, 1, 4);
                check("Chưa có dữ liệu".equals(noRate.getText()), "zero denominator has clear label");
                JTable fees = find(tabbed.getFirst().getComponentAt(2), JTable.class).getFirst();
                DefaultTableModel feeModel = (DefaultTableModel) fees.getModel();
                check(feeModel.getColumnClass(2) == BigDecimal.class, "fee amount is typed");
                feeModel.addRow(new Object[]{java.time.LocalDate.of(2026, 11, 17), 1,
                        new BigDecimal("100000")});
                feeModel.addRow(new Object[]{java.time.LocalDate.of(2026, 11, 22), 1,
                        new BigDecimal("9000")});
                fees.getRowSorter().toggleSortOrder(2);
                check(fees.convertRowIndexToModel(0) == 1, "fee sort is numeric");
                check(feeModel.getColumnClass(0) == java.time.LocalDate.class,
                        "day grouping keeps a date key");
                check(find(tabbed.getFirst().getComponentAt(3), JTable.class).size() == 2,
                        "missing COD stays separate from collected rows");
            } catch (Exception e) { throw new AssertionError(e); }
        });
        System.out.println("P06 ReportPanelSmoke PASS: " + checks + " checks; no JDBC/GUI window.");
    }

    private static <T> List<T> find(Component root, Class<T> type) {
        List<T> result = new ArrayList<>();
        if (type.isInstance(root)) result.add(type.cast(root));
        if (root instanceof Container container) {
            for (Component child : container.getComponents()) result.addAll(find(child, type));
        }
        return result;
    }
    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }
}
