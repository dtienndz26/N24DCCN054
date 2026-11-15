package com.courier.model;

import com.courier.model.enums.ShipmentStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Detached, read-only view of a shipment currently assigned to a shipper. */
public record ShipperActiveShipment(int assignmentId, int shipmentId, String trackingCode,
                                    String recipientName, String deliveryAddress,
                                    BigDecimal weightKg, ShipmentStatus status,
                                    int vehicleId, LocalDateTime assignedAt) { }
