package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.AdminDAO;
import com.courier.dao.AssignmentDAO;
import com.courier.dao.AssignmentDAO.ActiveAssignment;
import com.courier.dao.ServiceTypeDAO;
import com.courier.dao.ShipmentDAO;
import com.courier.dao.ShipperDAO;
import com.courier.dao.TrackingLogDAO;
import com.courier.dao.VehicleDAO;
import com.courier.model.ServiceType;
import com.courier.model.Shipment;
import com.courier.model.Shipper;
import com.courier.model.Vehicle;
import com.courier.model.enums.ServiceCode;
import com.courier.model.enums.ShipmentStatus;
import com.courier.model.enums.ShipperWorkStatus;
import com.courier.model.enums.VehicleStatus;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** T01/T02 dispatch. All writes share one connection and one transaction. */
public final class DispatchService {
    public static final String VALIDATION_ERROR = "VALIDATION_ERROR";
    public static final String SESSION_INVALID = "SESSION_INVALID";
    public static final String NOT_FOUND = "NOT_FOUND";
    public static final String STALE_DATA = "STALE_DATA";
    public static final String INVALID_TRANSITION = "INVALID_TRANSITION";
    public static final String SHIPPER_UNAVAILABLE = "SHIPPER_UNAVAILABLE";
    public static final String VEHICLE_UNAVAILABLE = "VEHICLE_UNAVAILABLE";
    public static final String ACTIVE_LIMIT_EXCEEDED = "ACTIVE_LIMIT_EXCEEDED";
    public static final String CAPACITY_EXCEEDED = "CAPACITY_EXCEEDED";
    public static final String UNSUPPORTED_SHIPMENT = "UNSUPPORTED_SHIPMENT";
    public static final String OUTCOME_UNKNOWN = "OUTCOME_UNKNOWN";

    private final AdminDAO admins = new AdminDAO();
    private final ShipmentDAO shipments = new ShipmentDAO();
    private final ShipperDAO shippers = new ShipperDAO();
    private final VehicleDAO vehicles = new VehicleDAO();
    private final ServiceTypeDAO serviceTypes = new ServiceTypeDAO();
    private final AssignmentDAO assignments = new AssignmentDAO();
    private final TrackingLogDAO trackingLogs = new TrackingLogDAO();
    private final TrackingService tracking = new TrackingService();
    private final ConnectionProvider connections;

    public DispatchService() { this(ConnectionFactory::getConnection); }

    DispatchService(ConnectionProvider connections) {
        this.connections = Objects.requireNonNull(connections);
    }

    public record ShipmentStamp(ShipmentStatus status, int lastTrackingId) { }
    public record DispatchShipment(Shipment shipment, ShipmentStamp stamp, Integer assignmentId,
                                   Integer shipperId, Integer vehicleId) { }
    public record Candidate(Shipper shipper, Vehicle vehicle, BigDecimal activeWeightKg, String reason) {
        public boolean eligible() { return reason == null; }
    }
    public record AssignmentResult(int shipmentId, int assignmentId, ShipmentStamp stamp) { }

    public List<DispatchShipment> listWaiting(AdminSession session) throws SQLException, DispatchException {
        return list(ShipmentStatus.CHO_PHAN_CONG, session);
    }

    public List<DispatchShipment> listAssigned(AdminSession session) throws SQLException, DispatchException {
        return list(ShipmentStatus.DA_PHAN_CONG, session);
    }

