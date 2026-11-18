package com.courier.service;

import com.courier.ui.ShipmentPanel;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JTable;
import javax.swing.SwingUtilities;

/** Headless S03 construction check. It opens no JDBC connection or Swing window. */
public final class ShipmentPanelSmoke {
    private static int checks;

    private ShipmentPanelSmoke() { }

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        SwingUtilities.invokeAndWait(() -> {
            ShipmentPanel panel = new ShipmentPanel(new ShipmentService(),
                    new CustomerService(), new AdminSession(1, "smoke"));
            List<Component> components = new ArrayList<>();
            collect(panel, components);
            JTable table = components.stream().filter(JTable.class::isInstance)
                    .map(JTable.class::cast).findFirst().orElseThrow();
            check(table.getRowCount() == 0 && !table.getModel().isCellEditable(0, 0),
                    "Table should start empty and read-only");
            check(button(components, "Tạo đơn").isEnabled(), "Create form should be available");
            check(!button(components, "Sửa").isEnabled(), "Edit should require a selected eligible row");
            check(!button(components, "Hủy đơn").isEnabled(), "Cancel should require an eligible row");
            check(!button(components, "Xem chi tiết").isEnabled(), "Detail should require a row");
        });
        System.out.println("S03 panel construction PASS: " + checks + " checks; no JDBC or GUI window");
    }

    private static JButton button(List<Component> components, String label) {
        return components.stream().filter(JButton.class::isInstance).map(JButton.class::cast)
                .filter(item -> label.equals(item.getText())).findFirst().orElseThrow();
    }

    private static void collect(Component component, List<Component> items) {
        items.add(component);
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) collect(child, items);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
}
