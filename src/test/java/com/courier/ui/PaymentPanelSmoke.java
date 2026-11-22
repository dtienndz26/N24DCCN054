package com.courier.ui;

import com.courier.model.enums.ShipmentStatus;
import com.courier.service.AdminSession;
import com.courier.service.PaymentService;
import com.courier.service.PaymentService.CodRow;
import com.courier.service.PaymentService.ShippingFeeRow;
import java.awt.HeadlessException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;

/** Offline Swing checks for P02 tab loading and uncertain payment outcomes. */
public final class PaymentPanelSmoke {
    private static int checks;

    private PaymentPanelSmoke() { }

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        Constructor<AdminSession> sessionConstructor = AdminSession.class
                .getDeclaredConstructor(int.class, String.class);
        sessionConstructor.setAccessible(true);
        AdminSession session = sessionConstructor.newInstance(1, "offline-payment-test");
        ShippingFeeRow fee = new ShippingFeeRow(1, "VD1", "Sender", ShipmentStatus.DA_GIAO,
                new BigDecimal("25000"), null, null, null, null);
        CodRow cod = new CodRow(1, "VD1", ShipmentStatus.DA_GIAO,
                new BigDecimal("12000"), 1, 9, "Shipper", null, null, null, null);
        AtomicInteger feeLoads = new AtomicInteger();
        AtomicInteger codLoads = new AtomicInteger();
        PaymentPanel[] panel = new PaymentPanel[1];
        onEdt(() -> {
            panel[0] = new PaymentPanel(new PaymentService(), session,
                    () -> { feeLoads.incrementAndGet(); return List.of(fee); },
                    () -> { codLoads.incrementAndGet(); return List.of(cod); });
            panel[0].addNotify();
            button(panel[0], "refreshButton").doClick();
        });
        awaitIdle(panel[0]);
        onEdt(() -> {
            ((JTable) field(panel[0], "table")).setRowSelectionInterval(0, 0);
            ((JTabbedPane) field(panel[0], "tabs")).setSelectedIndex(1);
        });
        awaitIdle(panel[0]);
        onEdt(() -> {
            ((JTable) field(panel[0], "codTable")).setRowSelectionInterval(0, 0);
            check(button(panel[0], "receiveButton").isEnabled()
                    && button(panel[0], "codConfirmButton").isEnabled(), "Initial payment buttons enabled");
            markUnknown(panel[0], "codStatusLabel");
            check(!button(panel[0], "codConfirmButton").isEnabled(), "COD unknown blocks write");
            button(panel[0], "refreshButton").doClick();
        });
        awaitIdle(panel[0]);
        onEdt(() -> {
            check((boolean) field(panel[0], "codOutcomeUnknown")
                    && !button(panel[0], "codConfirmButton").isEnabled(),
                    "Fee refresh cannot unlock unknown COD result");
            showErrorWithoutDialog(panel[0], "codStatusLabel", new SQLException("Offline read failure"), false);
            check((boolean) field(panel[0], "codOutcomeUnknown"),
                    "Failed COD refresh cannot unlock unknown COD result");
            button(panel[0], "codRefreshButton").doClick();
        });
        awaitIdle(panel[0]);
        onEdt(() -> {
            ((JTable) field(panel[0], "codTable")).setRowSelectionInterval(0, 0);
            check(!(boolean) field(panel[0], "codOutcomeUnknown")
                    && button(panel[0], "codConfirmButton").isEnabled(),
                    "Successful COD refresh unlocks COD after data reload");
            markUnknown(panel[0], "statusLabel");
            button(panel[0], "codRefreshButton").doClick();
        });
        awaitIdle(panel[0]);
        onEdt(() -> {
            check((boolean) field(panel[0], "feeOutcomeUnknown")
                    && !button(panel[0], "receiveButton").isEnabled(),
                    "COD refresh cannot unlock unknown fee result");
            button(panel[0], "refreshButton").doClick();
        });
        awaitIdle(panel[0]);
        onEdt(() -> {
            ((JTable) field(panel[0], "table")).setRowSelectionInterval(0, 0);
            ((JTable) field(panel[0], "codTable")).setRowSelectionInterval(0, 0);
            expectConfirmationBeforeWrite(panel[0], "confirmReceipt");
            expectConfirmationBeforeWrite(panel[0], "confirmCodCollection");
            panel[0].removeNotify();
        });

