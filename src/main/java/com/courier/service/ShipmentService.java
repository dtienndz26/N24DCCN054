package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.AdminDAO;
import com.courier.dao.AssignmentDAO;
import com.courier.dao.AssignmentDAO.ActiveAssignment;
import com.courier.dao.AssignmentDAO.AssignmentHistoryRow;
import com.courier.dao.CustomerDAO;
import com.courier.dao.PaymentDAO;
import com.courier.dao.ServiceTypeDAO;
import com.courier.dao.ShipmentDAO;
import com.courier.dao.ShipperDAO;
import com.courier.dao.TrackingLogDAO;
import com.courier.dao.VehicleDAO;
import com.courier.factory.ShippingFeeStrategyFactory;
import com.courier.model.Customer;
import com.courier.model.ServiceType;
import com.courier.model.Shipment;
import com.courier.model.ShipmentDetail;
import com.courier.model.ShipmentDetail.AssignmentRow;
import com.courier.model.ShipmentDetail.PaymentRow;
import com.courier.model.ShipmentDetail.PaymentSummary;
import com.courier.model.enums.TransactionType;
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

/** Shipment reads, fee previews and atomic creation with its initial tracking log. */
public final class ShipmentService {
    private static final BigDecimal MAX_SQL_MONEY = new BigDecimal("999999999999");
    public static final String VALIDATION_ERROR = "VALIDATION_ERROR";
    public static final String SESSION_INVALID = "SESSION_INVALID";
    public static final String NOT_FOUND = "NOT_FOUND";
    public static final String SERVICE_INACTIVE = "SERVICE_INACTIVE";
    public static final String SERVICE_CONFIG_INVALID = "SERVICE_CONFIG_INVALID";
    public static final String WEIGHT_EXCEEDED = "WEIGHT_EXCEEDED";
    public static final String PRICE_CHANGED = "PRICE_CHANGED";
    public static final String OUTCOME_UNKNOWN = "OUTCOME_UNKNOWN";
    public static final String STALE_DATA = "STALE_DATA";
    public static final String INVALID_TRANSITION = "INVALID_TRANSITION";

    private final ShipmentDAO shipments = new ShipmentDAO();
    private final ServiceTypeDAO serviceTypes = new ServiceTypeDAO();
    private final AdminDAO admins = new AdminDAO();
    private final CustomerDAO customers = new CustomerDAO();
    private final TrackingService tracking = new TrackingService();
    private final TrackingLogDAO trackingLogs = new TrackingLogDAO();
    private final AssignmentDAO assignments = new AssignmentDAO();
    private final ShipperDAO shippers = new ShipperDAO();
    private final VehicleDAO vehicles = new VehicleDAO();
    private final PaymentDAO payments = new PaymentDAO();
    private final ConnectionProvider connections;

    public ShipmentService() {
        this(ConnectionFactory::getConnection);
    }

    ShipmentService(ConnectionProvider connections) {
        this.connections = Objects.requireNonNull(connections);
    }

