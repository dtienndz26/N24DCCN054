package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.AdminDAO;
import com.courier.dao.ServiceTypeDAO;
import com.courier.dao.ShipmentDAO;
import com.courier.model.ServiceType;
import com.courier.model.Shipment;
import com.courier.model.enums.ShipmentStatus;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/** S01 read operations. Creation remains unavailable until S02 pricing and S04 tracking. */
public final class ShipmentService {
    public static final String VALIDATION_ERROR = "VALIDATION_ERROR";
    public static final String SESSION_INVALID = "SESSION_INVALID";

    private final ShipmentDAO shipments = new ShipmentDAO();
    private final ServiceTypeDAO serviceTypes = new ServiceTypeDAO();
    private final AdminDAO admins = new AdminDAO();
    private final ConnectionProvider connections;

    public ShipmentService() {
        this(ConnectionFactory::getConnection);
    }

    ShipmentService(ConnectionProvider connections) {
        this.connections = Objects.requireNonNull(connections);
    }

    /** Null filter lists all; tracking code and ID are exact, recipient is a substring. */
    public List<Shipment> search(ShipmentFilter filter, AdminSession session)
            throws SQLException, ShipmentException {
        requireSession(session);
        ShipmentFilter valid = normalize(filter);
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            return shipments.search(conn, valid.shipmentId(), valid.trackingCode(),
                    valid.recipientName(), valid.status(), valid.fromDate(), valid.toDate());
        }
    }

    public Optional<Shipment> getById(int shipmentId, AdminSession session)
            throws SQLException, ShipmentException {
        requireSession(session);
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            return shipmentId <= 0 ? Optional.empty() : shipments.findById(conn, shipmentId);
        }
    }

    public List<ServiceType> listAvailableServices(AdminSession session)
            throws SQLException, ShipmentException {
        requireSession(session);
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            return serviceTypes.listAvailable(conn);
        }
    }

    private void verifyAdmin(Connection conn, AdminSession session) throws SQLException, ShipmentException {
        if (!session.isValid() || !admins.isActiveById(conn, session.getAdminId())) {
            throw error(SESSION_INVALID, null, "Phiên Admin không còn hợp lệ.");
        }
    }

    private static void requireSession(AdminSession session) throws ShipmentException {
        if (session == null || !session.isValid()) {
            throw error(SESSION_INVALID, null, "Phiên Admin không hợp lệ.");
        }
    }

    private static ShipmentFilter normalize(ShipmentFilter filter) throws ShipmentException {
        if (filter == null) return new ShipmentFilter(null, null, null, null, null, null);
        Integer id = filter.shipmentId();
        if (id != null && id <= 0) {
            throw error(VALIDATION_ERROR, "shipmentId", "Mã ID vận đơn phải lớn hơn 0.");
        }
        String code = trim(filter.trackingCode()).toUpperCase(Locale.ROOT);
        if (!code.isEmpty() && !code.matches("VD[1-9][0-9]{0,9}")) {
            throw error(VALIDATION_ERROR, "trackingCode", "Mã vận đơn cần có dạng VD và ID dương.");
        }
        String recipient = trim(filter.recipientName());
        if (recipient.length() > 100) {
            throw error(VALIDATION_ERROR, "recipientName", "Tên người nhận tìm kiếm không quá 100 ký tự.");
        }
        LocalDate from = filter.fromDate();
        LocalDate to = filter.toDate();
        if ((from != null && (from.getYear() < 1 || from.getYear() > 9999))
                || (to != null && (to.getYear() < 1 || to.getYear() > 9999))
                || (from != null && to != null && from.isAfter(to))) {
            throw error(VALIDATION_ERROR, "dateRange", "Khoảng ngày tạo không hợp lệ.");
        }
        return new ShipmentFilter(id, code.isEmpty() ? null : code,
                recipient.isEmpty() ? null : recipient, filter.status(), from, to);
    }

    private static String trim(String text) {
        return text == null ? "" : text.trim();
    }

    private static ShipmentException error(String code, String field, String message) {
        return new ShipmentException(code, field, message);
    }

    public record ShipmentFilter(Integer shipmentId, String trackingCode, String recipientName,
                                 ShipmentStatus status, LocalDate fromDate, LocalDate toDate) { }

    public static final class ShipmentException extends Exception {
        private final String code;
        private final String field;

        private ShipmentException(String code, String field, String message) {
            super(message);
            this.code = code;
            this.field = field;
        }

        public String getCode() { return code; }
        public String getField() { return field; }
    }

    @FunctionalInterface
    interface ConnectionProvider {
        Connection open() throws SQLException;
    }
}
