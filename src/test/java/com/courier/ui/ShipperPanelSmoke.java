package com.courier.ui;

import com.courier.model.Shipper;
import com.courier.model.ShipperActiveShipment;
import com.courier.model.enums.ShipperWorkStatus;
import com.courier.model.enums.ShipmentStatus;
import com.courier.service.AdminSession;
import com.courier.service.ShipperService;
import java.lang.reflect.*;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.*;

/** Headless UI checks; no native GUI or real database writes. */
public final class ShipperPanelSmoke {
    private static int checks;
    private static void check(boolean okay, String message) {
        if (!okay) throw new AssertionError(message);
        checks++;
    }
    private static Object field(Object object, String name) throws Exception {
        Field f = object.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(object);
    }
    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        for (String operation : List.of("create", "update", "setWorkStatus")) {
            String error = ShipperPanel.taskErrorMessage(new SQLException("SECRET"), true);
            check(error.contains("Đã lưu") && error.contains("Làm mới")
                    && error.contains("không thực hiện lại"), operation + ": committed refresh message");
        }
        check(!ShipperPanel.taskErrorMessage(new SQLException("SECRET"), false).contains("Đã lưu"),
                "Write failure falsely reports committed");
        check(!ShipperPanel.taskErrorMessage(new SQLException("SECRET"), false).contains("SECRET"),
                "Raw SQL error exposed");
        var row = new ShipperActiveShipment(9, 20, "VD20", "Người Nhận", "Hà Nội",
                new BigDecimal("2.50"), ShipmentStatus.GIAO_THAT_BAI, 3,
                LocalDateTime.of(2026,11,15,10,0));
        var model = ShipperPanel.activeShipmentsModel(List.of(row));
        check(model.getRowCount() == 1 && model.getValueAt(0,0).equals("VD20"), "Dialog ID/code");
        check(model.getValueAt(0,1).equals("Người Nhận") && model.getValueAt(0,5).equals("XE3"),
                "Dialog Unicode/vehicle");
        for (int column = 0; column < model.getColumnCount(); column++)
            check(!model.isCellEditable(0,column), "Dialog editable");
        check(ShipperPanel.activeShipmentsModel(List.of()).getRowCount() == 0, "Empty list");
        var secondRow = new ShipperActiveShipment(10, 21, "VD21", "Người Nhận Hai", "Huế",
                new BigDecimal("1.00"), ShipmentStatus.DA_PHAN_CONG, 3, row.assignedAt());
        check(ShipperPanel.activeShipmentsModel(List.of(row, secondRow)).getRowCount() == 2,
                "E06: dialog did not show both active shipments");

