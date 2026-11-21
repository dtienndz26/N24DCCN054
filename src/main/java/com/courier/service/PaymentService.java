package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.AdminDAO;
import com.courier.dao.PaymentDAO;
import com.courier.dao.ShipmentDAO;
import com.courier.model.Shipment;
import com.courier.model.enums.PaymentMethodCode;
import com.courier.model.enums.ShipmentStatus;
import com.courier.model.enums.TransactionType;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/** Records branch receipt of the persisted shipment fee. */
public final class PaymentService {
    public static final String VALIDATION_ERROR = "VALIDATION_ERROR";
    public static final String SESSION_INVALID = "SESSION_INVALID";
    public static final String NOT_FOUND = "NOT_FOUND";
    public static final String ALREADY_RECORDED = "ALREADY_RECORDED";
    public static final String OUTCOME_UNKNOWN = "OUTCOME_UNKNOWN";

    private static final List<ShipmentStatus> FEE_STATUSES = List.of(
            ShipmentStatus.DA_LAY_HANG, ShipmentStatus.DANG_GIAO,
            ShipmentStatus.GIAO_THAT_BAI, ShipmentStatus.CHO_HOAN_HANG,
            ShipmentStatus.DA_GIAO, ShipmentStatus.DA_HOAN_HANG);

    private final PaymentDAO payments;
    private final AdminDAO admins;
    private final ShipmentDAO shipments;
    private final ConnectionProvider connections;

    public PaymentService() {
        this(new PaymentDAO(), new AdminDAO(), new ShipmentDAO(), ConnectionFactory::getConnection);
    }

    PaymentService(PaymentDAO payments, AdminDAO admins, ShipmentDAO shipments,
                   ConnectionProvider connections) {
        this.payments = Objects.requireNonNull(payments);
        this.admins = Objects.requireNonNull(admins);
        this.shipments = Objects.requireNonNull(shipments);
        this.connections = Objects.requireNonNull(connections);
    }

    public record FeeReceiptCommand(int shipmentId, PaymentMethodCode methodCode, String referenceCode) { }
    public record FeeReceiptResult(int shipmentId, int paymentId) { }
    public record ShippingFeeRow(int shipmentId, String trackingCode, String senderName,
                                 ShipmentStatus status, BigDecimal shippingFee, Integer paymentId,
                                 PaymentMethodCode method, String referenceCode, LocalDateTime recordedAt) {
        public boolean alreadyRecorded() { return paymentId != null; }
    }

    public List<ShippingFeeRow> listShippingFeeRows(AdminSession session)
            throws SQLException, PaymentException {
        requireSession(session);
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            return payments.listShippingFeeRows(conn).stream()
                    .map(row -> new ShippingFeeRow(row.shipmentId(), row.trackingCode(), row.senderName(),
                            row.status(), row.shippingFee(), row.paymentId(), row.method(),
                            row.referenceCode(), row.recordedAt()))
                    .toList();
        }
    }

    public FeeReceiptResult recordShippingFee(FeeReceiptCommand command, AdminSession session)
            throws SQLException, PaymentException {
        requireSession(session);
        if (command == null || command.shipmentId() <= 0 || command.methodCode() == null) {
            throw error(VALIDATION_ERROR, "Thông tin xác nhận thu phí chưa hợp lệ.");
        }
        PaymentMethod method = methodFor(command.methodCode());
        final String reference;
        try {
            reference = method.validateReference(command.referenceCode());
        } catch (IllegalArgumentException e) {
            throw error(VALIDATION_ERROR, e.getMessage());
        }

        FeeReceiptResult saved = null;
        boolean commitAttempted = false;
        boolean committed = false;
        try (Connection conn = connections.open()) {
            conn.setAutoCommit(false);
            try {
                verifyAdmin(conn, session);
                Shipment shipment = shipments.lockById(conn, command.shipmentId())
                        .orElseThrow(() -> error(NOT_FOUND, "Không tìm thấy vận đơn."));
                if (!FEE_STATUSES.contains(shipment.status())) {
                    throw error(VALIDATION_ERROR, "Trạng thái vận đơn hiện tại chưa cho phép ghi nhận phí.");
                }
                if (shipment.shippingFee() == null || shipment.shippingFee().signum() <= 0) {
                    throw error(VALIDATION_ERROR, "Phí vận chuyển đã chốt phải lớn hơn 0.");
                }
                if (payments.existsByShipmentAndType(conn, command.shipmentId(), TransactionType.SHIPPING_FEE)) {
                    throw error(ALREADY_RECORDED, "Vận đơn này đã được ghi nhận thu phí.");
                }
                int paymentId = payments.insertShippingFee(conn, shipment.shipmentId(), shipment.shippingFee(),
                        method.code(), reference, session.getAdminId());
                saved = new FeeReceiptResult(shipment.shipmentId(), paymentId);
                commitAttempted = true;
                conn.commit();
                committed = true;
                return saved;
            } catch (PaymentException | SQLException | RuntimeException failure) {
                try { conn.rollback(); }
                catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                    throw error(OUTCOME_UNKNOWN, "Không xác định được kết quả lưu. Hãy tải lại trước khi thao tác tiếp.", failure);
                }
                if (isPaymentUniqueConflict(failure)) {
                    throw error(ALREADY_RECORDED, "Vận đơn này đã được ghi nhận thu phí.", failure);
                }
                if (commitAttempted) {
                    throw error(OUTCOME_UNKNOWN, "Không xác định được kết quả lưu. Hãy tải lại trước khi thao tác tiếp.", failure);
                }
                throw failure;
            }
        } catch (SQLException closeFailure) {
            if (committed) return saved;
            throw closeFailure;
        }
    }

    public static boolean canRecordShippingFee(ShippingFeeRow row) {
        return row != null && !row.alreadyRecorded() && FEE_STATUSES.contains(row.status())
                && row.shippingFee() != null && row.shippingFee().signum() > 0;
    }

    private static PaymentMethod methodFor(PaymentMethodCode code) {
        return switch (code) {
            case CASH -> new CashPayment();
            case BANK_TRANSFER -> new BankTransferPayment();
            case E_WALLET -> new EWalletPayment();
        };
    }

    private static boolean isPaymentUniqueConflict(Throwable failure) {
        for (Throwable current = failure; current != null; current = current.getCause()) {
            if (current instanceof SQLException sql
                    && (sql.getErrorCode() == 2601 || sql.getErrorCode() == 2627)) {
                String message = sql.getMessage();
                if (message != null && message.contains("UQ_payments_shipment_type")) return true;
            }
        }
        return false;
    }

    private static void requireSession(AdminSession session) throws PaymentException {
        if (session == null || !session.isValid()) throw error(SESSION_INVALID, "Phiên Admin không hợp lệ.");
    }

    private void verifyAdmin(Connection conn, AdminSession session) throws SQLException, PaymentException {
        if (!session.isValid() || !admins.isActiveById(conn, session.getAdminId())) {
            throw error(SESSION_INVALID, "Phiên Admin không còn hoạt động. Vui lòng đăng nhập lại.");
        }
    }

    private static PaymentException error(String code, String message) {
        return new PaymentException(code, message, null);
    }

    private static PaymentException error(String code, String message, Throwable cause) {
        return new PaymentException(code, message, cause);
    }

    public static final class PaymentException extends Exception {
        private final String code;
        private PaymentException(String code, String message, Throwable cause) {
            super(message, cause);
            this.code = code;
        }
        public String getCode() { return code; }
    }

    @FunctionalInterface interface ConnectionProvider { Connection open() throws SQLException; }
}
