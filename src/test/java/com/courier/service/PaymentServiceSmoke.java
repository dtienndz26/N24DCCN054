package com.courier.service;

import com.courier.model.enums.PaymentMethodCode;
import com.courier.model.enums.ShipmentStatus;
import com.courier.service.PaymentService.ShippingFeeRow;
import java.math.BigDecimal;
import java.util.List;

/** Offline P01 checks; does not connect to or modify SQL Server. */
public final class PaymentServiceSmoke {
    private static int checks;

    private PaymentServiceSmoke() { }

    public static void main(String[] args) {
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

        System.out.println("P01 PaymentServiceSmoke PASS: " + checks + " checks; no database writes.");
    }

    private static ShippingFeeRow row(ShipmentStatus status, BigDecimal amount, Integer paymentId) {
        return new ShippingFeeRow(1, "VD1", "Nguyen Van A", status, amount, paymentId,
                paymentId == null ? null : PaymentMethodCode.CASH, null, null);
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
}
