package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.AdminDAO;
import com.courier.dao.ServiceTypeDAO;
import com.courier.dao.ShipmentDAO;
import com.courier.factory.ShippingFeeStrategyFactory;
import com.courier.model.ServiceType;
import com.courier.model.Shipment;
import com.courier.model.enums.ServiceCode;
import com.courier.model.enums.ShipmentStatus;
import com.courier.strategy.ShippingFeeStrategy;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/** Shipment reads and S02 fee previews. Creation remains unavailable until S04 tracking. */
public final class ShipmentService {
    public static final String VALIDATION_ERROR = "VALIDATION_ERROR";
    public static final String SESSION_INVALID = "SESSION_INVALID";
    public static final String NOT_FOUND = "NOT_FOUND";
    public static final String SERVICE_INACTIVE = "SERVICE_INACTIVE";
    public static final String SERVICE_CONFIG_INVALID = "SERVICE_CONFIG_INVALID";
    public static final String WEIGHT_EXCEEDED = "WEIGHT_EXCEEDED";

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

    /** S03 list display also needs names of services since deactivated. */
    public List<ServiceType> listAllServices(AdminSession session)
            throws SQLException, ShipmentException {
        requireSession(session);
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            return serviceTypes.listAll(conn);
        }
    }

    /** Preview only. S04 must re-read the rate and recalculate inside its write transaction. */
    public FeeQuote quoteFee(BigDecimal weightKg, int serviceTypeId, AdminSession session)
            throws SQLException, ShipmentException {
        requireSession(session);
        validateWeight(weightKg);
        if (serviceTypeId <= 0) {
            throw error(VALIDATION_ERROR, "serviceTypeId", "Dịch vụ không hợp lệ.");
        }
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            ServiceType rate = serviceTypes.findById(conn, serviceTypeId)
                    .orElseThrow(() -> error(NOT_FOUND, "serviceTypeId", "Không tìm thấy dịch vụ."));
            return calculateFee(rate, weightKg);
        }
    }

    static FeeQuote calculateFee(ServiceType rate, BigDecimal weightKg)
            throws ShipmentException {
        validateWeight(weightKg);
        if (!rate.active()) {
            throw error(SERVICE_INACTIVE, "serviceTypeId", "Dịch vụ đã ngừng hoạt động.");
        }
        if (rate.serviceCode() == null || rate.baseFee() == null || rate.baseFee().signum() <= 0
                || rate.extraKgFee() == null || rate.extraKgFee().signum() < 0
                || rate.surchargeAmount() == null || rate.surchargeAmount().signum() < 0
                || rate.maxWeightKg() == null || rate.maxWeightKg().signum() <= 0
                || (rate.serviceCode() == ServiceCode.EXPRESS
                    && (rate.surchargeThresholdKg() == null
                        || rate.surchargeThresholdKg().signum() <= 0))) {
            throw error(SERVICE_CONFIG_INVALID, "serviceTypeId", "Bảng giá dịch vụ không hợp lệ.");
        }
        if (weightKg.compareTo(rate.maxWeightKg()) > 0) {
            throw error(WEIGHT_EXCEEDED, "weightKg", "Trọng lượng vượt giới hạn dịch vụ.");
        }
        try {
            ShippingFeeStrategy strategy = ShippingFeeStrategyFactory.forCode(rate.serviceCode());
            int units = ShippingFeeStrategy.extraUnits(weightKg);
            BigDecimal total = strategy.calculateFee(weightKg, rate);
            BigDecimal basic = rate.baseFee().add(rate.extraKgFee().multiply(BigDecimal.valueOf(units)));
            return new FeeQuote(rate.serviceTypeId(), rate.serviceCode(), weightKg, units,
                    total.subtract(basic), total);
        } catch (IllegalArgumentException e) {
            throw error(SERVICE_CONFIG_INVALID, "serviceTypeId", "Bảng giá dịch vụ không hợp lệ.");
        }
    }

    private static void validateWeight(BigDecimal weightKg) throws ShipmentException {
        if (weightKg == null || weightKg.signum() <= 0
                || weightKg.stripTrailingZeros().scale() > 2) {
            throw error(VALIDATION_ERROR, "weightKg", "Trọng lượng phải dương và có tối đa 2 chữ số thập phân.");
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

    /** A read-only preview; the stored shipment fee is determined again by S04. */
    public record FeeQuote(int serviceTypeId, ServiceCode serviceCode, BigDecimal weightKg,
                           int extraUnits, BigDecimal surchargeApplied, BigDecimal totalFee) { }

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
