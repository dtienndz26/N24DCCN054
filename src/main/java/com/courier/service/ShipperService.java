package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.AdminDAO;
import com.courier.dao.ShipperDAO;
import com.courier.dao.VehicleDAO;
import com.courier.model.Vehicle;
import com.courier.model.enums.VehicleStatus;
import com.courier.model.Shipper;
import com.courier.model.ShipperActiveShipment;
import com.courier.model.enums.ShipperWorkStatus;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/** Business rules and transactions for C04. No Swing or SQL belongs in this class's callers. */
public final class ShipperService {
    public static final String VALIDATION_ERROR = "VALIDATION_ERROR";
    public static final String SESSION_INVALID = "SESSION_INVALID";
    public static final String NOT_FOUND = "NOT_FOUND";
    public static final String STALE_DATA = "STALE_DATA";
    public static final String ACTIVE_ASSIGNMENTS = "ACTIVE_ASSIGNMENTS";
    public static final String CAPACITY_TOO_LOW = "CAPACITY_TOO_LOW";
    public static final String VEHICLE_UNAVAILABLE = "VEHICLE_UNAVAILABLE";

    private static final Pattern PHONE = Pattern.compile("(?:0[0-9]{9}|\\+84[0-9]{9})");
    private final ShipperDAO shippers = new ShipperDAO();
    private final AdminDAO admins = new AdminDAO();
    private final VehicleDAO vehicles = new VehicleDAO();
    private final ConnectionProvider connections;

    public ShipperService() {
        this(ConnectionFactory::getConnection);
    }

    ShipperService(ConnectionProvider connections) {
        this.connections = Objects.requireNonNull(connections);
    }