    private List<DispatchShipment> list(ShipmentStatus status, AdminSession session)
            throws SQLException, DispatchException {
        requireSession(session);
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            List<DispatchShipment> rows = new ArrayList<>();
            for (Shipment shipment : shipments.search(conn, null, null, null, status, null, null)) {
                ActiveAssignment active = assignments.findActiveByShipmentId(conn, shipment.shipmentId()).orElse(null);
                rows.add(new DispatchShipment(shipment,
                        new ShipmentStamp(shipment.status(), trackingLogs.latestId(conn, shipment.shipmentId())),
                        active == null ? null : active.assignmentId(),
                        active == null ? null : active.shipperId(),
                        active == null ? null : active.vehicleId()));
            }
            return List.copyOf(rows);
        }
    }

    /** Candidate data is advisory. assign() checks every condition again under locks. */
    public List<Candidate> findCandidates(int shipmentId, AdminSession session)
            throws SQLException, DispatchException {
        requireSession(session);
        if (shipmentId <= 0) throw error(VALIDATION_ERROR, "Chọn vận đơn hợp lệ.");
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            Shipment shipment = shipments.findById(conn, shipmentId)
                    .orElseThrow(() -> error(NOT_FOUND, "Không tìm thấy vận đơn."));
            if (shipment.status() != ShipmentStatus.CHO_PHAN_CONG) {
                throw error(INVALID_TRANSITION, "Vận đơn không còn chờ phân công. Hãy làm mới.");
            }
            ServiceType service = serviceTypes.findById(conn, shipment.serviceTypeId())
                    .orElseThrow(() -> error(NOT_FOUND, "Không tìm thấy dịch vụ của vận đơn."));
            List<Candidate> result = new ArrayList<>();
            for (Shipper shipper : shippers.search(conn, "", null)) {
                Vehicle vehicle = shipper.getVehicleId() == null ? null
                        : vehicles.findById(conn, shipper.getVehicleId()).orElse(null);
                BigDecimal load = vehicle == null ? BigDecimal.ZERO : vehicles.activeWeight(conn, vehicle.getId());
                result.add(new Candidate(shipper, vehicle, load,
                        candidateError(shipper, vehicle, load, shipment.weightKg(), service.serviceCode())));
            }
            return List.copyOf(result);
        }
    }

    static String candidateError(Shipper shipper, Vehicle vehicle, BigDecimal activeWeight,
                                 BigDecimal weight, ServiceCode serviceCode) {
        return candidateError(shipper, vehicle, shipper.getActiveCount(), activeWeight, weight, serviceCode);
    }

    private static String candidateError(Shipper shipper, Vehicle vehicle, int activeCount,
                                         BigDecimal activeWeight, BigDecimal weight, ServiceCode serviceCode) {
        if (shipper.getWorkStatus() != ShipperWorkStatus.ACTIVE) return "Shipper đang tạm nghỉ";
        if (shipper.getVehicleId() == null || vehicle == null) return "Shipper chưa có xe hợp lệ";
        if (vehicle.getStatus() != VehicleStatus.ACTIVE) return "Xe không hoạt động";
        if (activeCount >= shipper.getMaxActiveShipments()) return "Đã đạt giới hạn đơn ACTIVE";
        if (activeWeight.add(weight).compareTo(vehicle.getCapacityKg()) > 0) return "Vượt tổng tải xe";
        if (!vehicle.supportsShipment(weight, serviceCode.name())) return "Loại xe không phù hợp";
        return null;
    }

    public AssignmentResult assign(int shipmentId, int shipperId, ShipmentStamp expected,
                                   AdminSession session) throws SQLException, DispatchException {
        requireSession(session);
        if (shipmentId <= 0 || shipperId <= 0 || expected == null || expected.lastTrackingId() <= 0) {
            throw error(VALIDATION_ERROR, "Thiếu dữ liệu xác nhận phân công.");
        }
        if (expected.status() != ShipmentStatus.CHO_PHAN_CONG) {
            throw error(STALE_DATA, "Vận đơn đã thay đổi. Hãy tải lại.");
        }
        return write(session, conn -> {
            // Discover the service ID without retaining a shipment lock before the shipper/vehicle locks.
            Shipment observed = shipments.findById(conn, shipmentId)
                    .orElseThrow(() -> error(NOT_FOUND, "Không tìm thấy vận đơn."));
            Shipper shipper = shippers.lockDispatchProfileById(conn, shipperId)
                    .orElseThrow(() -> error(NOT_FOUND, "Không tìm thấy Shipper."));
            Integer vehicleId = shipper.getVehicleId();
            Vehicle vehicle = vehicleId == null ? null : vehicles.lockById(conn, vehicleId);
            ServiceType service = serviceTypes.findById(conn, observed.serviceTypeId())
                    .orElseThrow(() -> error(NOT_FOUND, "Không tìm thấy dịch vụ của vận đơn."));
            Shipment current = shipments.lockById(conn, shipmentId)
                    .orElseThrow(() -> error(NOT_FOUND, "Không tìm thấy vận đơn."));
            if (current.status() != expected.status() || current.serviceTypeId() != observed.serviceTypeId()
                    || trackingLogs.latestId(conn, shipmentId) != expected.lastTrackingId()) {
                throw error(STALE_DATA, "Vận đơn đã thay đổi. Hãy tải lại.");
            }
            if (assignments.findActiveByShipmentId(conn, shipmentId).isPresent()) {
                throw error(STALE_DATA, "Vận đơn đã có phân công ACTIVE. Hãy tải lại.");
            }
            int activeCount = assignments.countActiveByShipper(conn, shipperId);
            BigDecimal load = vehicle == null ? BigDecimal.ZERO : vehicles.activeWeight(conn, vehicle.getId());
            String reason = candidateError(shipper, vehicle, activeCount, load,
                    current.weightKg(), service.serviceCode());
            if (reason != null) throw candidateException(reason);
            int assignmentId = assignments.insertActive(conn, shipmentId, shipperId, vehicle.getId());
            if (shipments.updateStatusIfExpected(conn, shipmentId, ShipmentStatus.CHO_PHAN_CONG,
                    ShipmentStatus.DA_PHAN_CONG) != 1) {
                throw error(STALE_DATA, "Vận đơn đã thay đổi. Hãy tải lại.");
            }
            tracking.appendDispatchLog(conn, shipmentId, ShipmentStatus.CHO_PHAN_CONG,
                    ShipmentStatus.DA_PHAN_CONG, session.getAdminId(), null);
            return new AssignmentResult(shipmentId, assignmentId,
                    new ShipmentStamp(ShipmentStatus.DA_PHAN_CONG, trackingLogs.latestId(conn, shipmentId)));
        });
    }

    public AssignmentResult unassign(int shipmentId, ShipmentStamp expected, Integer expectedAssignmentId,
                                     String reason, AdminSession session) throws SQLException, DispatchException {
        requireSession(session);
        String note = reason == null ? "" : reason.trim();
        if (shipmentId <= 0 || expected == null || expected.lastTrackingId() <= 0
                || expectedAssignmentId == null || expectedAssignmentId <= 0
                || note.isEmpty() || note.length() > 500) {
            throw error(VALIDATION_ERROR, "Thiếu dữ liệu hoặc lý do bỏ phân công không hợp lệ.");
        }
        if (expected.status() != ShipmentStatus.DA_PHAN_CONG) {
            throw error(STALE_DATA, "Vận đơn không còn ở trạng thái đã phân công. Hãy tải lại.");
        }
        // Discover IDs before the write transaction, as in ShipmentService.cancel().
        ActiveAssignment discovered;
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            discovered = assignments.findActiveByShipmentId(conn, shipmentId)
                    .orElseThrow(() -> error(STALE_DATA, "Phân công đã thay đổi. Hãy tải lại."));
        }
        if (discovered.assignmentId() != expectedAssignmentId) {
            throw error(STALE_DATA, "Phân công đã thay đổi. Hãy tải lại.");
        }
        return write(session, conn -> {
            Integer vehicleId = shippers.lockVehicleIdById(conn, discovered.shipperId()).orElse(null);
            if (!Objects.equals(vehicleId, discovered.vehicleId())
                    || vehicles.lockById(conn, discovered.vehicleId()) == null) {
                throw error(STALE_DATA, "Xe đã thay đổi. Hãy tải lại.");
            }
            Shipment current = shipments.lockById(conn, shipmentId)
                    .orElseThrow(() -> error(NOT_FOUND, "Không tìm thấy vận đơn."));
            ActiveAssignment active = assignments.lockActiveByShipmentId(conn, shipmentId).orElse(null);
            if (current.status() != ShipmentStatus.DA_PHAN_CONG
                    || !discovered.equals(active)
                    || trackingLogs.latestId(conn, shipmentId) != expected.lastTrackingId()) {
                throw error(STALE_DATA, "Vận đơn hoặc phân công đã thay đổi. Hãy tải lại.");
            }
            if (assignments.closeUnassigned(conn, active.assignmentId()) != 1
                    || shipments.updateStatusIfExpected(conn, shipmentId, ShipmentStatus.DA_PHAN_CONG,
                    ShipmentStatus.CHO_PHAN_CONG) != 1) {
                throw error(STALE_DATA, "Vận đơn hoặc phân công đã thay đổi. Hãy tải lại.");
            }
            tracking.appendDispatchLog(conn, shipmentId, ShipmentStatus.DA_PHAN_CONG,
                    ShipmentStatus.CHO_PHAN_CONG, session.getAdminId(), note);
            return new AssignmentResult(shipmentId, active.assignmentId(),
                    new ShipmentStamp(ShipmentStatus.CHO_PHAN_CONG, trackingLogs.latestId(conn, shipmentId)));
        });
    }

    private <T> T write(AdminSession session, WriteAction<T> action) throws SQLException, DispatchException {
        T saved = null;
        boolean commitAttempted = false;
        boolean committed = false;
        try (Connection conn = connections.open()) {
            conn.setAutoCommit(false);
            try {
                verifyAdmin(conn, session);
                saved = action.run(conn);
                commitAttempted = true;
                conn.commit();
                committed = true;
                return saved;
            } catch (SQLException | DispatchException | RuntimeException failure) {
                try { conn.rollback(); }
                catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                    throw new DispatchException(OUTCOME_UNKNOWN,
                            "Không xác định kết quả giao dịch. Hãy tải lại trước khi thao tác tiếp.", failure);
                }
                if (commitAttempted) throw new DispatchException(OUTCOME_UNKNOWN,
                        "Không xác định kết quả lưu. Hãy tải lại trước khi thao tác tiếp.", failure);
                throw failure;
            }
        } catch (SQLException closeFailure) {
            if (committed) return saved;
            throw closeFailure;
        }
    }

    private static DispatchException candidateException(String reason) {
        String code = switch (reason) {
            case "Shipper đang tạm nghỉ", "Shipper chưa có xe hợp lệ" -> SHIPPER_UNAVAILABLE;
            case "Xe không hoạt động" -> VEHICLE_UNAVAILABLE;
            case "Đã đạt giới hạn đơn ACTIVE" -> ACTIVE_LIMIT_EXCEEDED;
            case "Vượt tổng tải xe" -> CAPACITY_EXCEEDED;
            default -> UNSUPPORTED_SHIPMENT;
        };
        return error(code, reason + ". Hãy làm mới danh sách ứng viên.");
    }

    private static void requireSession(AdminSession session) throws DispatchException {
        if (session == null || !session.isValid()) throw error(SESSION_INVALID, "Phiên Admin không hợp lệ.");
    }

    private void verifyAdmin(Connection conn, AdminSession session) throws SQLException, DispatchException {
        if (!session.isValid() || !admins.isActiveById(conn, session.getAdminId())) {
            throw error(SESSION_INVALID, "Phiên Admin không còn hoạt động. Vui lòng đăng nhập lại.");
        }
    }

    private static DispatchException error(String code, String message) {
        return new DispatchException(code, message, null);
    }

    public static final class DispatchException extends Exception {
        private final String code;
        private DispatchException(String code, String message, Throwable cause) {
            super(message, cause);
            this.code = code;
        }
        public String getCode() { return code; }
    }

    @FunctionalInterface interface ConnectionProvider { Connection open() throws SQLException; }
    @FunctionalInterface private interface WriteAction<T> {
        T run(Connection conn) throws SQLException, DispatchException;
    }
}
