package com.courier.service;

import com.courier.model.Shipment;
import com.courier.model.enums.ShipmentStatus;
import com.courier.ui.ShipmentPanel;
import java.awt.Component;
import java.awt.Container;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JTable;
import javax.swing.RowFilter;
import javax.swing.RowSorter;
import javax.swing.SortOrder;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;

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
            try {
                Shipment vd1044 = shipment(1044);
                Shipment vd44 = shipment(44);
                Field displayed = ShipmentPanel.class.getDeclaredField("displayed");
                displayed.setAccessible(true);
                displayed.set(panel, List.of(vd1044, vd44));
                DefaultTableModel model = (DefaultTableModel) table.getModel();
                model.addRow(new Object[]{"VD1044", "", "", "", vd1044.weightKg(),
                        vd1044.shippingFee(), "Chờ phân công"});
                model.addRow(new Object[]{"VD44", "", "", "", vd44.weightKg(),
                        vd44.shippingFee(), "Chờ phân công"});
                Method selected = ShipmentPanel.class.getDeclaredMethod("selectedShipment");
                selected.setAccessible(true);
                @SuppressWarnings("unchecked")
                TableRowSorter<DefaultTableModel> sorter =
                        (TableRowSorter<DefaultTableModel>) table.getRowSorter();
                sorter.setSortKeys(List.of(new RowSorter.SortKey(0, SortOrder.ASCENDING)));
                table.setRowSelectionInterval(0, 0);
                check(((Shipment) selected.invoke(panel)).shipmentId() == 1044,
                        "Sorted view row maps to VD1044 ID");
                sorter.setRowFilter(RowFilter.regexFilter("^VD44$", 0));
                table.setRowSelectionInterval(0, 0);
                check(((Shipment) selected.invoke(panel)).shipmentId() == 44,
                        "Filtered view row maps to VD44 ID");

                Method unknown = ShipmentPanel.class.getDeclaredMethod("markOutcomeUnknown");
                unknown.setAccessible(true);
                unknown.invoke(panel);
                check(!button(components, "Tạo đơn").isEnabled()
                        && !button(components, "Sửa").isEnabled()
                        && !button(components, "Hủy đơn").isEnabled(),
                        "Unknown write outcome blocks all new writes until reload");
                Class<?> panelData = Class.forName("com.courier.ui.ShipmentPanel$PanelData");
                var dataConstructor = panelData.getDeclaredConstructor(List.class, List.class, List.class);
                dataConstructor.setAccessible(true);
                Method showData = ShipmentPanel.class.getDeclaredMethod("showData", panelData);
                showData.setAccessible(true);
                showData.invoke(panel, dataConstructor.newInstance(List.of(vd44), List.of(), List.of()));
                check(button(components, "Tạo đơn").isEnabled(),
                        "Successful reload permits new writes again");
            } catch (ReflectiveOperationException error) {
                throw new AssertionError(error);
            }
        });
        System.out.println("S03 panel construction PASS: " + checks + " checks; no JDBC or GUI window");
    }

    private static JButton button(List<Component> components, String label) {
        return components.stream().filter(JButton.class::isInstance).map(JButton.class::cast)
                .filter(item -> label.equals(item.getText())).findFirst().orElseThrow();
    }

    private static Shipment shipment(int id) {
        return new Shipment(id, "VD" + id, 1, "Người nhận", "0901234567",
                "Địa chỉ lấy", "Địa chỉ giao", "Kiện thử", new BigDecimal("2.00"),
                1, new BigDecimal("45000"), BigDecimal.ZERO,
                ShipmentStatus.CHO_PHAN_CONG, null, LocalDateTime.of(2026, 11, 20, 0, 0));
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