    /** Commits one shipment and its initial log together; the preview is never trusted as the final fee. */
    public Shipment create(ShipmentCreateCommand input, BigDecimal expectedPreviewFee,
                           AdminSession session) throws SQLException, ShipmentException {
        requireSession(session);
        ShipmentCreateCommand valid = validateCreate(input);
        if (expectedPreviewFee == null || expectedPreviewFee.signum() <= 0
                || expectedPreviewFee.stripTrailingZeros().scale() > 0
                || expectedPreviewFee.compareTo(MAX_SQL_MONEY) > 0) {
            throw error(VALIDATION_ERROR, "expectedPreviewFee", "Phí dự kiến không hợp lệ. Hãy tính lại phí.");
        }

        Shipment created = null;
        boolean commitAttempted = false;
        boolean committed = false;
        try (Connection conn = connections.open()) {
            conn.setAutoCommit(false);
            try {
                verifyAdmin(conn, session);
                Customer customer = customers.lockById(conn, valid.senderCustomerId())
                        .orElseThrow(() -> error(NOT_FOUND, "senderCustomerId", "Không tìm thấy khách hàng gửi."));
                if (!customer.isActive()) {
                    throw error(VALIDATION_ERROR, "senderCustomerId", "Khách hàng gửi đã ngừng hoạt động.");
                }
                ServiceType rate = serviceTypes.lockRateById(conn, valid.serviceTypeId())
                        .orElseThrow(() -> error(NOT_FOUND, "serviceTypeId", "Không tìm thấy dịch vụ."));
                FeeQuote quote = calculateFee(rate, valid.weightKg());
                if (quote.totalFee().compareTo(expectedPreviewFee) != 0) {
                    throw new ShipmentException(PRICE_CHANGED, "expectedPreviewFee",
                            "Bảng giá đã thay đổi. Vui lòng xác nhận phí mới.", quote, null);
                }
                created = shipments.insert(conn, valid.senderCustomerId(), valid.recipientName(),
                        valid.recipientPhone(), valid.pickupAddress(), valid.deliveryAddress(),
                        valid.goodsDescription(), valid.weightKg(), valid.serviceTypeId(),
                        quote.totalFee(), valid.codAmount(), valid.notes());
                tracking.appendInitialLog(conn, created.shipmentId(), session.getAdminId(), valid.notes());
                commitAttempted = true;
                conn.commit();
                committed = true;
                return created;
            } catch (SQLException | ShipmentException | RuntimeException failure) {
                if (!committed) {
                    try {
                        conn.rollback();
                    } catch (SQLException rollbackFailure) {
                        failure.addSuppressed(rollbackFailure);
                        throw new ShipmentException(OUTCOME_UNKNOWN, null,
                                "Không xác định được kết quả giao dịch. Hãy kiểm tra dữ liệu trước khi thử lại.",
                                null, failure);
                    }
                }
                if (commitAttempted) {
                    throw new ShipmentException(OUTCOME_UNKNOWN, null,
                            "Không xác định được kết quả lưu. Hãy kiểm tra danh sách vận đơn trước khi thử lại.",
                            null, failure);
                }
                throw failure;
            }
        } catch (SQLException closeFailure) {
            // A failed close after a confirmed commit cannot turn a stored shipment into a failed save.
            if (committed) return created;
            throw closeFailure;
        }
    }

    private static ShipmentCreateCommand validateCreate(ShipmentCreateCommand input)
            throws ShipmentException {
        if (input == null) throw error(VALIDATION_ERROR, null, "Thiếu dữ liệu vận đơn.");
        if (input.senderCustomerId() <= 0) throw error(VALIDATION_ERROR, "senderCustomerId", "Chọn khách hàng gửi.");
        if (input.serviceTypeId() <= 0) throw error(VALIDATION_ERROR, "serviceTypeId", "Chọn dịch vụ.");
        String name = required(input.recipientName(), 100, "recipientName");
        String phone = required(input.recipientPhone(), 20, "recipientPhone");
        if (!phone.matches("(?:0[0-9]{9}|\\+84[0-9]{9})")) {
            throw error(VALIDATION_ERROR, "recipientPhone", "Số điện thoại người nhận không hợp lệ.");
        }
        String pickup = required(input.pickupAddress(), 255, "pickupAddress");
        String delivery = required(input.deliveryAddress(), 255, "deliveryAddress");
        String goods = required(input.goodsDescription(), 255, "goodsDescription");
        validateWeight(input.weightKg());
        BigDecimal cod = input.codAmount();
        if (cod == null || cod.signum() < 0 || cod.stripTrailingZeros().scale() > 0
                || cod.compareTo(MAX_SQL_MONEY) > 0) {
            throw error(VALIDATION_ERROR, "codAmount", "COD phải là số nguyên không âm, tối đa 12 chữ số.");
        }
        String note = trim(input.notes());
        if (note.length() > 500) throw error(VALIDATION_ERROR, "notes", "Ghi chú không quá 500 ký tự.");
        return new ShipmentCreateCommand(input.senderCustomerId(), name, phone, pickup, delivery,
                goods, input.weightKg(), input.serviceTypeId(), cod, note.isEmpty() ? null : note);
    }

