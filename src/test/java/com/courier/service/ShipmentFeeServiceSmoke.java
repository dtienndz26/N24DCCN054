package com.courier.service;

import com.courier.model.ServiceType;
import com.courier.model.enums.ServiceCode;
import java.math.BigDecimal;

/** Offline service validation and quote metadata; no JDBC connection is opened. */
public final class ShipmentFeeServiceSmoke {
    private static int checks;

    private ShipmentFeeServiceSmoke() { }

    public static void main(String[] args) throws Exception {
        ServiceType express = rate(ServiceCode.EXPRESS, true, "35000", "10000", "10000", "3", "20");
        ShipmentService.FeeQuote quote = ShipmentService.calculateFee(express, new BigDecimal("4.00"));
        check(quote.serviceTypeId() == 1 && quote.serviceCode() == ServiceCode.EXPRESS,
                "Wrong service identity");
        check(quote.extraUnits() == 3, "Wrong extra units");
        check(quote.surchargeApplied().compareTo(new BigDecimal("10000")) == 0,
                "Wrong surcharge metadata");
        check(quote.totalFee().compareTo(new BigDecimal("75000")) == 0, "Wrong total");
        check(ShipmentService.calculateFee(express, new BigDecimal("3.00"))
                .surchargeApplied().signum() == 0, "Threshold should be strict");
        expect(rate(ServiceCode.EXPRESS, false, "35000", "10000", "10000", "3", "20"),
                "2", ShipmentService.SERVICE_INACTIVE);
        expect(rate(ServiceCode.EXPRESS, true, "35000", "10000", "10000", null, "20"),
                "2", ShipmentService.SERVICE_CONFIG_INVALID);
        expect(rate(ServiceCode.STANDARD, true, "0", "5000", "0", null, "30"),
                "2", ShipmentService.SERVICE_CONFIG_INVALID);
        expect(express, "20.01", ShipmentService.WEIGHT_EXCEEDED);
        expect(express, "0", ShipmentService.VALIDATION_ERROR);
        expect(express, "-1", ShipmentService.VALIDATION_ERROR);
        expect(express, "1.001", ShipmentService.VALIDATION_ERROR);
        System.out.println("S02 Service offline PASS: " + checks + " checks");
    }

    private static ServiceType rate(ServiceCode code, boolean active, String base, String extra,
                                    String surcharge, String threshold, String max) {
        return new ServiceType(1, code, code.name(), number(base), number(extra), number(surcharge),
                number(threshold), number(max), active);
    }

    private static BigDecimal number(String value) {
        return value == null ? null : new BigDecimal(value);
    }

    private static void expect(ServiceType rate, String weight, String code) throws Exception {
        try {
            ShipmentService.calculateFee(rate, number(weight));
            throw new AssertionError("Expected " + code);
        } catch (ShipmentService.ShipmentException expected) {
            check(code.equals(expected.getCode()), "Wrong error code: " + expected.getCode());
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
}
