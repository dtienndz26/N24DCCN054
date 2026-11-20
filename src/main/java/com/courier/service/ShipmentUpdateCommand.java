package com.courier.service;

import java.math.BigDecimal;

/** Editable shipment fields; identity, sender, status and final fee stay server-owned. */
public record ShipmentUpdateCommand(String recipientName, String recipientPhone,
                                    String pickupAddress, String deliveryAddress,
                                    String goodsDescription, BigDecimal weightKg,
                                    int serviceTypeId, BigDecimal codAmount, String notes) { }