    private static String required(String value, int max, String field) throws ShipmentException {
        String clean = trim(value);
        if (clean.isEmpty() || clean.length() > max) {
            throw error(VALIDATION_ERROR, field, "Trường bắt buộc không được rỗng hoặc vượt giới hạn ký tự.");
        }
        return clean;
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

    /** Reads all S05 detail data on one caller-owned connection. */
    public Optional<ShipmentDetail> getDetail(int shipmentId, AdminSession session)
            throws SQLException, ShipmentException {
        requireSession(session);
        if (shipmentId <= 0) throw error(VALIDATION_ERROR, "shipmentId", "Mã vận đơn không hợp lệ.");
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            Optional<Shipment> found = shipments.findById(conn, shipmentId);
            if (found.isEmpty()) return Optional.empty();
            Shipment shipment = found.get();
            Customer sender = customers.findById(conn, shipment.senderCustomerId())
                    .orElseThrow(() -> error(NOT_FOUND, "senderCustomerId", "Không tìm thấy người gửi."));
            ServiceType rate = serviceTypes.findById(conn, shipment.serviceTypeId())
                    .orElseThrow(() -> error(NOT_FOUND, "serviceTypeId", "Không tìm thấy dịch vụ."));
            List<AssignmentRow> assignmentHistory = assignmentRows(
                    assignments.findHistoryByShipmentId(conn, shipmentId));
            List<PaymentRow> history = payments.findByShipmentId(conn, shipmentId);
            return Optional.of(new ShipmentDetail(shipment, sender, rate,
                    assignmentHistory, trackingLogs.findByShipmentId(conn, shipmentId), history,
                    paymentSummary(shipment, history)));
        }
    }

    /** Updates only editable fields; the original row is the snapshot shown in the form. */
    public Shipment update(int shipmentId, ShipmentUpdateCommand input, Shipment expectedOriginal,
                           BigDecimal expectedPreviewFee, AdminSession session)
            throws SQLException, ShipmentException {
        requireSession(session);
        if (expectedOriginal == null || input == null || shipmentId <= 0
                || expectedOriginal.shipmentId() != shipmentId) {
            throw error(VALIDATION_ERROR, null, "Thiếu dữ liệu gốc của vận đơn.");
        }
        if (expectedOriginal.status() != ShipmentStatus.CHO_PHAN_CONG) {
            throw error(INVALID_TRANSITION, null, "Chỉ sửa vận đơn đang chờ phân công.");
        }
        ShipmentCreateCommand valid = validateCreate(new ShipmentCreateCommand(
                expectedOriginal.senderCustomerId(), input.recipientName(), input.recipientPhone(),
                input.pickupAddress(), input.deliveryAddress(), input.goodsDescription(),
                input.weightKg(), input.serviceTypeId(), input.codAmount(), input.notes()));
        boolean reprice = expectedOriginal.serviceTypeId() != valid.serviceTypeId()
                || expectedOriginal.weightKg().compareTo(valid.weightKg()) != 0;
        if (reprice && (expectedPreviewFee == null || expectedPreviewFee.signum() <= 0
                || expectedPreviewFee.stripTrailingZeros().scale() > 0
                || expectedPreviewFee.compareTo(MAX_SQL_MONEY) > 0)) {
            throw error(VALIDATION_ERROR, "expectedPreviewFee", "Phí dự kiến không hợp lệ.");
        }
        return write(conn -> {
            verifyAdmin(conn, session);
            ServiceType rate = reprice ? serviceTypes.lockRateById(conn, valid.serviceTypeId())
                    .orElseThrow(() -> error(NOT_FOUND, "serviceTypeId", "Không tìm thấy dịch vụ.")) : null;
            Shipment current = shipments.lockById(conn, shipmentId)
                    .orElseThrow(() -> error(NOT_FOUND, null, "Không tìm thấy vận đơn."));
            if (!current.equals(expectedOriginal)) throw error(STALE_DATA, null, "Vận đơn đã thay đổi. Hãy tải lại.");
            if (current.status() != ShipmentStatus.CHO_PHAN_CONG
                    || assignments.findActiveByShipmentId(conn, shipmentId).isPresent()) {
                throw error(INVALID_TRANSITION, null, "Vận đơn đã được phân công hoặc không còn được sửa.");
            }
            BigDecimal fee = current.shippingFee();
            if (reprice) {
                FeeQuote quote = calculateFee(rate, valid.weightKg());
                if (quote.totalFee().compareTo(expectedPreviewFee) != 0) {
                    throw new ShipmentException(PRICE_CHANGED, "expectedPreviewFee",
                            "Bảng giá đã thay đổi. Vui lòng xác nhận phí mới.", quote, null);
                }
                fee = quote.totalFee();
            }
            Shipment updated = new Shipment(current.shipmentId(), current.trackingCode(),
                    current.senderCustomerId(), valid.recipientName(), valid.recipientPhone(),
                    valid.pickupAddress(), valid.deliveryAddress(), valid.goodsDescription(),
                    valid.weightKg(), valid.serviceTypeId(), fee, valid.codAmount(),
                    current.status(), valid.notes(), current.createdAt());
            if (shipments.updateEditableFields(conn, updated) != 1) {
                throw error(STALE_DATA, null, "Vận đơn đã thay đổi. Hãy tải lại.");
            }
            return updated;
        });
    }

