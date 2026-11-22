package com.courier.service;

import com.courier.model.enums.PaymentMethodCode;
import com.courier.model.enums.ShipmentStatus;
import com.courier.dao.AssignmentDAO;
import com.courier.service.PaymentService.ShippingFeeRow;
import com.courier.service.PaymentService.CodRow;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Offline P01/P02 checks; does not connect to or modify SQL Server. */
public final class PaymentServiceSmoke {
    private static int checks;

    private PaymentServiceSmoke() { }

    public static void main(String[] args) throws Exception {
        List<ShipmentStatus> eligible = List.of(ShipmentStatus.DA_LAY_HANG, ShipmentStatus.DANG_GIAO,
                ShipmentStatus.GIAO_THAT_BAI, ShipmentStatus.CHO_HOAN_HANG,
                ShipmentStatus.DA_GIAO, ShipmentStatus.DA_HOAN_HANG);
        for (ShipmentStatus status : eligible) {
            check(PaymentService.canRecordShippingFee(row(status, new BigDecimal("25000"), null)),
                    "Eligible status " + status);
        }
        for (ShipmentStatus status : List.of(ShipmentStatus.CHO_PHAN_CONG,
                ShipmentStatus.DA_PHAN_CONG, ShipmentStatus.DA_HUY)) {
            check(!PaymentService.canRecordShippingFee(row(status, new BigDecimal("25000"), null)),
                    "Rejected status " + status);
        }
        check(!PaymentService.canRecordShippingFee(row(ShipmentStatus.DA_GIAO, BigDecimal.ZERO, null)),
                "Zero fee rejected");
        check(!PaymentService.canRecordShippingFee(row(ShipmentStatus.DA_GIAO,
                new BigDecimal("25000"), 17)), "Duplicate payment rejected");

        check(PaymentService.canRecordCod(codRow(ShipmentStatus.DA_GIAO,
                new BigDecimal("12000"), 1, 51, null)), "Delivered shipment with one delivered assignment is eligible");
        check(!PaymentService.canRecordCod(codRow(ShipmentStatus.DANG_GIAO,
                new BigDecimal("12000"), 1, 51, null)), "In-progress shipment is rejected");
        check(!PaymentService.canRecordCod(codRow(ShipmentStatus.DA_HOAN_HANG,
                new BigDecimal("12000"), 1, 51, null)), "Returned shipment is rejected");
        check(!PaymentService.canRecordCod(codRow(ShipmentStatus.DA_GIAO,
                BigDecimal.ZERO, 1, 51, null)), "Zero COD is rejected");
        check(!PaymentService.canRecordCod(codRow(ShipmentStatus.DA_GIAO,
                new BigDecimal("12000"), 0, null, null)), "Missing delivered assignment is rejected");
        check(!PaymentService.canRecordCod(codRow(ShipmentStatus.DA_GIAO,
                new BigDecimal("12000"), 2, 51, null)), "Multiple delivered assignments are rejected");
        check(!PaymentService.canRecordCod(codRow(ShipmentStatus.DA_GIAO,
                new BigDecimal("12000"), 1, 51, 72)), "Already collected COD is rejected");
        AssignmentDAO.AssignmentHistoryRow oldUnassigned = assignment(40, "CLOSED", "UNASSIGNED");
        AssignmentDAO.AssignmentHistoryRow successfulDelivery = assignment(51, "COMPLETED", "DELIVERED");
        check(PaymentService.requireUniqueDeliveredAssignment(List.of(oldUnassigned, successfulDelivery))
                        .assignmentId() == 51,
                "COD selects the successful delivered assignment after an older unassigned history row");
        expectPaymentCode(() -> PaymentService.requireUniqueDeliveredAssignment(List.of(oldUnassigned)),
                PaymentService.CONFLICT, "No delivered assignment is rejected");
        expectPaymentCode(() -> PaymentService.requireUniqueDeliveredAssignment(List.of(
                        successfulDelivery, assignment(52, "COMPLETED", "DELIVERED"))),
                PaymentService.CONFLICT, "Multiple delivered assignments are rejected");

        PaymentMethod cash = new CashPayment();
        PaymentMethod bank = new BankTransferPayment();
        PaymentMethod wallet = new EWalletPayment();
        check(cash.code() == PaymentMethodCode.CASH && cash.validateReference("  ") == null,
                "Cash reference optional and blank becomes null");
        check("ABC-123".equals(bank.validateReference("  ABC-123  ")),
                "Bank reference is trimmed");
        check("WALLET-9".equals(wallet.validateReference(" WALLET-9 ")),
                "Wallet reference is trimmed");
        expectInvalid(() -> bank.validateReference("  "), "Bank reference required");
        expectInvalid(() -> wallet.validateReference(null), "Wallet reference required");
        check(cash.validateReference("x".repeat(100)).length() == 100, "100-character reference accepted");
        expectInvalid(() -> cash.validateReference("x".repeat(101)), "Reference over 100 rejected");

        System.out.println("P01/P02 PaymentServiceSmoke PASS: " + checks + " checks; no database writes.");
    }

    private static ShippingFeeRow row(ShipmentStatus status, BigDecimal amount, Integer paymentId) {
        return new ShippingFeeRow(1, "VD1", "Nguyen Van A", status, amount, paymentId,
                paymentId == null ? null : PaymentMethodCode.CASH, null, null);
    }

    private static CodRow codRow(ShipmentStatus status, BigDecimal amount, int deliveredCount,
                                 Integer assignmentId, Integer paymentId) {
        return new CodRow(1, "VD1", status, amount, deliveredCount, assignmentId,
                assignmentId == null ? null : "Shipper A", paymentId,
                paymentId == null ? null : PaymentMethodCode.CASH, null, null);
    }

    private static AssignmentDAO.AssignmentHistoryRow assignment(int id, String status, String endReason) {
        LocalDateTime now = LocalDateTime.of(2026, 11, 22, 12, 0);
        return new AssignmentDAO.AssignmentHistoryRow(id, id + 100, "Shipper " + id,
                id + 200, "TEST-" + id, now, "ACTIVE".equals(status) ? null : now, status, endReason);
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }

    private static void expectInvalid(Runnable action, String message) {
        checks++;
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError(message);
    }

    private static void expectPaymentCode(ThrowingPaymentAction action, String expectedCode, String message) {
        checks++;
        try {
            action.run();
        } catch (PaymentService.PaymentException expected) {
            if (expectedCode.equals(expected.getCode())) return;
            throw new AssertionError(message + ": got " + expected.getCode());
        }
        throw new AssertionError(message + ": expected " + expectedCode);
    }

    @FunctionalInterface private interface ThrowingPaymentAction {
        void run() throws PaymentService.PaymentException;
    }
}
