package com.courier.service;

import java.math.BigDecimal;

/** Values entered on the create form; IDs, status and final fee come from the service/database. */
public record ShipmentCreateCommand(int senderCustomerId, String recipientName,
                                    String recipientPhone, String pickupAddress,
                                    String deliveryAddress, String goodsDescription,
                                    BigDecimal weightKg, int serviceTypeId,
                                    BigDecimal codAmount, String notes) { }