    /** Cancels a waiting or assigned shipment without deleting its history. */
    public Shipment cancel(CancelCommand input, AdminSession session) throws SQLException, ShipmentException {
        requireSession(session);
        if (input == null || input.shipmentId() <= 0 || input.expectedLastTrackingId() <= 0) {
            throw error(VALIDATION_ERROR, null, "Thiếu dữ liệu xác nhận hủy.");
        }
        if (input.expectedStatus() != ShipmentStatus.CHO_PHAN_CONG
                && input.expectedStatus() != ShipmentStatus.DA_PHAN_CONG) {
            throw error(INVALID_TRANSITION, null, "Trạng thái vận đơn không cho phép hủy.");
        }
        String reason = trim(input.reason());
        if (reason.isEmpty() || reason.length() > 500) {
            throw error(VALIDATION_ERROR, "reason", "Nhập lý do hủy không quá 500 ký tự.");
        }
        ActiveAssignment discovered = null;
        if (input.expectedStatus() == ShipmentStatus.DA_PHAN_CONG) {
            try (Connection conn = connections.open()) {
                verifyAdmin(conn, session);
                discovered = assignments.findActiveByShipmentId(conn, input.shipmentId())
                        .orElseThrow(() -> error(STALE_DATA, null, "Phân công đã thay đổi. Hãy tải lại."));
            }
            if (!Objects.equals(input.expectedAssignmentId(), discovered.assignmentId())) {
                throw error(STALE_DATA, null, "Phân công đã thay đổi. Hãy tải lại.");
            }
        } else if (input.expectedAssignmentId() != null) {
            throw error(STALE_DATA, null, "Phân công đã thay đổi. Hãy tải lại.");
        }
        ActiveAssignment expected = discovered;
        return write(conn -> {
            verifyAdmin(conn, session);
            if (expected != null) {
                Integer currentVehicleId = shippers.lockVehicleIdById(conn, expected.shipperId())
                        .orElseThrow(() -> error(STALE_DATA, null, "Shipper đã thay đổi. Hãy tải lại."));
                if (!Objects.equals(currentVehicleId, expected.vehicleId())
                        || vehicles.lockById(conn, expected.vehicleId()) == null) {
                    throw error(STALE_DATA, null, "Phương tiện đã thay đổi. Hãy tải lại.");
                }
            }
            Shipment current = shipments.lockById(conn, input.shipmentId())
                    .orElseThrow(() -> error(NOT_FOUND, null, "Không tìm thấy vận đơn."));
            if (current.status() != input.expectedStatus()) {
                throw error(STALE_DATA, null, "Trạng thái vận đơn đã thay đổi. Hãy tải lại.");
            }
            ActiveAssignment active = assignments.lockActiveByShipmentId(conn, input.shipmentId()).orElse(null);
            if (expected == null ? active != null : !expected.equals(active)) {
                throw error(STALE_DATA, null, "Phân công đã thay đổi. Hãy tải lại.");
            }
            if (trackingLogs.latestId(conn, input.shipmentId()) != input.expectedLastTrackingId()) {
                throw error(STALE_DATA, null, "Lịch sử vận đơn đã thay đổi. Hãy tải lại.");
            }
            if (active != null && assignments.closeCanceled(conn, active.assignmentId()) != 1) {
                throw error(STALE_DATA, null, "Phân công đã thay đổi. Hãy tải lại.");
            }
            if (shipments.updateStatusIfExpected(conn, input.shipmentId(), current.status(),
                    ShipmentStatus.DA_HUY) != 1) {
                throw error(STALE_DATA, null, "Trạng thái vận đơn đã thay đổi. Hãy tải lại.");
            }
            tracking.appendCancellationLog(conn, input.shipmentId(), current.status(),
                    session.getAdminId(), reason);
            return new Shipment(current.shipmentId(), current.trackingCode(), current.senderCustomerId(),
                    current.recipientName(), current.recipientPhone(), current.pickupAddress(),
                    current.deliveryAddress(), current.goodsDescription(), current.weightKg(),
                    current.serviceTypeId(), current.shippingFee(), current.codAmount(),
                    ShipmentStatus.DA_HUY, current.notes(), current.createdAt());
        });
    }

