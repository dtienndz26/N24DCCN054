package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.AdminDAO;
import com.courier.dao.AssignmentDAO;
import com.courier.dao.AssignmentDAO.ActiveAssignment;
import com.courier.dao.ShipmentDAO;
import com.courier.dao.ShipperDAO;
import com.courier.dao.TrackingLogDAO;
import com.courier.dao.VehicleDAO;
import com.courier.model.Shipment;
import com.courier.model.ShipmentDetail.TrackingRow;
import com.courier.model.enums.AssignmentEndReason;
import com.courier.model.enums.ShipmentStatus;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Owns tracking writes, including completion of the active assignment. */
public final class TrackingService {
    public static final String VALIDATION_ERROR = "VALIDATION_ERROR";
    public static final String SESSION_INVALID = "SESSION_INVALID";
    public static final String NOT_FOUND = "NOT_FOUND";
    public static final String STALE_DATA = "STALE_DATA";
    public static final String INVALID_TRANSITION = "INVALID_TRANSITION";
    public static final String OUTCOME_UNKNOWN = "OUTCOME_UNKNOWN";

    private final TrackingLogDAO trackingLogs;
    private final AdminDAO admins = new AdminDAO();
    private final ShipmentDAO shipments = new ShipmentDAO();
    private final AssignmentDAO assignments = new AssignmentDAO();
    private final ShipperDAO shippers = new ShipperDAO();
    private final VehicleDAO vehicles = new VehicleDAO();
    private final ConnectionProvider connections;

    public TrackingService() {
        this(new TrackingLogDAO(), ConnectionFactory::getConnection);
    }

    TrackingService(TrackingLogDAO trackingLogs) {
        this(trackingLogs, ConnectionFactory::getConnection);
    }

    TrackingService(TrackingLogDAO trackingLogs, ConnectionProvider connections) {
        this.trackingLogs = Objects.requireNonNull(trackingLogs, "trackingLogs");
        this.connections = Objects.requireNonNull(connections, "connections");
    }

    public record TrackingShipment(Shipment shipment, int lastTrackingId, Integer assignmentId) { }
    public record StatusChangeCommand(int shipmentId, ShipmentStatus expectedStatus,
                                      int expectedLastTrackingId, Integer expectedAssignmentId,
                                      ShipmentStatus nextStatus, String note) { }
    public record StatusResult(int shipmentId, ShipmentStatus status, int lastTrackingId) { }

