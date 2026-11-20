package com.courier.service;

import com.courier.model.Motorbike;
import com.courier.model.Shipper;
import com.courier.model.Truck;
import com.courier.model.Vehicle;
import com.courier.model.enums.ServiceCode;
import com.courier.model.enums.ShipmentStatus;
import com.courier.model.enums.ShipperWorkStatus;
import com.courier.model.enums.VehicleStatus;
import java.math.BigDecimal;
import java.sql.SQLException;

/** Offline checks for candidate policy and validation before any JDBC connection. */
public final class DispatchServiceSmoke {
    private static int checks;

    public static void main(String[] args) throws Exception {
        Shipper active = shipper(ShipperWorkStatus.ACTIVE, 1, 1, 3);
        Vehicle bike = new Motorbike(1, "TEST-BIKE", new BigDecimal("30"), VehicleStatus.ACTIVE);
        ok(DispatchService.candidateError(active, bike, new BigDecimal("5"),
                new BigDecimal("10"), ServiceCode.EXPRESS) == null, "eligible bike");
        ok(DispatchService.candidateError(shipper(ShipperWorkStatus.ON_LEAVE, 1, 0, 3), bike,
                BigDecimal.ZERO, BigDecimal.ONE, ServiceCode.STANDARD).contains("tạm nghỉ"), "leave");
        ok(DispatchService.candidateError(shipper(ShipperWorkStatus.ACTIVE, null, 0, 3), null,
                BigDecimal.ZERO, BigDecimal.ONE, ServiceCode.STANDARD).contains("chưa có xe"), "no vehicle");
        for (VehicleStatus status : new VehicleStatus[]{VehicleStatus.MAINTENANCE, VehicleStatus.INACTIVE}) {
            Vehicle stopped = new Motorbike(1, "TEST-BIKE", new BigDecimal("30"), status);
            ok(DispatchService.candidateError(active, stopped, BigDecimal.ZERO,
                    BigDecimal.ONE, ServiceCode.STANDARD).contains("không hoạt động"), status.name());
        }
        ok(DispatchService.candidateError(shipper(ShipperWorkStatus.ACTIVE, 1, 3, 3), bike,
                BigDecimal.ZERO, BigDecimal.ONE, ServiceCode.STANDARD).contains("giới hạn"), "slot limit");
        ok(DispatchService.candidateError(active, bike, new BigDecimal("25"),
                new BigDecimal("6"), ServiceCode.STANDARD).contains("tổng tải"), "aggregate weight");
        ok(DispatchService.candidateError(active, bike, BigDecimal.ZERO,
                new BigDecimal("21"), ServiceCode.STANDARD).contains("không phù hợp"), "motorbike 20 kg");
        Vehicle truck = new Truck(2, "TEST-TRUCK", new BigDecimal("100"), VehicleStatus.ACTIVE);
        ok(DispatchService.candidateError(active, truck, BigDecimal.ZERO,
                BigDecimal.ONE, ServiceCode.SAME_DAY).contains("không phù hợp"), "truck same day");

        DispatchService service = new DispatchService();
        AdminSession session = new AdminSession(1, "offline");
        expect(DispatchService.SESSION_INVALID, () -> service.listWaiting(null));
        expect(DispatchService.VALIDATION_ERROR, () -> service.assign(1, 1, null, session));
        expect(DispatchService.STALE_DATA, () -> service.assign(1, 1,
                new DispatchService.ShipmentStamp(ShipmentStatus.DA_PHAN_CONG, 1), session));
        expect(DispatchService.VALIDATION_ERROR, () -> service.unassign(1,
                new DispatchService.ShipmentStamp(ShipmentStatus.DA_PHAN_CONG, 1), 1, " ", session));
        expect(DispatchService.STALE_DATA, () -> service.unassign(1,
                new DispatchService.ShipmentStamp(ShipmentStatus.DA_LAY_HANG, 1), 1, "reason", session));
        try {
            new TrackingService().appendDispatchLog(null, 1, ShipmentStatus.DA_LAY_HANG,
                    ShipmentStatus.CHO_PHAN_CONG, 1, "reason");
            throw new AssertionError("invalid tracking transition accepted");
        } catch (SQLException expected) {
            checks++;
        }
        System.out.println("DispatchServiceSmoke: " + checks + " checks PASS (offline)");
    }

    private static Shipper shipper(ShipperWorkStatus status, Integer vehicleId, int active, int max) {
        return new Shipper(1, "Test Shipper", "0123456789", null, status, max, vehicleId, active);
    }

    private static void ok(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks++;
    }

    private static void expect(String code, Action action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Expected " + code);
        } catch (DispatchService.DispatchException expected) {
            ok(code.equals(expected.getCode()), "expected " + code + ", got " + expected.getCode());
        }
    }

    @FunctionalInterface private interface Action { void run() throws Exception; }
}
