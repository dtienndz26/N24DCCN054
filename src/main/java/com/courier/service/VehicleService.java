package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.AdminDAO;
import com.courier.dao.VehicleDAO;
import com.courier.factory.VehicleFactory;
import com.courier.model.Vehicle;
import com.courier.model.Shipper;
import com.courier.model.enums.VehicleType;
import com.courier.model.enums.VehicleStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.*;

/** C05 business rules. A public operation without a valid Admin never opens JDBC. */
public final class VehicleService {
    public static final String VALIDATION_ERROR = "VALIDATION_ERROR";
    public static final String SESSION_INVALID = "SESSION_INVALID";
    public static final String NOT_FOUND = "NOT_FOUND";
    public static final String STALE_DATA = "STALE_DATA";
    public static final String DUPLICATE_PLATE = "DUPLICATE_PLATE";
    public static final String ACTIVE_ASSIGNMENTS = "ACTIVE_ASSIGNMENTS";
    private final VehicleDAO vehicles = new VehicleDAO();
    private final AdminDAO admins = new AdminDAO();
    private final ConnectionProvider connections;

    public VehicleService() { this(ConnectionFactory::getConnection); }
    VehicleService(ConnectionProvider connections) { this.connections = Objects.requireNonNull(connections); }

    public record VehicleDraft(String plateNumber, VehicleType type, BigDecimal capacityKg) { }
    public record VehicleDetails(Vehicle vehicle, Shipper currentShipper, BigDecimal activeWeightKg) { }

