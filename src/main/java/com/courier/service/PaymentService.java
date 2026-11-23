package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.AdminDAO;
import com.courier.dao.AssignmentDAO;
import com.courier.dao.PaymentDAO;
import com.courier.dao.ShipmentDAO;
import com.courier.model.Shipment;
import com.courier.model.enums.PaymentMethodCode;
import com.courier.model.enums.ShipmentStatus;
import com.courier.model.enums.TransactionType;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/** Records branch receipt of the persisted shipment fee. */
public final class PaymentService {
    public static final String VALIDATION_ERROR = "VALIDATION_ERROR";
    public static final String SESSION_INVALID = "SESSION_INVALID";
    public static final String NOT_FOUND = "NOT_FOUND";
    public static final String ALREADY_RECORDED = "ALREADY_RECORDED";
    public static final String STALE_DATA = "STALE_DATA";
    public static final String CONFLICT = "CONFLICT";
    public static final String OUTCOME_UNKNOWN = "OUTCOME_UNKNOWN";

    private static final List<ShipmentStatus> FEE_STATUSES = List.of(
            ShipmentStatus.DA_LAY_HANG, ShipmentStatus.DANG_GIAO,
            ShipmentStatus.GIAO_THAT_BAI, ShipmentStatus.CHO_HOAN_HANG,
            ShipmentStatus.DA_GIAO, ShipmentStatus.DA_HOAN_HANG);

    private final PaymentDAO payments;
    private final AdminDAO admins;
    private final AssignmentDAO assignments;
    private final ShipmentDAO shipments;
    private final ConnectionProvider connections;

    public PaymentService() {
        this(new PaymentDAO(), new AdminDAO(), new AssignmentDAO(), new ShipmentDAO(),
                ConnectionFactory::getConnection);
    }

    PaymentService(PaymentDAO payments, AdminDAO admins, ShipmentDAO shipments,
                   ConnectionProvider connections) {
        this(payments, admins, new AssignmentDAO(), shipments, connections);
    }

