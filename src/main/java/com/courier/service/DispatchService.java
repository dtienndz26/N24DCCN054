package com.courier.service;

import com.courier.dao.*;
import com.courier.integration.*;
import com.courier.model.*;
import com.courier.model.enums.*;
import java.math.BigDecimal;
import java.sql.*;
import java.util.*;

public class DispatchService {
    private final ShipperDAO shippers = new ShipperDAO();
    private final VehicleDAO vehicles = new VehicleDAO();
    private final AssignmentDAO assignments = new AssignmentDAO();
    private final ShipmentDispatchGateway shipments;
    private final TrackingWriter tracking;
    private final AdminSessionProvider sessions;

    public DispatchService(ShipmentDispatchGateway shipments, TrackingWriter tracking, AdminSessionProvider sessions) {
        this.shipments = Objects.requireNonNull(shipments);
        this.tracking = Objects.requireNonNull(tracking);
        this.sessions = new AuthenticationSessionAdapter(sessions);
    }

    public int assign(int shipmentId, int shipperId) {
        AdminSession session = sessions.currentSession();
        int admin = session.getAdminId();

        return ServiceSupport.tx(c -> {

                // 1. Kiểm tra và khóa thông tin shipper
                Shipper s = shippers.lockById(c, shipperId)
                        .orElseThrow(() -> new IllegalArgumentException(
                                "Không tìm thấy shipper."));

                // 2. Kiểm tra trạng thái làm việc của shipper
                if (s.getWorkStatus() != ShipperWorkStatus.ACTIVE) {
                throw new IllegalArgumentException(
                        "Shipper không hoạt động.");
                }

                // 3. Kiểm tra shipper đã được phân xe chưa
                if (s.getVehicleId() == null) {
                throw new IllegalArgumentException(
                        "Shipper chưa được phân xe.");
                }

                // 4. Lấy và khóa thông tin phương tiện
                Vehicle v = vehicles.lockById(c, s.getVehicleId());

                if (v == null) {
                throw new IllegalArgumentException(
                        "Không tìm thấy phương tiện.");
                }

                // 5. Kiểm tra thông tin đơn hàng
                ShipmentDispatchView sh = shipments.lockForDispatch(c, shipmentId);

                if (sh == null) {
                throw new IllegalArgumentException(
                        "Không tìm thấy đơn hàng.");
                }

                if (!"CHO_PHAN_CONG".equals(sh.status())) {
                throw new IllegalArgumentException(
                        "Đơn hàng không ở trạng thái chờ phân công.");
                }

                // 6. Kiểm tra số lượng đơn đang hoạt động của shipper
                int count = s.getActiveCount();

                if (count + 1 > s.getMaxActiveShipments()) {
                throw new IllegalArgumentException(
                        "Shipper đã đạt giới hạn đơn hàng.");
                }

                // 7. Kiểm tra tổng trọng lượng đơn hàng trên phương tiện
                BigDecimal active = vehicles.activeWeight(c, v.getId());

                if (active.add(sh.weightKg()).compareTo(v.getCapacityKg()) > 0) {
                throw new IllegalArgumentException(
                        "Vượt quá tải trọng của phương tiện.");
                }

                // 8. Kiểm tra phương tiện có hỗ trợ đơn hàng không
                if (!v.supportsShipment(sh.weightKg(), sh.serviceCode())) {
                throw new IllegalArgumentException(
                        "Phương tiện không hỗ trợ loại đơn hàng này.");
                }

                // 9. Tạo phân công đơn hàng
                int id = assignments.insertActive(
                        c,
                        shipmentId,
                        shipperId,
                        v.getId()
                );

                // 10. Cập nhật trạng thái đơn hàng
                shipments.changeStatus(
                        c,
                        shipmentId,
                        "CHO_PHAN_CONG",
                        "DA_PHAN_CONG"
                );

                // 11. Ghi nhận lịch sử thay đổi trạng thái
                tracking.recordDispatchTransition(
                        c,
                        shipmentId,
                        "CHO_PHAN_CONG",
                        "DA_PHAN_CONG",
                        admin
                );

                return id;
        });
}

    public void unassign(int shipmentId, String note) {
        if (note == null || note.isBlank()) {
            throw new IllegalArgumentException(
                    "Vui lòng nhập lý do bỏ phân công."
            );
        }
        AdminSession session = sessions.currentSession();
        ServiceSupport.tx(c -> {
            Assignment discovered =
                    assignments.findActive(c, shipmentId);
            if (discovered == null) {
                throw new IllegalArgumentException(
                        "Không có assignment ACTIVE."
                );
            }

            shippers.lockById(c, discovered.getShipperId());
            vehicles.lockById(c, discovered.getVehicleId());

            ShipmentDispatchView sh = shipments.lockForDispatch(c, shipmentId);
            if (!"DA_PHAN_CONG".equals(sh.status())) {
                throw new IllegalArgumentException(
                        "Chỉ được bỏ phân công trước khi lấy hàng."
                );
            }

            Assignment a = assignments.findActive(c, shipmentId);
            if (a == null || a.getId() != discovered.getId()) {
                throw new IllegalArgumentException(
                        "Phân công đã thay đổi, vui lòng tải lại."
                );
            }

            assignments.closeActive(
                    c,
                    shipmentId,
                    AssignmentEndReason.UNASSIGNED
            );

            shipments.changeStatus(
                    c,
                    shipmentId,
                    "DA_PHAN_CONG",
                    "CHO_PHAN_CONG"
            );

            tracking.recordDispatchTransition(
                    c,
                    shipmentId,
                    "DA_PHAN_CONG",
                    "CHO_PHAN_CONG",
                    note.trim(),
                    session.getAdminId()
            );
            return null;
        });
    }

    public List<ShipmentDispatchView> listAssignable() {
        return ServiceSupport.read(shipments::listAssignable);
    }
}