    public List<TrackingShipment> listShipments(AdminSession session) throws SQLException, TrackingException {
        requireSession(session);
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            List<TrackingShipment> rows = new ArrayList<>();
            for (Shipment shipment : shipments.findAll(conn)) {
                ActiveAssignment active = assignments.findActiveByShipmentId(conn, shipment.shipmentId()).orElse(null);
                rows.add(new TrackingShipment(shipment, trackingLogs.latestId(conn, shipment.shipmentId()),
                        active == null ? null : active.assignmentId()));
            }
            return List.copyOf(rows);
        }
    }

    public List<TrackingRow> getTimeline(int shipmentId, AdminSession session)
            throws SQLException, TrackingException {
        requireSession(session);
        if (shipmentId <= 0) throw error(VALIDATION_ERROR, "Mã vận đơn không hợp lệ.");
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            if (shipments.findById(conn, shipmentId).isEmpty()) {
                throw error(NOT_FOUND, "Không tìm thấy vận đơn.");
            }
            return trackingLogs.findByShipmentId(conn, shipmentId);
        }
    }

    public List<ShipmentStatus> getAllowedNextStates(int shipmentId, AdminSession session)
            throws SQLException, TrackingException {
        requireSession(session);
        if (shipmentId <= 0) throw error(VALIDATION_ERROR, "Mã vận đơn không hợp lệ.");
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            Shipment shipment = shipments.findById(conn, shipmentId)
                    .orElseThrow(() -> error(NOT_FOUND, "Không tìm thấy vận đơn."));
            int failures = trackingLogs.countDeliveryFailures(conn, shipmentId);
            return allowedNextStates(shipment.status(), failures);
        }
    }

    static List<ShipmentStatus> allowedNextStates(ShipmentStatus current, int failures) {
        if (current == ShipmentStatus.DA_PHAN_CONG) return List.of(ShipmentStatus.DA_LAY_HANG);
        if (current == ShipmentStatus.DA_LAY_HANG) return List.of(ShipmentStatus.DANG_GIAO);
        if (current == ShipmentStatus.DANG_GIAO) return failures < 3
                ? List.of(ShipmentStatus.DA_GIAO, ShipmentStatus.GIAO_THAT_BAI)
                : List.of(ShipmentStatus.DA_GIAO);
        if (current == ShipmentStatus.GIAO_THAT_BAI) {
            if (failures < 1 || failures > 3) return List.of();
            return failures < 3
                    ? List.of(ShipmentStatus.DANG_GIAO, ShipmentStatus.CHO_HOAN_HANG)
                    : List.of(ShipmentStatus.CHO_HOAN_HANG);
        }
        if (current == ShipmentStatus.CHO_HOAN_HANG) return List.of(ShipmentStatus.DA_HOAN_HANG);
        return List.of();
    }

    public StatusResult updateStatus(StatusChangeCommand command, AdminSession session)
            throws SQLException, TrackingException {
        requireSession(session);
        if (command == null || command.shipmentId() <= 0 || command.expectedLastTrackingId() <= 0
                || command.expectedAssignmentId() == null || command.expectedAssignmentId() <= 0
                || command.nextStatus() == null) {
            throw error(VALIDATION_ERROR, "Thiếu dữ liệu xác nhận trạng thái.");
        }
        String note = command.note() == null ? null : command.note().trim();
        if (note != null && note.length() > 500) {
            throw error(VALIDATION_ERROR, "Ghi chú không quá 500 ký tự.");
        }
        if (note != null && note.isEmpty()) note = null;
        if (command.nextStatus() == ShipmentStatus.GIAO_THAT_BAI && note == null) {
            throw error(VALIDATION_ERROR, "Cần nhập lý do giao thất bại trong ô ghi chú.");
        }
        // The early check validates the transition shape; the real count is read under the shipment lock.
        if (!allowedNextStates(command.expectedStatus(), 1).contains(command.nextStatus())) {
            throw error(INVALID_TRANSITION, "Chuyển trạng thái vận đơn không hợp lệ.");
        }
        String finalNote = note;

        // Discover the assignment before the write transaction, then lock parents in D06 order.
        ActiveAssignment discovered;
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            discovered = assignments.findActiveByShipmentId(conn, command.shipmentId())
                    .orElseThrow(() -> error(STALE_DATA, "Phân công đã thay đổi. Hãy tải lại."));
        }
        if (discovered.assignmentId() != command.expectedAssignmentId()) {
            throw error(STALE_DATA, "Phân công đã thay đổi. Hãy tải lại.");
        }

        StatusResult saved = null;
        boolean commitAttempted = false;
        boolean committed = false;
        try (Connection conn = connections.open()) {
            conn.setAutoCommit(false);
            try {
                verifyAdmin(conn, session);
                Integer vehicleId = shippers.lockVehicleIdById(conn, discovered.shipperId()).orElse(null);
                if (!Objects.equals(vehicleId, discovered.vehicleId())
                        || vehicles.lockById(conn, discovered.vehicleId()) == null) {
                    throw error(STALE_DATA, "Shipper hoặc xe đã thay đổi. Hãy tải lại.");
                }
                Shipment current = shipments.lockById(conn, command.shipmentId())
                        .orElseThrow(() -> error(NOT_FOUND, "Không tìm thấy vận đơn."));
                ActiveAssignment active = assignments.lockActiveByShipmentId(conn, command.shipmentId()).orElse(null);
                if (current.status() != command.expectedStatus()
                        || !discovered.equals(active)
                        || assignments.countActiveByShipment(conn, command.shipmentId()) != 1
                        || trackingLogs.latestId(conn, command.shipmentId()) != command.expectedLastTrackingId()) {
                    throw error(STALE_DATA, "Trạng thái hoặc phân công đã thay đổi. Hãy tải lại.");
                }
                int failures = trackingLogs.countDeliveryFailures(conn, command.shipmentId());
                if (!allowedNextStates(current.status(), failures).contains(command.nextStatus())) {
                    throw error(INVALID_TRANSITION, "Đã đủ ba lần giao thất bại hoặc chuyển trạng thái không hợp lệ.");
                }
                AssignmentEndReason completion = switch (command.nextStatus()) {
                    case DA_GIAO -> AssignmentEndReason.DELIVERED;
                    case DA_HOAN_HANG -> AssignmentEndReason.RETURNED;
                    default -> null;
                };
                if (completion != null && assignments.complete(conn, active.assignmentId(), completion) != 1) {
                    throw error(STALE_DATA, "Phân công đã thay đổi. Hãy tải lại.");
                }
                if (shipments.updateStatusIfExpected(conn, command.shipmentId(), current.status(),
                        command.nextStatus()) != 1) {
                    throw error(STALE_DATA, "Vận đơn đã thay đổi. Hãy tải lại.");
                }
                trackingLogs.insertTransition(conn, command.shipmentId(), current.status(),
                        command.nextStatus(), session.getAdminId(), finalNote);
                saved = new StatusResult(command.shipmentId(), command.nextStatus(),
                        trackingLogs.latestId(conn, command.shipmentId()));
                commitAttempted = true;
                conn.commit();
                committed = true;
                return saved;
            } catch (SQLException | TrackingException | RuntimeException failure) {
                try { conn.rollback(); }
                catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                    throw new TrackingException(OUTCOME_UNKNOWN,
                            "Không xác định kết quả giao dịch. Hãy tải lại trước khi thao tác tiếp.", failure);
                }
                if (commitAttempted) throw new TrackingException(OUTCOME_UNKNOWN,
                        "Không xác định kết quả lưu. Hãy tải lại trước khi thao tác tiếp.", failure);
                throw failure;
            }
        } catch (SQLException closeFailure) {
            if (committed) return saved;
            throw closeFailure;
        }
    }

    private static void requireSession(AdminSession session) throws TrackingException {
        if (session == null || !session.isValid()) throw error(SESSION_INVALID, "Phiên Admin không hợp lệ.");
    }

    private void verifyAdmin(Connection conn, AdminSession session) throws SQLException, TrackingException {
        if (!session.isValid() || !admins.isActiveById(conn, session.getAdminId())) {
            throw error(SESSION_INVALID, "Phiên Admin không còn hoạt động. Vui lòng đăng nhập lại.");
        }
    }

    private static TrackingException error(String code, String message) {
        return new TrackingException(code, message, null);
    }

    public static final class TrackingException extends Exception {
        private final String code;
        private TrackingException(String code, String message, Throwable cause) {
            super(message, cause);
            this.code = code;
        }
        public String getCode() { return code; }
    }

    @FunctionalInterface interface ConnectionProvider { Connection open() throws SQLException; }

    /**
     * Appends the initial CHO_PHAN_CONG log using the shipment creator's connection.
     * Transaction ownership stays with the caller (ShipmentService).
     */
    public void appendInitialLog(Connection conn, int shipmentId, int adminId, String note)
            throws SQLException {
        trackingLogs.insertInitial(conn, shipmentId, adminId, note);
    }

    /** Internal S03R cancellation event; the caller validates state and owns the transaction. */
    public void appendCancellationLog(Connection conn, int shipmentId, ShipmentStatus oldStatus,
                                      int adminId, String reason) throws SQLException {
        if (oldStatus != ShipmentStatus.CHO_PHAN_CONG && oldStatus != ShipmentStatus.DA_PHAN_CONG) {
            throw new SQLException("Shipment status cannot be canceled.", "HY000");
        }
        trackingLogs.insertTransition(conn, shipmentId, oldStatus, ShipmentStatus.DA_HUY, adminId, reason);
    }

    /** Internal T01/T02 event; DispatchService validates the shipment and owns the transaction. */
    public void appendDispatchLog(Connection conn, int shipmentId, ShipmentStatus oldStatus,
                                  ShipmentStatus newStatus, int adminId, String note) throws SQLException {
        boolean assigning = oldStatus == ShipmentStatus.CHO_PHAN_CONG
                && newStatus == ShipmentStatus.DA_PHAN_CONG;
        boolean unassigning = oldStatus == ShipmentStatus.DA_PHAN_CONG
                && newStatus == ShipmentStatus.CHO_PHAN_CONG;
        if (!assigning && !unassigning) {
            throw new SQLException("Invalid dispatch transition.", "HY000");
        }
        trackingLogs.insertTransition(conn, shipmentId, oldStatus, newStatus, adminId, note);
    }
}