    PaymentService(PaymentDAO payments, AdminDAO admins, AssignmentDAO assignments,
                   ShipmentDAO shipments, ConnectionProvider connections) {
        this.payments = Objects.requireNonNull(payments);
        this.admins = Objects.requireNonNull(admins);
        this.assignments = Objects.requireNonNull(assignments);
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
    public record CodCollectionCommand(int shipmentId, int expectedDeliveredAssignmentId,
                                       PaymentMethodCode methodCode, String referenceCode) { }
    public record CodCollectionResult(int shipmentId, int assignmentId, int paymentId) { }
    public record CodRow(int shipmentId, String trackingCode, ShipmentStatus status,
                         BigDecimal codAmount, int deliveredAssignmentCount,
                         Integer deliveredAssignmentId, String deliveredShipperName,
                         Integer paymentId, PaymentMethodCode method,
                         String referenceCode, LocalDateTime recordedAt) {
        public boolean alreadyCollected() { return paymentId != null; }
    }

    public record RemittanceItem(int shipmentId, int expectedCollectedPaymentId) { }
    public record CodRemittanceBatchCommand(int shipperId, List<RemittanceItem> items,
                                            PaymentMethodCode methodCode, String referenceCode) { }
    public record RemittanceReceipt(int paymentId, int shipmentId, LocalDateTime recordedAt) { }
    public record BatchReceiptView(int shipperId, PaymentMethodCode method,
                                   BigDecimal total, List<RemittanceReceipt> receipts) { }
    public record PendingRemittanceRow(int shipmentId, String trackingCode, int collectedPaymentId,
                                       int assignmentId, int shipperId, String shipperName,
                                       BigDecimal amount, LocalDateTime collectedAt) { }
    public enum RemittanceOutcome { APPLIED, NOT_APPLIED }

    public record CodReconciliationFilter(Integer shipperId, LocalDate fromRecordedDate,
                                          LocalDate toRecordedDate) { }
    public record CodReconciliationRow(int shipmentId, String trackingCode, int collectedPaymentId,
                                       int assignmentId, int shipperId, String shipperName,
                                       LocalDateTime collectionRecordedAt, BigDecimal collectedAmount,
                                       Integer remittedPaymentId, LocalDateTime remittanceRecordedAt,
                                       BigDecimal remittedAmount, BigDecimal pendingAmount) { }
    public record MissingCodRow(int shipmentId, String trackingCode, int assignmentId,
                                int shipperId, String shipperName, LocalDateTime deliveredAt,
                                BigDecimal codAmount) { }
    public record CodReconciliationView(CodReconciliationFilter filter,
                                        List<CodReconciliationRow> rows, List<MissingCodRow> missingCodRows,
                                        List<PaymentDAO.ShipperOption> shippers,
                                        BigDecimal totalCollected, BigDecimal totalRemitted,
                                        BigDecimal totalPending, LocalDateTime loadedAt) { }

    /** Read-only report: the collection date defines the period, regardless of remittance date. */
    public CodReconciliationView getCodReconciliation(CodReconciliationFilter filter, AdminSession session)
            throws SQLException, PaymentException {
        requireSession(session);
        if (filter == null || filter.fromRecordedDate() == null || filter.toRecordedDate() == null
                || filter.shipperId() != null && filter.shipperId() <= 0
                || filter.fromRecordedDate().isAfter(filter.toRecordedDate())
                || filter.toRecordedDate().equals(LocalDate.MAX)) {
            throw error(VALIDATION_ERROR, "Bộ lọc shipper hoặc khoảng ngày thu COD không hợp lệ.");
        }
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            List<PaymentDAO.CodReconciliationRow> stored = payments.findCodReconciliationRows(conn,
                    filter.shipperId(), filter.fromRecordedDate().atStartOfDay(),
                    filter.toRecordedDate().plusDays(1).atStartOfDay());
            List<CodReconciliationRow> rows = new ArrayList<>(stored.size());
            HashSet<Integer> seenShipments = new HashSet<>();
            BigDecimal collectedTotal = BigDecimal.ZERO;
            BigDecimal remittedTotal = BigDecimal.ZERO;
            for (PaymentDAO.CodReconciliationRow row : stored) {
                if (!seenShipments.add(row.shipmentId()) || row.collectedPaymentId() <= 0
                        || row.assignmentId() <= 0 || row.shipperId() <= 0
                        || !"DA_GIAO".equals(row.shipmentStatus())
                        || !"COMPLETED".equals(row.assignmentStatus())
                        || !"DELIVERED".equals(row.endReason())
                        || row.collectedAmount() == null || row.collectedAmount().signum() <= 0
                        || row.shipmentCodAmount() == null
                        || row.collectedAmount().compareTo(row.shipmentCodAmount()) != 0
                        || row.collectedAt() == null) {
                    throw error(CONFLICT, "Dữ liệu COD đã thu không nhất quán; cần kiểm tra payment và assignment.");
                }
                BigDecimal remitted = BigDecimal.ZERO;
                if (row.remittedPaymentId() != null) {
                    if (row.remittedPaymentId() <= 0 || !Objects.equals(row.remittedAssignmentId(), row.assignmentId())
                            || row.remittedAmount() == null || row.remittedAt() == null
                            || row.remittedAt().isBefore(row.collectedAt())
                            || row.remittedAmount().compareTo(row.collectedAmount()) != 0) {
                        throw error(CONFLICT, "Khoản COD đã nộp không khớp khoản đã thu; cần kiểm tra dữ liệu.");
                    }
                    remitted = row.remittedAmount();
                } else if (row.remittedAssignmentId() != null || row.remittedAmount() != null
                        || row.remittedAt() != null) {
                    throw error(CONFLICT, "Dữ liệu COD đã nộp không nhất quán.");
                }
                collectedTotal = collectedTotal.add(row.collectedAmount());
                remittedTotal = remittedTotal.add(remitted);
                rows.add(new CodReconciliationRow(row.shipmentId(), row.trackingCode(), row.collectedPaymentId(),
                        row.assignmentId(), row.shipperId(), row.shipperName(), row.collectedAt(),
                        row.collectedAmount(), row.remittedPaymentId(), row.remittedAt(), remitted,
                        row.collectedAmount().subtract(remitted)));
            }
            List<MissingCodRow> missing = new ArrayList<>();
            HashSet<Integer> seenMissing = new HashSet<>();
            for (PaymentDAO.MissingCodRow row : payments.findMissingCodRows(conn, filter.shipperId())) {
                if (!seenMissing.add(row.shipmentId()) || seenShipments.contains(row.shipmentId())) {
                    throw error(CONFLICT, "Vận đơn thiếu thu COD có lịch sử giao không nhất quán.");
                }
                missing.add(new MissingCodRow(row.shipmentId(), row.trackingCode(), row.assignmentId(),
                        row.shipperId(), row.shipperName(), row.deliveredAt(), row.codAmount()));
            }
            return new CodReconciliationView(filter, List.copyOf(rows), List.copyOf(missing),
                    payments.listReconciliationShippers(conn), collectedTotal, remittedTotal,
                    collectedTotal.subtract(remittedTotal), LocalDateTime.now());
        }
    }

