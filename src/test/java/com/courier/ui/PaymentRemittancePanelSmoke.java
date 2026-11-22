package com.courier.ui;

import com.courier.model.enums.PaymentMethodCode;
import com.courier.service.AdminSession;
import com.courier.service.PaymentService;
import com.courier.service.PaymentService.PendingRemittanceRow;
import com.courier.service.PaymentService.RemittanceItem;
import java.awt.HeadlessException;
import java.awt.Container;
import java.awt.Rectangle;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;

/** Headless P03 tab checks; no JDBC or payment writes. */
public final class PaymentRemittancePanelSmoke {
    private static int checks;
    private PaymentRemittancePanelSmoke() { }

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        Constructor<AdminSession> constructor = AdminSession.class.getDeclaredConstructor(int.class, String.class);
        constructor.setAccessible(true);
        AdminSession session = constructor.newInstance(1, "offline-admin");
        List<PendingRemittanceRow> rows = List.of(
                row(2, 1, "Shipper A", "18000"), row(1, 1, "Shipper A", "12000"),
                row(3, 2, "Shipper B", "9000"));
        AtomicInteger loads = new AtomicInteger();
        AtomicInteger reconciles = new AtomicInteger();
        PaymentPanel[] panel = new PaymentPanel[1];
        onEdt(() -> {
            panel[0] = new PaymentPanel(new PaymentService(), session,
                    List::of, List::of,
                    () -> { loads.incrementAndGet(); return rows; },
                    items -> { reconciles.incrementAndGet(); return PaymentService.RemittanceOutcome.APPLIED; });
            panel[0].addNotify();
            check(loads.get() == 0, "P03 is lazy before selecting tab");
            ((JTabbedPane) field(panel[0], "tabs")).setSelectedIndex(2);
        });
        awaitIdle(panel[0]);
        onEdt(() -> {
            panel[0].setSize(850, 620); // approximate content area within MainFrame 1100x700
            layoutTree(panel[0]);
            JButton confirm = button(panel[0], "remittanceConfirm");
            Rectangle bounds = SwingUtilities.convertRectangle(confirm.getParent(), confirm.getBounds(), panel[0]);
            check(bounds.width > 0 && bounds.x >= 0 && bounds.x + bounds.width <= panel[0].getWidth()
                    && bounds.y >= 0 && bounds.y + bounds.height <= panel[0].getHeight(),
                    "P03 confirm button fits default MainFrame content area");
            JTable table = (JTable) field(panel[0], "remittanceTable");
            DefaultTableModel model = (DefaultTableModel) field(panel[0], "remittanceModel");
            check(loads.get() == 1 && table.getRowCount() == 2, "first P03 load filters by shipper");
            table.getRowSorter().toggleSortOrder(1);
            int modelIndex = table.convertRowIndexToModel(0);
            model.setValueAt(true, modelIndex, 0);
            check(button(panel[0], "remittanceConfirm").isEnabled(), "sorted selected row enables confirmation");
            check(((JLabel) field(panel[0], "remittanceTotal")).getText().contains("1 đơn"),
                    "read-only preview count follows checkbox");
            expectConfirmation(panel[0]);
            ((JTabbedPane) field(panel[0], "tabs")).setSelectedIndex(0);
            ((JTabbedPane) field(panel[0], "tabs")).setSelectedIndex(2);
            check(loads.get() == 1, "tab switch does not duplicate first load");
            markUnknown(panel[0]);
            check(!button(panel[0], "remittanceConfirm").isEnabled(), "unknown outcome blocks P03 write");
            button(panel[0], "refreshButton").doClick();
        });
        awaitIdle(panel[0]);
        onEdt(() -> {
            check((boolean) field(panel[0], "remittanceOutcomeUnknown"),
                    "fee refresh does not clear P03 unknown outcome");
            button(panel[0], "codRefreshButton").doClick();
        });
        awaitIdle(panel[0]);
        onEdt(() -> {
            check((boolean) field(panel[0], "remittanceOutcomeUnknown"),
                    "COD refresh does not clear P03 unknown outcome");
            button(panel[0], "remittanceRefresh").doClick();
        });
        awaitIdle(panel[0]);
        onEdt(() -> {
            check(reconciles.get() == 1 && !(boolean) field(panel[0], "remittanceOutcomeUnknown"),
                    "successful P03 refresh reconciles selected shipment and unlocks");
            ((JTable) field(panel[0], "remittanceTable")).getRowSorter().toggleSortOrder(1);
            panel[0].removeNotify();
        });

