package com.courier.ui;

import com.courier.dao.PaymentDAO;
import com.courier.service.AdminSession;
import com.courier.service.PaymentService;
import com.courier.service.PaymentService.CodReconciliationFilter;
import com.courier.service.PaymentService.CodReconciliationRow;
import com.courier.service.PaymentService.CodReconciliationView;
import com.courier.service.PaymentService.MissingCodRow;
import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

/** Headless P05 tab checks; the injected loader never opens JDBC. */
public final class PaymentReconciliationPanelSmoke {
    private static int checks;
    private PaymentReconciliationPanelSmoke() { }

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        Constructor<AdminSession> constructor = AdminSession.class.getDeclaredConstructor(int.class, String.class);
        constructor.setAccessible(true);
        AdminSession session = constructor.newInstance(1, "offline-admin");
        AtomicInteger loads = new AtomicInteger();
        AtomicReference<CodReconciliationFilter> lastFilter = new AtomicReference<>();
        AtomicBoolean fail = new AtomicBoolean();
        PaymentPanel[] panel = new PaymentPanel[1];
        onEdt(() -> {
            panel[0] = new PaymentPanel(new PaymentService(), session, List::of, List::of,
                    List::of, items -> PaymentService.RemittanceOutcome.NOT_APPLIED,
                    filter -> {
                        loads.incrementAndGet();
                        lastFilter.set(filter);
                        if (fail.get()) throw new SQLException("offline read failed", "08S01");
                        return view(filter);
                    });
            panel[0].addNotify();
            check(loads.get() == 0, "P05 does not load before tab selection");
            tabs(panel[0]).setSelectedIndex(3);
        });
        awaitIdle(panel[0]);
        onEdt(() -> {
            check(loads.get() == 1 && table(panel[0], "reconciliationTable").getRowCount() == 3,
                    "P05 first tab selection loads once off EDT");
            panel[0].setSize(850, 620);
            layoutTree(panel[0]);
            for (String name : List.of("reconciliationQuery", "reconciliationRefresh")) {
                JButton button = (JButton) field(panel[0], name);
                Rectangle bounds = SwingUtilities.convertRectangle(button.getParent(), button.getBounds(), panel[0]);
                check(bounds.width > 0 && bounds.x >= 0 && bounds.x + bounds.width <= panel[0].getWidth()
                        && bounds.y >= 0 && bounds.y + bounds.height <= panel[0].getHeight(),
                        name + " fits MainFrame content area");
            }
            check(table(panel[0], "missingCodTable").getHeight() > 0,
                    "separate missing-COD table has visible height");
            table(panel[0], "reconciliationTable").getRowSorter().toggleSortOrder(0);
            check(label(panel[0], "reconciliationTotals").getText().contains("200.000"),
                    "sorting does not change service totals");
            table(panel[0], "reconciliationTable").getRowSorter().toggleSortOrder(3);
            check(table(panel[0], "reconciliationTable").getValueAt(0, 3)
                            .equals(new BigDecimal("30000")),
                    "amount column sorts numerically, not by formatted text");
            tabs(panel[0]).setSelectedIndex(0);
            tabs(panel[0]).setSelectedIndex(3);
            check(loads.get() == 1, "tab switch does not duplicate first load");
            @SuppressWarnings("unchecked") JComboBox<Object> shippers =
                    (JComboBox<Object>) field(panel[0], "reconciliationShipper");
            shippers.setSelectedIndex(1);
            ((JTextField) field(panel[0], "reconciliationFrom")).setText("17/11/2026");
            ((JTextField) field(panel[0], "reconciliationTo")).setText("17/11/2026");
            ((JButton) field(panel[0], "reconciliationQuery")).doClick();
        });
        awaitIdle(panel[0]);
        onEdt(() -> {
            check(lastFilter.get().shipperId() == 1
                            && lastFilter.get().fromRecordedDate().equals(LocalDate.of(2026, 11, 17)),
                    "UI sends historical shipper and typed collection period");
            check(table(panel[0], "reconciliationTable").getRowCount() == 2
                            && table(panel[0], "missingCodTable").getRowCount() == 1,
                    "filtered detail and separate missing-COD rows");
            check(label(panel[0], "reconciliationTotals").getText().contains("170.000")
                            && label(panel[0], "reconciliationTotals").getText().contains("70.000"),
                    "filtered collected and pending totals shown");
            ((JTextField) field(panel[0], "reconciliationFrom")).setText("18/11/2026");
            ((JTextField) field(panel[0], "reconciliationTo")).setText("18/11/2026");
            ((JButton) field(panel[0], "reconciliationQuery")).doClick();
        });
        awaitIdle(panel[0]);
        onEdt(() -> {
            check(table(panel[0], "reconciliationTable").getRowCount() == 0
                            && label(panel[0], "reconciliationTotals").getText().contains("0 đ"),
                    "empty period replaces old detail and totals");
            check(table(panel[0], "missingCodTable").getRowCount() == 1,
                    "missing-COD list does not use collection date");
            int before = loads.get();
            ((JTextField) field(panel[0], "reconciliationFrom")).setText("31/02/2026");
            ((JButton) field(panel[0], "reconciliationQuery")).doClick();
            check(loads.get() == before && label(panel[0], "reconciliationStatus").getText().contains("không hợp lệ"),
                    "invalid date rejected before worker");
            ((JTextField) field(panel[0], "reconciliationFrom")).setText("17/11/2026");
            ((JTextField) field(panel[0], "reconciliationTo")).setText("17/11/2026");
            set(panel[0], "codOutcomeUnknown", true);
            set(panel[0], "remittanceOutcomeUnknown", true);
            fail.set(true);
            ((JButton) field(panel[0], "reconciliationRefresh")).doClick();
        });
        awaitIdle(panel[0]);
        onEdt(() -> {
            check(label(panel[0], "reconciliationStatus").getText().contains("dữ liệu cũ"),
                    "failed P05 load labels retained data as stale");
            check((boolean) field(panel[0], "codOutcomeUnknown")
                            && (boolean) field(panel[0], "remittanceOutcomeUnknown"),
                    "P05 refresh cannot unlock P02 or P03 uncertain writes");
            check(!((JButton) field(panel[0], "codConfirmButton")).isEnabled()
                            && !((JButton) field(panel[0], "remittanceConfirm")).isEnabled(),
                    "write buttons remain disabled");
            panel[0].removeNotify();
        });
        System.out.println("P05 PaymentReconciliationPanelSmoke PASS: " + checks
                + " checks; no JDBC or payment writes.");
    }

    private static CodReconciliationView view(CodReconciliationFilter filter) {
        List<CodReconciliationRow> all = List.of(
                cod(1, 1, "100000", "100000", 17),
                cod(2, 1, "70000", "0", 17),
                cod(3, 1, "30000", "30000", 22));
        List<CodReconciliationRow> rows = all.stream().filter(r ->
                (filter.shipperId() == null || filter.shipperId() == r.shipperId())
                        && !r.collectionRecordedAt().toLocalDate().isBefore(filter.fromRecordedDate())
                        && !r.collectionRecordedAt().toLocalDate().isAfter(filter.toRecordedDate())).toList();
        BigDecimal collected = rows.stream().map(CodReconciliationRow::collectedAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal remitted = rows.stream().map(CodReconciliationRow::remittedAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        List<MissingCodRow> missing = filter.shipperId() == null || filter.shipperId() == 1
                ? List.of(new MissingCodRow(10, "VD10", 110, 1, "Shipper 1", null, new BigDecimal("7000")))
                : List.of();
        return new CodReconciliationView(filter, rows, missing,
                List.of(new PaymentDAO.ShipperOption(1, "Shipper 1"),
                        new PaymentDAO.ShipperOption(2, "Shipper 2")),
                collected, remitted, collected.subtract(remitted), LocalDateTime.of(2026, 11, 23, 9, 0));
    }
    private static CodReconciliationRow cod(int shipment, int shipper, String collected, String remitted, int day) {
        BigDecimal c = new BigDecimal(collected);
        BigDecimal r = new BigDecimal(remitted);
        return new CodReconciliationRow(shipment, "VD" + shipment, shipment, shipment + 100,
                shipper, "Shipper " + shipper, LocalDateTime.of(2026, 11, day, 12, 0), c,
                r.signum() == 0 ? null : shipment + 200,
                r.signum() == 0 ? null : LocalDateTime.of(2026, 11, 23, 9, 0), r, c.subtract(r));
    }
    private static JTabbedPane tabs(PaymentPanel panel) { return (JTabbedPane) field(panel, "tabs"); }
    private static JTable table(PaymentPanel panel, String name) { return (JTable) field(panel, name); }
    private static JLabel label(PaymentPanel panel, String name) { return (JLabel) field(panel, name); }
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
    private static void onEdt(Runnable action) throws Exception {
        SwingUtilities.invokeAndWait(action);
    }
    private static void awaitIdle(PaymentPanel panel) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
        while (System.nanoTime() < deadline) {
            boolean[] busy = new boolean[1];
            onEdt(() -> busy[0] = (boolean) field(panel, "busy"));
            if (!busy[0]) { onEdt(() -> { }); return; }
            Thread.sleep(20);
        }
        throw new AssertionError("SwingWorker did not finish");
    }
    private static void layoutTree(Component component) {
        if (component instanceof Container container) {
            container.doLayout();
            for (Component child : container.getComponents()) layoutTree(child);
        }
    }
    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }
}