        CountDownLatch feeStarted = new CountDownLatch(1);
        CountDownLatch feeRelease = new CountDownLatch(1);
        CountDownLatch codStarted = new CountDownLatch(1);
        CountDownLatch codRelease = new CountDownLatch(1);
        AtomicInteger deferredCodLoads = new AtomicInteger();
        PaymentPanel[] deferred = new PaymentPanel[1];
        onEdt(() -> {
            deferred[0] = new PaymentPanel(new PaymentService(), session,
                    () -> {
                        feeStarted.countDown();
                        if (!feeRelease.await(5, TimeUnit.SECONDS)) throw new AssertionError("Fee load timed out");
                        return List.of(fee);
                    },
                    () -> {
                        deferredCodLoads.incrementAndGet();
                        codStarted.countDown();
                        if (!codRelease.await(5, TimeUnit.SECONDS)) throw new AssertionError("COD load timed out");
                        return List.of(cod);
                    });
            deferred[0].addNotify();
            button(deferred[0], "refreshButton").doClick();
        });
        check(feeStarted.await(5, TimeUnit.SECONDS), "Fee worker started");
        onEdt(() -> {
            JTabbedPane tabs = (JTabbedPane) field(deferred[0], "tabs");
            tabs.setSelectedIndex(1);
            tabs.setSelectedIndex(0);
            tabs.setSelectedIndex(1);
            check(!(boolean) field(deferred[0], "codFirstLoadStarted")
                    && deferredCodLoads.get() == 0, "Busy tab switches do not claim COD load started");
        });
        feeRelease.countDown();
        check(codStarted.await(5, TimeUnit.SECONDS), "COD load starts after fee worker finishes");
        onEdt(() -> {
            JTabbedPane tabs = (JTabbedPane) field(deferred[0], "tabs");
            tabs.setSelectedIndex(0);
            tabs.setSelectedIndex(1);
            check(deferredCodLoads.get() == 1, "Rapid tab switches do not start duplicate COD workers");
        });
        codRelease.countDown();
        awaitIdle(deferred[0]);
        onEdt(() -> {
            check(((JTable) field(deferred[0], "codTable")).getRowCount() == 1
                    && deferredCodLoads.get() == 1, "Deferred COD data reaches the table exactly once");
            deferred[0].removeNotify();
        });
        check(feeLoads.get() == 3 && codLoads.get() == 3, "Only requested successful reloads ran");
        System.out.println("P02 PaymentPanelSmoke PASS: " + checks + " checks; no JDBC or payment writes.");
    }

    private static void markUnknown(PaymentPanel panel, String statusField) {
        try {
            Constructor<PaymentService.PaymentException> constructor = PaymentService.PaymentException.class
                    .getDeclaredConstructor(String.class, String.class, Throwable.class);
            constructor.setAccessible(true);
            showErrorWithoutDialog(panel, statusField,
                    constructor.newInstance(PaymentService.OUTCOME_UNKNOWN, "Reload required", null), true);
            Method update = PaymentPanel.class.getDeclaredMethod("updateButtons");
            update.setAccessible(true);
            update.invoke(panel);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private static void showErrorWithoutDialog(PaymentPanel panel, String statusField,
                                                Throwable error, boolean afterWrite) {
        try {
            Method show = PaymentPanel.class.getDeclaredMethod("showError", JLabel.class,
                    Throwable.class, boolean.class);
            show.setAccessible(true);
            show.invoke(panel, field(panel, statusField), error, afterWrite);
            throw new AssertionError("Headless dialog was expected");
        } catch (InvocationTargetException e) {
            if (!(e.getCause() instanceof HeadlessException)) throw new AssertionError(e.getCause());
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private static void expectConfirmationBeforeWrite(PaymentPanel panel, String methodName) {
        try {
            Method confirm = PaymentPanel.class.getDeclaredMethod(methodName);
            confirm.setAccessible(true);
            confirm.invoke(panel);
            throw new AssertionError(methodName + " did not open a confirmation dialog");
        } catch (InvocationTargetException e) {
            if (!(e.getCause() instanceof HeadlessException)) throw new AssertionError(e.getCause());
            check(!(boolean) field(panel, "busy"), methodName + " started a write before confirmation");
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

    private static void awaitIdle(PaymentPanel panel) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
        while (System.nanoTime() < deadline) {
            final boolean[] busy = new boolean[1];
            onEdt(() -> busy[0] = (boolean) field(panel, "busy"));
            if (!busy[0]) return;
            Thread.sleep(10);
        }
        throw new AssertionError("PaymentPanel worker did not finish");
    }

    private static void onEdt(Runnable action) throws Exception { SwingUtilities.invokeAndWait(action); }

    private static void check(boolean okay, String message) {
        if (!okay) throw new AssertionError(message);
        checks++;
    }
}