    public List<Vehicle> list(AdminSession session) throws SQLException, VehicleException {
        return search("", null, null, session);
    }
    public List<Vehicle> search(String keyword, VehicleStatus status, AdminSession session)
            throws SQLException, VehicleException {
        return search(keyword, null, status, session);
    }
    public List<Vehicle> search(String keyword, VehicleType type, VehicleStatus status, AdminSession session)
            throws SQLException, VehicleException {
        requireSession(session);
        try (Connection c = connections.open()) {
            verifyAdmin(c, session);
            return vehicles.search(c, keyword, type, status);
        }
    }
    public Optional<Vehicle> getById(int id, AdminSession session) throws SQLException, VehicleException {
        requireSession(session);
        try (Connection c = connections.open()) {
            verifyAdmin(c, session);
            return id <= 0 ? Optional.empty() : vehicles.findById(c, id);
        }
    }
    public Optional<VehicleDetails> getDetails(int id, AdminSession session)
            throws SQLException, VehicleException {
        requireSession(session);
        try (Connection c = connections.open()) {
            verifyAdmin(c, session);
            Optional<Vehicle> found = id <= 0 ? Optional.empty() : vehicles.findById(c, id);
            if (found.isEmpty()) return Optional.empty();
            return Optional.of(new VehicleDetails(found.get(),
                    vehicles.findCurrentShipper(c, id).orElse(null), vehicles.activeWeight(c, id)));
        }
    }
    public List<Vehicle> listAvailable(AdminSession session) throws SQLException, VehicleException {
        requireSession(session);
        try (Connection c = connections.open()) {
            verifyAdmin(c, session);
            return vehicles.listAvailable(c);
        }
    }
    public Vehicle create(String plate, VehicleType type, BigDecimal capacity, AdminSession session)
            throws SQLException, VehicleException {
        requireSession(session);
        VehicleDraft valid = normalize(new VehicleDraft(plate, type, capacity));
        return write(session, c -> {
            ensurePlate(c, valid.plateNumber(), 0);
            int id = vehicles.insert(c, valid.plateNumber(), valid.type(), valid.capacityKg(), VehicleStatus.ACTIVE);
            return vehicles.findById(c, id).orElseThrow(() -> new SQLException("Inserted vehicle missing", "HY000"));
        });
    }
    public Vehicle update(int id, VehicleDraft draft, Vehicle expectedOriginal, AdminSession session)
            throws SQLException, VehicleException {
        requireSession(session);
        requireSnapshot(id, expectedOriginal);
        VehicleDraft valid = normalize(draft);
        return write(session, c -> {
            Vehicle current = lockedCurrent(c, id, expectedOriginal);
            guardActive(c, current, valid.type(), valid.capacityKg(), current.getStatus());
            ensurePlate(c, valid.plateNumber(), id);
            vehicles.update(c, VehicleFactory.create(id, valid.plateNumber(), valid.type(),
                    valid.capacityKg(), current.getStatus()));
            return readUpdated(c, id);
        });
    }
    public Vehicle setStatus(int id, VehicleStatus status, Vehicle expectedOriginal, AdminSession session)
            throws SQLException, VehicleException {
        requireSession(session);
        requireSnapshot(id, expectedOriginal);
        if (status == null) throw error(VALIDATION_ERROR, "status", "Trạng thái xe không hợp lệ.");
        return write(session, c -> {
            Vehicle current = lockedCurrent(c, id, expectedOriginal);
            guardActive(c, current, current.getType(), current.getCapacityKg(), status);
            vehicles.update(c, VehicleFactory.create(id, current.getPlateNumber(), current.getType(),
                    current.getCapacityKg(), status));
            return readUpdated(c, id);
        });
    }
    private Vehicle readUpdated(Connection c, int id) throws SQLException {
        return vehicles.findById(c, id).orElseThrow(() -> new SQLException("Updated vehicle missing", "HY000"));
    }
    private void guardActive(Connection c, Vehicle current, VehicleType type, BigDecimal capacity,
                             VehicleStatus status) throws SQLException, VehicleException {
        boolean active = vehicles.hasActiveAssignments(c, current.getId());
        BigDecimal load = vehicles.activeWeight(c, current.getId());
        if (active && (type != current.getType() || capacity.compareTo(current.getCapacityKg()) != 0
                || status != VehicleStatus.ACTIVE)) {
            throw error(ACTIVE_ASSIGNMENTS, null,
                    "Xe còn phân công ACTIVE: không được đổi loại, tải trọng hoặc bảo trì/ngừng sử dụng.");
        }
        if (load.compareTo(capacity) > 0) {
            throw error(ACTIVE_ASSIGNMENTS, "capacityKg", "Tải trọng xe thấp hơn tổng tải ACTIVE hiện tại.");
        }
    }
    private Vehicle lockedCurrent(Connection c, int id, Vehicle expected) throws SQLException, VehicleException {
        Vehicle current = vehicles.lockById(c, id);
        if (current == null) throw error(NOT_FOUND, null, "Không tìm thấy phương tiện.");
        if (!Objects.equals(current.getPlateNumber(), expected.getPlateNumber())
                || current.getType() != expected.getType() || current.getStatus() != expected.getStatus()
                || expected.getCapacityKg() == null
                || current.getCapacityKg().compareTo(expected.getCapacityKg()) != 0) {
            throw error(STALE_DATA, null, "Phương tiện đã thay đổi. Vui lòng tải lại trước khi thao tác.");
        }
        return current;
    }
    private void ensurePlate(Connection c, String plate, int id) throws SQLException, VehicleException {
        if (vehicles.plateExists(c, plate, id))
            throw error(DUPLICATE_PLATE, "plateNumber", "Biển số đã được sử dụng.");
    }
    private static VehicleDraft normalize(VehicleDraft draft) throws VehicleException {
        if (draft == null) throw error(VALIDATION_ERROR, null, "Thiếu thông tin phương tiện.");
        String plate = draft.plateNumber() == null ? "" : draft.plateNumber().trim().toUpperCase(Locale.ROOT);
        if (plate.isEmpty() || plate.length() > 20)
            throw error(VALIDATION_ERROR, "plateNumber", "Biển số bắt buộc, tối đa 20 ký tự.");
        if (draft.type() == null) throw error(VALIDATION_ERROR, "type", "Loại xe không hợp lệ.");
        BigDecimal capacity = draft.capacityKg();
        if (capacity == null || capacity.signum() <= 0 || capacity.compareTo(new BigDecimal("999999.99")) > 0)
            throw error(VALIDATION_ERROR, "capacityKg", "Tải trọng phải lớn hơn 0 và không vượt 999999.99 kg.");
        try { capacity = capacity.setScale(2, RoundingMode.UNNECESSARY); }
        catch (ArithmeticException e) {
            throw error(VALIDATION_ERROR, "capacityKg", "Tải trọng phải biểu diễn chính xác với tối đa hai chữ số thập phân.");
        }
        return new VehicleDraft(plate, draft.type(), capacity);
    }
    private static void requireSnapshot(int id, Vehicle expected) throws VehicleException {
        if (id <= 0 || expected == null || expected.getId() != id)
            throw error(VALIDATION_ERROR, null, "Cần hồ sơ gốc đúng mã xe trước khi cập nhật.");
    }
    private static void requireSession(AdminSession session) throws VehicleException {
        if (session == null || !session.isValid()) throw error(SESSION_INVALID, null, "Phiên Admin không hợp lệ.");
    }
    private void verifyAdmin(Connection c, AdminSession session) throws SQLException, VehicleException {
        if (!session.isValid() || !admins.isActiveById(c, session.getAdminId()))
            throw error(SESSION_INVALID, null, "Phiên Admin không còn hoạt động. Vui lòng đăng nhập lại.");
    }
    private Vehicle write(AdminSession session, WriteAction action) throws SQLException, VehicleException {
        try (Connection c = connections.open()) {
            c.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);
            c.setAutoCommit(false);
            try {
                verifyAdmin(c, session);
                Vehicle result = action.run(c);
                c.commit();
                return result;
            } catch (SQLException | VehicleException | RuntimeException e) {
                try { c.rollback(); } catch (SQLException rollback) { e.addSuppressed(rollback); }
                if (e instanceof SQLException sql && (sql.getErrorCode() == 2601 || sql.getErrorCode() == 2627)) {
                    VehicleException conflict = error(DUPLICATE_PLATE, "plateNumber", "Biển số đã được sử dụng.");
                    conflict.initCause(sql);
                    throw conflict;
                }
                throw e;
            }
        }
    }
    private static VehicleException error(String code, String field, String message) {
        return new VehicleException(code, field, message);
    }
    public static final class VehicleException extends Exception {
        private final String code;
        private final String field;
        private VehicleException(String code, String field, String message) {
            super(message); this.code = code; this.field = field;
        }
        public String getCode() { return code; }
        public String getField() { return field; }
    }
    @FunctionalInterface interface ConnectionProvider { Connection open() throws SQLException; }
    @FunctionalInterface private interface WriteAction { Vehicle run(Connection c) throws SQLException, VehicleException; }

    // C05.3 must migrate VehiclePanel to authenticated APIs. These methods never touch JDBC.
    @Deprecated public List<Vehicle> list() { throw legacy(); }
    @Deprecated public int create(String plate, VehicleType type, BigDecimal capacity) { throw legacy(); }
    @Deprecated public void update(Vehicle vehicle, VehicleType type) { throw legacy(); }
    @Deprecated public void deleteUnused(int id) {
        throw new UnsupportedOperationException("C05 không hỗ trợ xóa vật lý phương tiện.");
    }
    private static IllegalStateException legacy() {
        return new IllegalStateException("Cần truyền phiên Admin; giao diện phương tiện sẽ được cập nhật tại C05.3.");
    }
}