    /** Read-only reconciliation after an uncertain commit; never repeats the write. */
    public RemittanceOutcome reconcileCodRemittance(List<RemittanceItem> items, AdminSession session)
            throws SQLException, PaymentException {
        requireSession(session);
        if (items == null || items.isEmpty()) throw error(VALIDATION_ERROR, "Không có vận đơn để đối chiếu.");
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            int applied = 0;
            HashSet<Integer> seen = new HashSet<>();
            for (RemittanceItem item : items) {
                if (item == null || item.shipmentId() <= 0 || item.expectedCollectedPaymentId() <= 0
                        || !seen.add(item.shipmentId())) throw error(VALIDATION_ERROR, "Danh sách đối chiếu không hợp lệ.");
                PaymentDAO.StoredCodPayment collected = payments.findCodPayment(conn, item.shipmentId(), TransactionType.COD_COLLECTED)
                        .orElseThrow(() -> error(CONFLICT, "Không tìm thấy khoản COD đã thu để đối chiếu."));
                if (collected.paymentId() != item.expectedCollectedPaymentId()) {
                    throw error(STALE_DATA, "Khoản thu COD đã thay đổi; cần kiểm tra thủ công.");
                }
                var remitted = payments.findCodPayment(conn, item.shipmentId(), TransactionType.COD_REMITTED);
                if (remitted.isPresent()) {
                    PaymentDAO.StoredCodPayment row = remitted.get();
                    if (row.assignmentId() != collected.assignmentId()
                            || row.amount().compareTo(collected.amount()) != 0) {
                        throw error(CONFLICT, "Khoản nộp COD không khớp lần thu; cần kiểm tra thủ công.");
                    }
                    applied++;
                }
            }
            if (applied == items.size()) return RemittanceOutcome.APPLIED;
            if (applied == 0) return RemittanceOutcome.NOT_APPLIED;
            throw error(CONFLICT, "Kết quả lô nộp COD không nhất quán; cần kiểm tra thủ công.");
        }
    }

    public List<PendingRemittanceRow> listCodPendingRemittance(Integer shipperId, AdminSession session)
            throws SQLException, PaymentException {
        requireSession(session);
        if (shipperId != null && shipperId <= 0) throw error(VALIDATION_ERROR, "Shipper không hợp lệ.");
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            return payments.listPendingRemittance(conn, shipperId).stream()
                    .map(row -> new PendingRemittanceRow(row.shipmentId(), row.trackingCode(),
                            row.collectedPaymentId(), row.assignmentId(), row.shipperId(),
                            row.shipperName(), row.amount(), row.collectedAt()))
                    .toList();
        }
    }

    public BatchReceiptView recordCodRemittanceBatch(CodRemittanceBatchCommand command,
                                                      AdminSession session)
            throws SQLException, PaymentException {
        requireSession(session);
        if (command == null || command.shipperId() <= 0 || command.methodCode() == null
                || command.items() == null || command.items().isEmpty()) {
            throw error(VALIDATION_ERROR, "Chọn ít nhất một vận đơn và một shipper hợp lệ.");
        }
        List<RemittanceItem> items = new ArrayList<>(command.items());
        HashSet<Integer> seen = new HashSet<>();
        for (RemittanceItem item : items) {
            if (item == null || item.shipmentId() <= 0 || item.expectedCollectedPaymentId() <= 0
                    || !seen.add(item.shipmentId())) {
                throw error(VALIDATION_ERROR, "Danh sách vận đơn nộp COD không hợp lệ hoặc bị trùng.");
            }
        }
        items.sort(Comparator.comparingInt(RemittanceItem::shipmentId));
        final PaymentMethod method = methodFor(command.methodCode());
        final String reference;
        try {
            reference = method.validateReference(command.referenceCode());
        } catch (IllegalArgumentException e) {
            throw error(VALIDATION_ERROR, e.getMessage());
        }

        BatchReceiptView saved = null;
        boolean commitAttempted = false;
        boolean committed = false;
        try (Connection conn = connections.open()) {
            conn.setAutoCommit(false);
            try {
                verifyAdmin(conn, session);
                // Acquire every shipment lock before any payment read or INSERT.
                List<Shipment> locked = new ArrayList<>(items.size());
                for (RemittanceItem item : items) {
                    locked.add(shipments.lockById(conn, item.shipmentId())
                            .orElseThrow(() -> error(NOT_FOUND, "Không tìm thấy vận đơn.")));
                }
                List<PaymentDAO.CollectedPayment> collected = new ArrayList<>(items.size());
                for (int i = 0; i < items.size(); i++) {
                    RemittanceItem item = items.get(i);
                    Shipment shipment = locked.get(i);
                    if (shipment.status() != ShipmentStatus.DA_GIAO || shipment.codAmount() == null
                            || shipment.codAmount().signum() <= 0) {
                        throw error(VALIDATION_ERROR, "Vận đơn chưa giao thành công hoặc không có COD.");
                    }
                    PaymentDAO.CollectedPayment payment = payments
                            .findCollectedForRemittance(conn, item.shipmentId())
                            .orElseThrow(() -> error(CONFLICT, "Vận đơn chưa được ghi nhận thu COD."));
                    if (payment.paymentId() != item.expectedCollectedPaymentId()) {
                        throw error(STALE_DATA, "Khoản thu COD đã thay đổi. Hãy tải lại danh sách.");
                    }
                    if (payment.assignmentShipmentId() != item.shipmentId()
                            || payment.shipperId() != command.shipperId()
                            || !"COMPLETED".equals(payment.assignmentStatus())
                            || !"DELIVERED".equals(payment.endReason())
                            || payment.amount() == null || payment.amount().signum() <= 0
                            || payment.amount().compareTo(shipment.codAmount()) != 0) {
                        throw error(CONFLICT, "Dữ liệu COD hoặc lần giao thành công không khớp.");
                    }
                    AssignmentDAO.AssignmentHistoryRow delivered = requireUniqueDeliveredAssignment(
                            assignments.findHistoryByShipmentId(conn, item.shipmentId()));
                    if (delivered.assignmentId() != payment.assignmentId()) {
                        throw error(CONFLICT, "Khoản thu COD không gắn với lần giao thành công.");
                    }
                    if (payments.existsByShipmentAndType(conn, item.shipmentId(), TransactionType.COD_REMITTED)) {
                        throw error(ALREADY_RECORDED, "Vận đơn đã được ghi nhận nộp COD.");
                    }
                    collected.add(payment);
                }
                List<RemittanceReceipt> receipts = new ArrayList<>(items.size());
                BigDecimal total = BigDecimal.ZERO;
                for (int i = 0; i < items.size(); i++) {
                    RemittanceItem item = items.get(i);
                    PaymentDAO.CollectedPayment payment = collected.get(i);
                    PaymentDAO.InsertedPayment inserted = payments.insertCodRemitted(conn,
                            item.shipmentId(), payment.assignmentId(), payment.amount(),
                            method.code(), reference, session.getAdminId());
                    receipts.add(new RemittanceReceipt(inserted.paymentId(), item.shipmentId(),
                            inserted.recordedAt()));
                    total = total.add(payment.amount());
                }
                saved = new BatchReceiptView(command.shipperId(), method.code(), total, List.copyOf(receipts));
                commitAttempted = true;
                conn.commit();
                committed = true;
                return saved;
            } catch (PaymentException | SQLException | RuntimeException failure) {
                try { conn.rollback(); }
                catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                    throw error(OUTCOME_UNKNOWN, "Không xác định được kết quả nộp COD. Hãy tải lại trước khi thao tác tiếp.", failure);
                }
                if (isPaymentUniqueConflict(failure)) {
                    throw error(ALREADY_RECORDED, "Một vận đơn đã được ghi nhận nộp COD.", failure);
                }
                if (commitAttempted) {
                    throw error(OUTCOME_UNKNOWN, "Không xác định được kết quả nộp COD. Hãy tải lại trước khi thao tác tiếp.", failure);
                }
                throw failure;
            }
        } catch (SQLException closeFailure) {
            if (committed) return saved;
            throw closeFailure;
        }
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

    public List<CodRow> listCodRows(AdminSession session) throws SQLException, PaymentException {
        requireSession(session);
        try (Connection conn = connections.open()) {
            verifyAdmin(conn, session);
            return payments.listCodRows(conn).stream()
                    .map(row -> new CodRow(row.shipmentId(), row.trackingCode(), row.status(), row.codAmount(),
                            row.deliveredAssignmentCount(), row.deliveredAssignmentId(),
                            row.deliveredShipperName(), row.paymentId(), row.method(),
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

    public CodCollectionResult recordCodCollection(CodCollectionCommand command, AdminSession session)
            throws SQLException, PaymentException {
        requireSession(session);
        if (command == null || command.shipmentId() <= 0 || command.expectedDeliveredAssignmentId() <= 0
                || command.methodCode() == null) {
            throw error(VALIDATION_ERROR, "Thông tin xác nhận thu COD chưa hợp lệ.");
        }
        PaymentMethod method = methodFor(command.methodCode());
        final String reference;
        try {
            reference = method.validateReference(command.referenceCode());
        } catch (IllegalArgumentException e) {
            throw error(VALIDATION_ERROR, e.getMessage());
        }

        CodCollectionResult saved = null;
        boolean commitAttempted = false;
        boolean committed = false;
        try (Connection conn = connections.open()) {
            conn.setAutoCommit(false);
            try {
                verifyAdmin(conn, session);
                Shipment shipment = shipments.lockById(conn, command.shipmentId())
                        .orElseThrow(() -> error(NOT_FOUND, "Không tìm thấy vận đơn."));
                if (shipment.status() != ShipmentStatus.DA_GIAO) {
                    throw error(VALIDATION_ERROR, "Chỉ vận đơn đã giao thành công mới được xác nhận thu COD.");
                }
                if (shipment.codAmount() == null || shipment.codAmount().signum() <= 0) {
                    throw error(VALIDATION_ERROR, "COD đã chốt phải lớn hơn 0.");
                }

                AssignmentDAO.AssignmentHistoryRow deliveredAssignment = requireUniqueDeliveredAssignment(
                        assignments.findHistoryByShipmentId(conn, command.shipmentId()));
                if (deliveredAssignment.assignmentId() != command.expectedDeliveredAssignmentId()) {
                    throw error(STALE_DATA, "Lần phân công đã giao thay đổi. Hãy tải lại dữ liệu rồi thử lại.");
                }
                if (payments.existsByShipmentAndType(conn, command.shipmentId(), TransactionType.COD_COLLECTED)) {
                    throw error(ALREADY_RECORDED, "Vận đơn này đã được ghi nhận thu COD.");
                }
                int paymentId = payments.insertCodCollected(conn, shipment.shipmentId(),
                        deliveredAssignment.assignmentId(), shipment.codAmount(), method.code(),
                        reference, session.getAdminId());
                saved = new CodCollectionResult(shipment.shipmentId(), deliveredAssignment.assignmentId(), paymentId);
                commitAttempted = true;
                conn.commit();
                committed = true;
                return saved;
            } catch (PaymentException | SQLException | RuntimeException failure) {
                try { conn.rollback(); }
                catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                    throw error(OUTCOME_UNKNOWN, "Không xác định được kết quả lưu COD. Hãy tải lại trước khi thao tác tiếp.", failure);
                }
                if (isPaymentUniqueConflict(failure)) {
                    throw error(ALREADY_RECORDED, "Vận đơn này đã được ghi nhận thu COD.", failure);
                }
                if (commitAttempted) {
                    throw error(OUTCOME_UNKNOWN, "Không xác định được kết quả lưu COD. Hãy tải lại trước khi thao tác tiếp.", failure);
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

    public static boolean canRecordCod(CodRow row) {
        return row != null && !row.alreadyCollected() && row.status() == ShipmentStatus.DA_GIAO
                && row.codAmount() != null && row.codAmount().signum() > 0
                && row.deliveredAssignmentCount() == 1 && row.deliveredAssignmentId() != null
                && row.deliveredShipperName() != null && !row.deliveredShipperName().isBlank();
    }

    static AssignmentDAO.AssignmentHistoryRow requireUniqueDeliveredAssignment(
            List<AssignmentDAO.AssignmentHistoryRow> history) throws PaymentException {
        List<AssignmentDAO.AssignmentHistoryRow> delivered = history.stream()
                .filter(row -> "COMPLETED".equals(row.status()) && "DELIVERED".equals(row.endReason()))
                .toList();
        if (delivered.size() != 1) {
            throw error(CONFLICT, "Vận đơn phải có đúng một lần phân công đã giao thành công.");
        }
        return delivered.getFirst();
    }

    private static PaymentMethod methodFor(PaymentMethodCode code) {
        return switch (code) {
            case CASH -> new CashPayment();
            case BANK_TRANSFER -> new BankTransferPayment();
            case E_WALLET -> new EWalletPayment();
        };
    }

    public static String validateReference(PaymentMethodCode code, String referenceCode)
            throws PaymentException {
        if (code == null) throw error(VALIDATION_ERROR, "Chọn phương thức thanh toán.");
        try { return methodFor(code).validateReference(referenceCode); }
        catch (IllegalArgumentException e) { throw error(VALIDATION_ERROR, e.getMessage()); }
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