        PaymentPanel[] failed = new PaymentPanel[1];
        onEdt(() -> {
            failed[0] = new PaymentPanel(new PaymentService(), session, List::of, List::of,
                    () -> rows, items -> { throw new SQLException("offline reconciliation failure", "08S01"); });
            failed[0].addNotify();
            ((JTabbedPane) field(failed[0], "tabs")).setSelectedIndex(2);
        });
        awaitIdle(failed[0]);
        onEdt(() -> {
            markUnknown(failed[0]);
            showRemittanceErrorWithoutDialog(failed[0], new SQLException("offline reconciliation failure", "08S01"));
            check((boolean) field(failed[0], "remittanceOutcomeUnknown"),
                    "failed P03 refresh retains write lock");
            failed[0].removeNotify();
        });
        System.out.println("P03/P04 PaymentRemittancePanelSmoke PASS: " + checks
                + " checks; no JDBC or payment writes.");
    }

    private static PendingRemittanceRow row(int id, int shipper, String name, String amount) {
        return new PendingRemittanceRow(id, "VD" + id, id + 10, id + 100,
                shipper, name, new BigDecimal(amount), LocalDateTime.of(2026, 11, 22, 12, 0));
    }
    private static void markUnknown(PaymentPanel panel) {
        set(panel, "remittanceOutcomeUnknown", true);
        set(panel, "uncertainRemittanceItems", List.of(new RemittanceItem(1, 11)));
        try {
            Method update = PaymentPanel.class.getDeclaredMethod("updateButtons");
            update.setAccessible(true);
            update.invoke(panel);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    private static void expectConfirmation(PaymentPanel panel) {
        try {
            Method confirm = PaymentPanel.class.getDeclaredMethod("confirmRemittance");
            confirm.setAccessible(true);
            confirm.invoke(panel);
            throw new AssertionError("confirmation dialog was not opened");
        } catch (InvocationTargetException e) {
            if (!(e.getCause() instanceof HeadlessException)) throw new AssertionError(e.getCause());
            check(!(boolean) field(panel, "busy"), "confirmation opens before any write worker");
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    private static void showRemittanceErrorWithoutDialog(PaymentPanel panel, Throwable error) {
        try {
            Method show = PaymentPanel.class.getDeclaredMethod("showRemittanceError", Throwable.class, boolean.class);
            show.setAccessible(true);
            show.invoke(panel, error, false);
            throw new AssertionError("headless warning dialog was expected");
        } catch (InvocationTargetException e) {
            if (!(e.getCause() instanceof HeadlessException)) throw new AssertionError(e.getCause());
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    private static JButton button(Object object, String name) { return (JButton) field(object, name); }
    private static Object field(Object object, String name) {
        try {
            Field field = object.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(object);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    private static void set(Object object, String name, Object value) {
        try {
            Field field = object.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.set(object, value);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    private static void awaitIdle(PaymentPanel panel) throws Exception {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(6);
        while (System.nanoTime() < deadline) {
            final boolean[] busy = new boolean[1];
            onEdt(() -> busy[0] = (boolean) field(panel, "busy"));
            if (!busy[0]) return;
            Thread.sleep(10);
        }
        throw new AssertionError("P03 panel worker did not finish");
    }
    private static void layoutTree(Container container) {
        container.doLayout();
        for (java.awt.Component child : container.getComponents()) {
            if (child instanceof Container nested) layoutTree(nested);
        }
    }
    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }
    private static void onEdt(Runnable action) throws Exception { SwingUtilities.invokeAndWait(action); }
}
