package com.courier.ui;

import com.courier.factory.VehicleFactory;
import com.courier.model.Shipper;
import com.courier.model.Vehicle;
import com.courier.model.enums.ShipperWorkStatus;
import com.courier.model.enums.VehicleStatus;
import com.courier.model.enums.VehicleType;
import com.courier.service.AdminSession;
import com.courier.service.ShipperService;
import com.courier.service.VehicleService;
import java.awt.Component;
import java.awt.Container;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import javax.swing.*;

/** Lightweight Swing checks; no real database, modal dialog or native window. */
public final class VehiclePanelSmoke {
    private static int checks;
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        checks++;
    }
    private static Object field(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }
    private static AdminSession session() throws Exception {
        Constructor<AdminSession> constructor = AdminSession.class.getDeclaredConstructor(int.class, String.class);
        constructor.setAccessible(true);
        return constructor.newInstance(1, "offline");
    }
    private static boolean buttonNamed(Container parent, String text) {
        for (Component child : parent.getComponents()) {
            if (child instanceof JButton button && text.equals(button.getText())) return true;
            if (child instanceof Container nested && buttonNamed(nested, text)) return true;
        }
        return false;
    }
    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        AdminSession session = session();
        VehiclePanel[] panel = new VehiclePanel[1];
        List<Vehicle> sample = List.of(
                VehicleFactory.create(2, "51D-234.56", VehicleType.VAN,
                        new BigDecimal("500.00"), VehicleStatus.ACTIVE),
                VehicleFactory.create(8, "59A1-123.45", VehicleType.MOTORBIKE,
                        new BigDecimal("50.00"), VehicleStatus.MAINTENANCE));
        SwingUtilities.invokeAndWait(() -> {
            try {
                panel[0] = new VehiclePanel(new VehicleService(), session);
                check(!(boolean) field(panel[0], "firstLoadStarted"), "Loaded before card shown");
                check(!buttonNamed(panel[0], "Xóa xe chưa dùng"), "Physical delete button remains");
                check(buttonNamed(panel[0], "Thêm") && buttonNamed(panel[0], "Sửa")
                        && buttonNamed(panel[0], "Đổi trạng thái")
                        && buttonNamed(panel[0], "Làm mới"), "Missing C05 actions");
                JComboBox<?> types = (JComboBox<?>) field(panel[0], "typeFilter");
                JComboBox<?> statuses = (JComboBox<?>) field(panel[0], "statusFilter");
                check(types.getItemCount() == 4 && statuses.getItemCount() == 4, "Missing filters");
                Method show = VehiclePanel.class.getDeclaredMethod("showVehicles", List.class);
                show.setAccessible(true);
                show.invoke(panel[0], sample);
                JTable table = (JTable) field(panel[0], "table");
                check(table.getRowCount() == 2 && table.getValueAt(0, 0).equals("XE2")
                        && table.getValueAt(1, 0).equals("XE8"), "Vehicle IDs/list display");
                check(table.getValueAt(0, 2).equals("Xe van")
                        && table.getValueAt(1, 4).equals("Bảo trì"), "Vehicle type/status labels");
                table.getRowSorter().setSortKeys(List.of(new RowSorter.SortKey(0, SortOrder.DESCENDING)));
                table.setRowSelectionInterval(0, 0);
                Method selected = VehiclePanel.class.getDeclaredMethod("selectedVehicle");
                selected.setAccessible(true);
                check(((Vehicle) selected.invoke(panel[0])).getId() == 8, "Sorted row selected wrong vehicle");
                Field firstLoad = VehiclePanel.class.getDeclaredField("firstLoadStarted");
                firstLoad.setAccessible(true);
                firstLoad.set(panel[0], true);
                panel[0].addNotify();
            } catch (Exception e) { throw new RuntimeException(e); }
        });

        CountDownLatch completed = new CountDownLatch(1);
        AtomicBoolean workOnEdt = new AtomicBoolean(true);
        AtomicBoolean updateOnEdt = new AtomicBoolean();
        SwingUtilities.invokeAndWait(() -> {
            try {
                Class<?> supplier = Class.forName("com.courier.ui.VehiclePanel$CheckedSupplier");
                Object task = Proxy.newProxyInstance(supplier.getClassLoader(), new Class<?>[]{supplier},
                        (proxy, method, values) -> {
                            workOnEdt.set(SwingUtilities.isEventDispatchThread());
                            return sample;
                        });
                Method run = VehiclePanel.class.getDeclaredMethod("runTask", String.class, supplier,
                        Consumer.class, boolean.class);
                run.setAccessible(true);
                run.invoke(panel[0], "Loading", task, (Consumer<Object>) rows -> {
                    updateOnEdt.set(SwingUtilities.isEventDispatchThread());
                    completed.countDown();
                }, false);
                check(!(boolean) ((JButton) field(panel[0], "editButton")).isEnabled(),
                        "Write action enabled during worker");
            } catch (Exception e) { throw new RuntimeException(e); }
        });
        check(completed.await(5, TimeUnit.SECONDS), "Worker callback missing");
        check(!workOnEdt.get() && updateOnEdt.get(), "JDBC task/GUI callback on wrong thread");
        SwingUtilities.invokeAndWait(() -> {
            try {
                check(((JLabel) field(panel[0], "statusLabel")).getText().equals(" Sẵn sàng"),
                        "Completed read retained a loading label");
            } catch (Exception e) { throw new RuntimeException(e); }
        });

        Constructor<VehicleService.VehicleException> failure =
                VehicleService.VehicleException.class.getDeclaredConstructor(String.class, String.class, String.class);
        failure.setAccessible(true);
        var stale = failure.newInstance(VehicleService.STALE_DATA, null, "STALE_DATA");
        var active = failure.newInstance(VehicleService.ACTIVE_ASSIGNMENTS, null, "Xe có đơn ACTIVE");
        check(VehiclePanel.taskErrorMessage(stale, false).contains("Làm mới"),
                "STALE_DATA has no reload guidance");
        check(VehiclePanel.taskErrorMessage(active, false).contains("ACTIVE"),
                "Business error hidden");
        check(VehiclePanel.taskErrorMessage(new SQLException("SECRET"), false).contains("thử")
                && !VehiclePanel.taskErrorMessage(new SQLException("SECRET"), false).contains("SECRET"),
                "Raw SQL error exposed");
        check(VehiclePanel.taskErrorMessage(new SQLException("SECRET"), true).contains("Đã lưu")
                && VehiclePanel.taskErrorMessage(new SQLException("SECRET"), true).contains("không thực hiện lại"),
                "Committed refresh error indistinguishable from write failure");

        ShipperPanel[] shippers = new ShipperPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                shippers[0] = new ShipperPanel(new ShipperService(), new VehicleService(), session);
                Method show = ShipperPanel.class.getDeclaredMethod("showShippers", List.class);
                show.setAccessible(true);
                show.invoke(shippers[0], List.of(
                        new Shipper(1, "A", "0901234567", null, ShipperWorkStatus.ACTIVE, 5, null, 0),
                        new Shipper(2, "Z", "0901234568", null, ShipperWorkStatus.ACTIVE, 5, 2, 0)));
                JTable table = (JTable) field(shippers[0], "table");
                table.getRowSorter().setSortKeys(List.of(new RowSorter.SortKey(1, SortOrder.DESCENDING)));
                table.setRowSelectionInterval(0, 0);
                check(((JButton) field(shippers[0], "assignVehicleButton")).isEnabled(),
                        "Assign/change button disabled for selected shipper");
                check(((JButton) field(shippers[0], "unassignVehicleButton")).isEnabled(),
                        "Unassign button disabled for shipper with vehicle");
                table.setRowSelectionInterval(1, 1);
                check(!((JButton) field(shippers[0], "unassignVehicleButton")).isEnabled(),
                        "Unassign enabled for shipper without vehicle");
                check(table.getValueAt(0, 8).equals("XE2"), "Sorted shipper/vehicle display");
                panel[0].removeNotify();
            } catch (Exception e) { throw new RuntimeException(e); }
        });
        AdminSession expired = session();
        VehiclePanel[] closingPanel = new VehiclePanel[1];
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicBoolean lateCallback = new AtomicBoolean();
        SwingUtilities.invokeAndWait(() -> {
            try {
                closingPanel[0] = new VehiclePanel(new VehicleService(), expired);
                Field firstLoad = VehiclePanel.class.getDeclaredField("firstLoadStarted");
                firstLoad.setAccessible(true);
                firstLoad.set(closingPanel[0], true);
                closingPanel[0].addNotify();
                Class<?> supplier = Class.forName("com.courier.ui.VehiclePanel$CheckedSupplier");
                Object task = Proxy.newProxyInstance(supplier.getClassLoader(), new Class<?>[]{supplier},
                        (proxy, method, values) -> {
                            started.countDown();
                            if (!release.await(5, TimeUnit.SECONDS)) throw new AssertionError("Worker blocked");
                            return sample;
                        });
                Method run = VehiclePanel.class.getDeclaredMethod("runTask", String.class, supplier,
                        Consumer.class, boolean.class);
                run.setAccessible(true);
                run.invoke(closingPanel[0], "Loading", task,
                        (Consumer<Object>) rows -> lateCallback.set(true), false);
            } catch (Exception e) { throw new RuntimeException(e); }
        });
        check(started.await(5, TimeUnit.SECONDS), "Late task did not start");
        Method invalidate = AdminSession.class.getDeclaredMethod("invalidate");
        invalidate.setAccessible(true);
        invalidate.invoke(expired);
        release.countDown();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        AtomicBoolean stillBusy = new AtomicBoolean(true);
        do {
            SwingUtilities.invokeAndWait(() -> {
                try { stillBusy.set((boolean) field(closingPanel[0], "busy")); }
                catch (Exception e) { throw new RuntimeException(e); }
            });
            if (stillBusy.get()) Thread.sleep(20);
        } while (stillBusy.get() && System.nanoTime() < deadline);
        check(!stillBusy.get() && !lateCallback.get(), "Late result updated invalid panel");
        SwingUtilities.invokeAndWait(() -> closingPanel[0].removeNotify());
        System.out.println("C05 Panel offline PASS: " + checks + " checks; no SQL Server or native GUI.");
    }
}