    /** Blank keyword returns all; null status includes ACTIVE and ON_LEAVE. */
    public List<Shipper> search(String keyword, ShipperWorkStatus status, AdminSession session)
            throws SQLException, ShipperException {
        requireSession(session);
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            return shippers.search(conn, keyword == null ? "" : keyword.trim(), status);
        }
    }

    public Optional<Shipper> getById(int shipperId, AdminSession session)
            throws SQLException, ShipperException {
        requireSession(session);
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            if (shipperId <= 0) return Optional.empty();
            return shippers.findById(conn, shipperId);
        }
    }

    public Shipper create(ShipperDraft draft, AdminSession session)
            throws SQLException, ShipperException {
        requireSession(session);
        ShipperDraft valid = normalize(draft);
        return write(session, conn -> shippers.insert(conn, valid.name(), valid.phone(),
                valid.serviceArea(), valid.maxActiveShipments()));
    }

    /** Read-only; assignment ACTIVE is authoritative, regardless of shipment status. */
    public List<ShipperActiveShipment> getActiveShipments(int shipperId, AdminSession session)
            throws SQLException, ShipperException {
        requireSession(session);
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            if (shipperId <= 0) return List.of();
            return shippers.findActiveShipments(conn, shipperId);
        }
    }

    public Shipper update(int shipperId, ShipperDraft draft, Shipper expectedOriginal,
                          AdminSession session) throws SQLException, ShipperException {
        requireSession(session);
        requireSnapshot(shipperId, expectedOriginal);
        ShipperDraft valid = normalize(draft);
        return write(session, conn -> {
            Shipper current = lockedCurrent(conn, shipperId, expectedOriginal);
            if (valid.maxActiveShipments() < current.getActiveCount()) {
                throw error(CAPACITY_TOO_LOW, "maxActiveShipments",
                        "Không thể đặt giới hạn thấp hơn số vận đơn đang phụ trách ("
                                + current.getActiveCount() + ").");
            }
            requireOne(shippers.updateProfile(conn, shipperId, valid.name(), valid.phone(),
                    valid.serviceArea(), valid.maxActiveShipments()));
            return shippers.findById(conn, shipperId)
                    .orElseThrow(() -> new SQLException("Updated shipper row is missing.", "HY000"));
        });
    }

    public Shipper setWorkStatus(int shipperId, ShipperWorkStatus newStatus,
                                 Shipper expectedOriginal, AdminSession session)
            throws SQLException, ShipperException {
        requireSession(session);
        requireSnapshot(shipperId, expectedOriginal);
        if (newStatus == null) throw error(VALIDATION_ERROR, "workStatus", "Trạng thái không hợp lệ.");
        return write(session, conn -> {
            Shipper current = lockedCurrent(conn, shipperId, expectedOriginal);
            if (current.getWorkStatus() == newStatus) return current;
            if (newStatus == ShipperWorkStatus.ON_LEAVE && current.getActiveCount() > 0) {
                throw error(ACTIVE_ASSIGNMENTS, "workStatus",
                        "Shipper đang phụ trách " + current.getActiveCount()
                                + " vận đơn. Cần xử lý các phân công hiện tại trước khi chuyển sang Tạm nghỉ.");
            }
            requireOne(shippers.setWorkStatus(conn, shipperId, newStatus));
            return shippers.findById(conn, shipperId)
                    .orElseThrow(() -> new SQLException("Updated shipper row is missing.", "HY000"));
        });
    }

    /** Value snapshot covers the vehicle relation only; profile edits keep their existing C04 contract. */
    public Shipper changeCurrentVehicle(int shipperId, Integer newVehicleId,
                                        Integer expectedOldVehicleId, AdminSession session)
            throws SQLException, ShipperException {
        requireSession(session);
        if (shipperId <= 0 || (newVehicleId != null && newVehicleId <= 0)
                || (expectedOldVehicleId != null && expectedOldVehicleId <= 0))
            throw error(VALIDATION_ERROR, "vehicleId", "Mã Shipper hoặc phương tiện không hợp lệ.");
        try {
            return write(session, conn -> {
                Shipper current = shippers.lockById(conn, shipperId)
                        .orElseThrow(() -> error(NOT_FOUND, null, "Không tìm thấy Shipper."));
                if (!Objects.equals(current.getVehicleId(), expectedOldVehicleId))
                    throw error(STALE_DATA, "vehicleId", "Phương tiện của Shipper đã thay đổi. Vui lòng tải lại.");
                // Parent order: shipper, then both vehicle IDs in ascending order, as in D06.
                java.util.SortedSet<Integer> ids = new java.util.TreeSet<>();
                if (current.getVehicleId() != null) ids.add(current.getVehicleId());
                if (newVehicleId != null) ids.add(newVehicleId);
                Vehicle target = null;
                for (int id : ids) {
                    Vehicle locked = vehicles.lockById(conn, id);
                    if (locked == null) throw error(NOT_FOUND, "vehicleId", "Không tìm thấy phương tiện.");
                    if (Objects.equals(newVehicleId, id)) target = locked;
                }
                if (Objects.equals(newVehicleId, current.getVehicleId())) return current;
                if (current.getActiveCount() > 0)
                    throw error(ACTIVE_ASSIGNMENTS, "vehicleId", "Shipper còn phân công ACTIVE, không được đổi hoặc bỏ xe.");
                if (target != null) {
                    Integer owner = vehicles.findCurrentShipperId(conn, target.getId());
                    if (target.getStatus() != VehicleStatus.ACTIVE
                            || (owner != null && owner != shipperId)
                            || vehicles.hasActiveAssignments(conn, target.getId()))
                        throw error(VEHICLE_UNAVAILABLE, "vehicleId", "Xe không hoạt động hoặc đang được sử dụng.");
                }
                requireOne(shippers.setCurrentVehicle(conn, shipperId, newVehicleId));
                return shippers.findById(conn, shipperId)
                        .orElseThrow(() -> new SQLException("Updated shipper missing", "HY000"));
            });
        } catch (SQLException sql) {
            if (sql.getErrorCode() == 2601 || sql.getErrorCode() == 2627) {
                ShipperException conflict = error(VEHICLE_UNAVAILABLE, "vehicleId", "Xe đã được gán cho Shipper khác.");
                conflict.initCause(sql);
                throw conflict;
            }
            throw sql;
        }
    }

    private Shipper lockedCurrent(Connection conn, int shipperId, Shipper expected)
            throws SQLException, ShipperException {
        Shipper current = shippers.lockById(conn, shipperId)
                .orElseThrow(() -> error(NOT_FOUND, null, "Không tìm thấy shipper."));
        if (!sameSnapshot(current, expected)) {
            throw error(STALE_DATA, null, "Hồ sơ shipper đã thay đổi. Vui lòng tải lại trước khi thao tác.");
        }
        return current;
    }

    private Shipper write(AdminSession session, WriteAction action)
            throws SQLException, ShipperException {
        try (Connection conn = connections.open()) {
            // Serializable protects the ACTIVE-assignment count from concurrent inserts/updates.
            conn.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);
            conn.setAutoCommit(false);
            try {
                verifyAdmin(conn, session);
                Shipper result = action.run(conn);
                conn.commit();
                return result;
            } catch (SQLException | ShipperException | RuntimeException failure) {
                try {
                    conn.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }
        }
    }

    private void verifyAdmin(Connection conn, AdminSession session)
            throws SQLException, ShipperException {
        if (!session.isValid() || !admins.isActiveById(conn, session.getAdminId())) {
            throw error(SESSION_INVALID, null, "Phiên Admin không còn hợp lệ. Vui lòng đăng nhập lại.");
        }
    }

    private static void requireSession(AdminSession session) throws ShipperException {
        if (session == null || !session.isValid()) {
            throw error(SESSION_INVALID, null, "Phiên Admin không hợp lệ.");
        }
    }

    private static void requireSnapshot(int shipperId, Shipper original) throws ShipperException {
        if (shipperId <= 0 || original == null || original.getId() != shipperId) {
            throw error(VALIDATION_ERROR, null, "Cần tải hồ sơ shipper trước khi sửa.");
        }
    }

    private static void requireOne(int count) throws SQLException, ShipperException {
        if (count == 0) throw error(STALE_DATA, null, "Hồ sơ shipper đã thay đổi. Vui lòng tải lại.");
        if (count != 1) throw new SQLException("Unexpected shipper update count.", "HY000");
    }

    private static boolean sameSnapshot(Shipper a, Shipper b) {
        return a.getId() == b.getId()
                && Objects.equals(a.getName(), b.getName())
                && Objects.equals(a.getPhone(), b.getPhone())
                && Objects.equals(a.getServiceArea(), b.getServiceArea())
                && a.getWorkStatus() == b.getWorkStatus()
                && a.getMaxActiveShipments() == b.getMaxActiveShipments()
                && Objects.equals(a.getCurrentVehicleId(), b.getCurrentVehicleId())
                && a.getActiveCount() == b.getActiveCount();
    }

    private static ShipperDraft normalize(ShipperDraft draft) throws ShipperException {
        if (draft == null) throw error(VALIDATION_ERROR, null, "Thiếu thông tin shipper.");
        String name = trim(draft.name());
        String phone = trim(draft.phone());
        String area = trim(draft.serviceArea());
        if (name.isEmpty() || name.length() > 100) {
            throw error(VALIDATION_ERROR, "name", "Họ tên bắt buộc và không được vượt quá 100 ký tự.");
        }
        if (!PHONE.matcher(phone).matches() || phone.length() > 20) {
            throw error(VALIDATION_ERROR, "phone", "Số điện thoại phải có 10 chữ số bắt đầu bằng 0 hoặc +84 và 9 chữ số.");
        }
        if (area.length() > 100) {
            throw error(VALIDATION_ERROR, "serviceArea", "Khu vực phụ trách không được vượt quá 100 ký tự.");
        }
        if (draft.maxActiveShipments() < 1) {
            throw error(VALIDATION_ERROR, "maxActiveShipments", "Giới hạn số đơn phải từ 1 trở lên.");
        }
        return new ShipperDraft(name, phone, area.isEmpty() ? null : area,
                draft.maxActiveShipments());
    }

    private static String trim(String value) { return value == null ? "" : value.trim(); }
    private static ShipperException error(String code, String field, String message) {
        return new ShipperException(code, field, message);
    }

    public record ShipperDraft(String name, String phone, String serviceArea, int maxActiveShipments) { }

    public static final class ShipperException extends Exception {
        private final String code;
        private final String field;
        private ShipperException(String code, String field, String message) {
            super(message);
            this.code = code;
            this.field = field;
        }
        public String getCode() { return code; }
        public String getField() { return field; }
    }

    @FunctionalInterface
    interface ConnectionProvider { Connection open() throws SQLException; }

    @FunctionalInterface
    private interface WriteAction { Shipper run(Connection conn) throws SQLException, ShipperException; }
}
