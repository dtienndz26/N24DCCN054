package com.courier.model;

import com.courier.model.enums.PaymentMethodCode;
import com.courier.model.enums.ShipmentStatus;
import com.courier.model.enums.TransactionType;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Read-only S05 shipment details. */
public record ShipmentDetail(Shipment shipment, Customer sender, ServiceType serviceType,
                             List<AssignmentRow> assignments, List<TrackingRow> tracking,
                             List<PaymentRow> payments,
                             PaymentSummary paymentSummary) {
    public ShipmentDetail {
        assignments = List.copyOf(assignments);
        tracking = List.copyOf(tracking);
        payments = List.copyOf(payments);
    }

    public record AssignmentRow(int assignmentId, int shipperId, String shipperName,
                                int vehicleId, String plateNumber, LocalDateTime assignedAt,
                                LocalDateTime endedAt, String status, String endReason) { }

    public record TrackingRow(int trackingId, ShipmentStatus oldStatus, ShipmentStatus newStatus,
                              String note, LocalDateTime changedAt, int adminId) { }

    public record PaymentRow(int paymentId, TransactionType type, BigDecimal amount,
                             PaymentMethodCode method, String referenceCode,
                             LocalDateTime recordedAt, Integer assignmentId, int adminId) { }

    public record PaymentSummary(BigDecimal feeDue, BigDecimal feePaid, BigDecimal codDue,
                                 BigDecimal codCollected, BigDecimal codRemitted,
                                 BigDecimal codPendingRemittance) { }
}