        Constructor<AdminSession> ctor = AdminSession.class.getDeclaredConstructor(int.class, String.class);
        ctor.setAccessible(true);
        AdminSession session = ctor.newInstance(1, "test");
        // E01: execute the real SwingWorker success callback and update a displayable lightweight panel.
        ShipperPanel[] successPanel = new ShipperPanel[1];
        CountDownLatch refreshed = new CountDownLatch(1);
        AtomicBoolean successOnEdt = new AtomicBoolean();
        AtomicBoolean successIoOnEdt = new AtomicBoolean(true);
        SwingUtilities.invokeAndWait(() -> {
            try {
                successPanel[0] = new ShipperPanel(new ShipperService(), session);
                Field firstLoad = ShipperPanel.class.getDeclaredField("firstLoadStarted");
                firstLoad.setAccessible(true);
                firstLoad.set(successPanel[0], true); // Prevent unrelated automatic database access.
                successPanel[0].addNotify();
                Class<?> supplier = Class.forName("com.courier.ui.ShipperPanel$CheckedSupplier");
                Object task = Proxy.newProxyInstance(supplier.getClassLoader(), new Class<?>[]{supplier},
                        (proxy, method, values) -> {
                            successIoOnEdt.set(SwingUtilities.isEventDispatchThread());
                            return List.of(new Shipper(8,"Saved Shipper","0901234567",null,
                                    ShipperWorkStatus.ACTIVE,5,null,0));
                        });
                Method run = ShipperPanel.class.getDeclaredMethod("runTask", String.class, supplier,
                        java.util.function.Consumer.class, boolean.class);
                Method show = ShipperPanel.class.getDeclaredMethod("showShippers", List.class);
                run.setAccessible(true);
                show.setAccessible(true);
                run.invoke(successPanel[0], "E01 refresh", task,
                        (java.util.function.Consumer<Object>) value -> {
                            try {
                                successOnEdt.set(SwingUtilities.isEventDispatchThread());
                                show.invoke(successPanel[0], value);
                            } catch (Exception e) {throw new RuntimeException(e);}
                            finally {refreshed.countDown();}
                        }, true);
            } catch (Exception e) {throw new RuntimeException(e);}
        });
        check(refreshed.await(5, TimeUnit.SECONDS), "E01: refresh callback missing");
        SwingUtilities.invokeAndWait(() -> {
            try {
                JTable table = (JTable) field(successPanel[0], "table");
                check(table.getRowCount() == 1 && table.getValueAt(0,0).equals("SP8")
                        && table.getValueAt(0,1).equals("Saved Shipper"), "E01: JTable not refreshed");
                check(successOnEdt.get() && !successIoOnEdt.get(), "E01: wrong Swing thread");
            } catch (Exception e) {throw new RuntimeException(e);}
            finally {successPanel[0].removeNotify();}
        });
        ShipperPanel[] panel = new ShipperPanel[1];
        AtomicBoolean callback = new AtomicBoolean();
        AtomicBoolean edtIo = new AtomicBoolean(true);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> {
            try {
                panel[0] = new ShipperPanel(new ShipperService(), session);
                JButton button = (JButton) field(panel[0], "activeShipmentsButton");
                check(!button.isEnabled(), "No selection should disable ACTIVE command");
                Method show = ShipperPanel.class.getDeclaredMethod("showShippers", List.class);
                show.setAccessible(true);
                show.invoke(panel[0], List.of(
                        new Shipper(1,"A","0901234567",null,ShipperWorkStatus.ACTIVE,5,null,0),
                        new Shipper(2,"Z","0901234568",null,ShipperWorkStatus.ACTIVE,5,null,0)));
                JTable table = (JTable) field(panel[0], "table");
                table.getRowSorter().setSortKeys(List.of(new RowSorter.SortKey(1, SortOrder.DESCENDING)));
                table.setRowSelectionInterval(0,0);
                Method selected = ShipperPanel.class.getDeclaredMethod("selectedShipper");
                selected.setAccessible(true);
                check(((Shipper) selected.invoke(panel[0])).getId() == 2, "ACTIVE command wrong sorted ID");
                check(button.isEnabled(), "Selection did not enable ACTIVE command");
                Class<?> supplier = Class.forName("com.courier.ui.ShipperPanel$CheckedSupplier");
                Object task = Proxy.newProxyInstance(supplier.getClassLoader(), new Class<?>[]{supplier},
                        (proxy, method, values) -> {
                            edtIo.set(SwingUtilities.isEventDispatchThread());
                            started.countDown();
                            if (!release.await(5, TimeUnit.SECONDS)) throw new AssertionError("Task blocked");
                            throw new SQLException("Late failure after logout");
                        });
                Method run = ShipperPanel.class.getDeclaredMethod("runTask", String.class, supplier,
                        java.util.function.Consumer.class, boolean.class);
                run.setAccessible(true);
                run.invoke(panel[0], "Test loading", task,
                        (java.util.function.Consumer<Object>) value -> callback.set(true), false);
                check(!button.isEnabled(), "Busy did not disable ACTIVE command");
            } catch (Exception e) {throw new RuntimeException(e);}
        });
        check(started.await(5, TimeUnit.SECONDS), "Worker not started");
        check(!edtIo.get(), "Service task executed on EDT");
        Method invalidate = AdminSession.class.getDeclaredMethod("invalidate");
        invalidate.setAccessible(true);
        invalidate.invoke(session);
        release.countDown();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        AtomicBoolean busy = new AtomicBoolean(true);
        do {
            SwingUtilities.invokeAndWait(() -> {
                try {busy.set((boolean) field(panel[0], "busy"));}
                catch (Exception e) {throw new RuntimeException(e);}
            });
            if (busy.get()) Thread.sleep(20);
        } while (busy.get() && System.nanoTime() < deadline);
        check(!busy.get() && !callback.get(), "Late worker updated terminated panel");
        System.out.println("C04 Panel smoke PASS: " + checks + " checks; headless only, no database.");
    }
}
