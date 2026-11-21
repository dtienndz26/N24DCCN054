package com.courier.service;

import com.courier.model.Shipment;
import com.courier.model.enums.ShipmentStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Validation checks that must fail before opening JDBC. */
public final class ShipmentEditCancelOfflineSmoke {
    private static int checks;
    private ShipmentEditCancelOfflineSmoke() { }

    public static void main(String[] args) throws Exception {
        ShipmentService service = new ShipmentService(() -> { throw new AssertionError("Unexpected JDBC"); });
        AdminSession session = new AdminSession(1, "offline");
        Shipment original = new Shipment(1, "VD1", 1, "Người nhận", "0901234567",
                "Địa chỉ lấy", "Địa chỉ giao", "Kiện hàng", new BigDecimal("2.00"),
                1, new BigDecimal("45000"), BigDecimal.ZERO,
                ShipmentStatus.CHO_PHAN_CONG, null, LocalDateTime.now());
        ShipmentUpdateCommand valid = new ShipmentUpdateCommand(original.recipientName(),
                original.recipientPhone(), original.pickupAddress(), original.deliveryAddress(),
                original.goodsDescription(), original.weightKg(), 1, BigDecimal.ZERO, null);
        expect(ShipmentService.VALIDATION_ERROR,
                () -> service.update(2, valid, original, null, session));
        expect(ShipmentService.VALIDATION_ERROR,
                () -> service.update(1, new ShipmentUpdateCommand("", valid.recipientPhone(),
                        valid.pickupAddress(), valid.deliveryAddress(), valid.goodsDescription(),
                        valid.weightKg(), 1, BigDecimal.ZERO, null), original, null, session));
        expect(ShipmentService.VALIDATION_ERROR,
                () -> service.update(1, new ShipmentUpdateCommand(valid.recipientName(), valid.recipientPhone(),
                        valid.pickupAddress(), valid.deliveryAddress(), valid.goodsDescription(),
                        BigDecimal.ZERO, 1, BigDecimal.ZERO, null), original, null, session));
        expect(ShipmentService.VALIDATION_ERROR,
                () -> service.update(1, new ShipmentUpdateCommand(valid.recipientName(), valid.recipientPhone(),
                        valid.pickupAddress(), valid.deliveryAddress(), valid.goodsDescription(),
                        valid.weightKg(), 1, new BigDecimal("-1"), null), original, null, session));
        expect(ShipmentService.VALIDATION_ERROR,
                () -> service.cancel(new CancelCommand(1, ShipmentStatus.CHO_PHAN_CONG, 1, null, " "), session));
        expect(ShipmentService.INVALID_TRANSITION,
                () -> service.cancel(new CancelCommand(1, ShipmentStatus.DA_GIAO, 1, null, "Lý do"), session));
        System.out.println("S03R offline PASS: " + checks + " checks");
    }

    private static void expect(String code, Checked action) throws Exception {
        try { action.run(); throw new AssertionError("Expected " + code); }
        catch (ShipmentService.ShipmentException e) {
            if (!code.equals(e.getCode())) throw new AssertionError("Wrong code: " + e.getCode());
            checks++;
        }
    }

    @FunctionalInterface private interface Checked { void run() throws Exception; }
}