    private Shipment write(WriteAction action) throws SQLException, ShipmentException {
        Shipment saved = null;
        boolean commitAttempted = false;
        boolean committed = false;
        try (Connection conn = connections.open()) {
            conn.setAutoCommit(false);
            try {
                saved = action.apply(conn);
                commitAttempted = true;
                conn.commit();
                committed = true;
                return saved;
            } catch (SQLException | ShipmentException | RuntimeException failure) {
                try { conn.rollback(); }
                catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                    throw new ShipmentException(OUTCOME_UNKNOWN, null,
                            "Không xác định được kết quả giao dịch. Hãy kiểm tra dữ liệu trước khi thử lại.",
                            null, failure);
                }
                if (commitAttempted) throw new ShipmentException(OUTCOME_UNKNOWN, null,
                        "Không xác định được kết quả lưu. Hãy kiểm tra dữ liệu trước khi thử lại.",
                        null, failure);
                throw failure;
            }
        } catch (SQLException closeFailure) {
            if (committed) return saved;
            throw closeFailure;
        }
    }

    @FunctionalInterface
    private interface WriteAction {
        Shipment apply(Connection conn) throws SQLException, ShipmentException;
    }

    static List<AssignmentRow> assignmentRows(List<AssignmentHistoryRow> history) {
        return history.stream().map(row -> new AssignmentRow(row.assignmentId(), row.shipperId(),
                row.shipperName(), row.vehicleId(), row.plateNumber(), row.assignedAt(),
                row.endedAt(), row.status(), row.endReason())).toList();
    }

    private static PaymentSummary paymentSummary(Shipment shipment, List<PaymentRow> history) {
        BigDecimal feePaid = BigDecimal.ZERO;
        BigDecimal codCollected = BigDecimal.ZERO;
        BigDecimal codRemitted = BigDecimal.ZERO;
        for (PaymentRow payment : history) {
            if (payment.type() == TransactionType.SHIPPING_FEE) feePaid = feePaid.add(payment.amount());
            else if (payment.type() == TransactionType.COD_COLLECTED)
                codCollected = codCollected.add(payment.amount());
            else if (payment.type() == TransactionType.COD_REMITTED)
                codRemitted = codRemitted.add(payment.amount());
        }
        return new PaymentSummary(shipment.shippingFee(), feePaid, shipment.codAmount(),
                codCollected, codRemitted, codCollected.subtract(codRemitted).max(BigDecimal.ZERO));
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
        private final FeeQuote newQuote;

        private ShipmentException(String code, String field, String message) {
            this(code, field, message, null, null);
        }

        private ShipmentException(String code, String field, String message, FeeQuote newQuote, Throwable cause) {
            super(message, cause);
            this.code = code;
            this.field = field;
            this.newQuote = newQuote;
        }

        public String getCode() { return code; }
        public String getField() { return field; }
        public FeeQuote getNewQuote() { return newQuote; }
    }

    @FunctionalInterface
    interface ConnectionProvider {
        Connection open() throws SQLException;
    }
}
