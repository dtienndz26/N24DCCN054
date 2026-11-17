package com.courier.model;

import com.courier.model.enums.ServiceCode;
import java.math.BigDecimal;

/** The nine columns of dbo.service_types; surchargeThresholdKg may be null. */
public record ServiceType(int serviceTypeId, ServiceCode serviceCode, String name,
                          BigDecimal baseFee, BigDecimal extraKgFee,
                          BigDecimal surchargeAmount, BigDecimal surchargeThresholdKg,
                          BigDecimal maxWeightKg, boolean active) { }
