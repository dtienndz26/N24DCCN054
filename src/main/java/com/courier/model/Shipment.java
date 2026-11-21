package com.courier.model;

import com.courier.model.enums.ShipmentStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** The fifteen columns of dbo.shipments; trackingCode and createdAt come from SQL Server. */
public record Shipment(int shipmentId, String trackingCode, int senderCustomerId,
                       String recipientName, String recipientPhone, String pickupAddress,
                       String deliveryAddress, String goodsDescription, BigDecimal weightKg,
                       int serviceTypeId, BigDecimal shippingFee, BigDecimal codAmount,
                       ShipmentStatus status, String notes, LocalDateTime createdAt) { }
