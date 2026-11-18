package com.courier.strategy;

import com.courier.factory.ShippingFeeStrategyFactory;
import com.courier.model.ServiceType;
import com.courier.model.enums.ServiceCode;
import java.math.BigDecimal;

/** Offline S02 checks; run explicitly because Maven Verify only compiles smoke mains. */
public final class ShippingFeeStrategySmoke {
    private static int checks;

    private ShippingFeeStrategySmoke() { }

    public static void main(String[] args) {
        ServiceType standard = rate(ServiceCode.STANDARD, "25000", "5000", "0", null, "30");
        ServiceType express = rate(ServiceCode.EXPRESS, "35000", "10000", "10000", "3", "20");
        ServiceType sameDay = rate(ServiceCode.SAME_DAY, "50000", "15000", "20000", null, "5");
        checkFee(standard, "2", "30000");
        checkFee(express, "2", "45000");
        checkFee(express, "4", "75000");
        checkFee(sameDay, "2", "85000");
        checkFee(standard, "1", "25000");
        checkFee(standard, "1.01", "30000");
        checkFee(standard, "0.99", "25000");
        checkFee(express, "3", "55000");
        checkFee(express, "3.01", "75000");
        checkFee(express, "2.99", "55000");
        checkFee(sameDay, "5", "130000");
        checkFee(sameDay, "4.99", "130000");
        checkFee(sameDay, "1", "70000");
        checkFee(rate(ServiceCode.STANDARD, "27000", "7000", "0", null, "30"), "2", "34000");
        checkFee(rate(ServiceCode.EXPRESS, "35000", "10000", "0", "3", "20"), "4", "65000");
        rejected(sameDay, "6");
        rejected(sameDay, "5.01");
        rejected(express, "20.01");
        rejected(standard, "0");
        rejected(standard, "-1");
        rejected(rate(ServiceCode.EXPRESS, "35000", "10000", "10000", null, "20"), "2");
        rejected(rate(ServiceCode.EXPRESS, "35000", "10000", "10000", "0", "20"), "2");
        rejected(rate(ServiceCode.SAME_DAY, "50000", "15000", null, null, "5"), "2");
        System.out.println("S02 Strategy offline PASS: " + checks + " checks");
    }

    private static ServiceType rate(ServiceCode code, String base, String extra, String surcharge,
                                    String threshold, String max) {
        return new ServiceType(1, code, code.name(), decimal(base), decimal(extra), decimal(surcharge),
                decimal(threshold), decimal(max), true);
    }

    private static BigDecimal decimal(String value) {
        return value == null ? null : new BigDecimal(value);
    }

    private static void checkFee(ServiceType rate, String weight, String expected) {
        BigDecimal actual = ShippingFeeStrategyFactory.forCode(rate.serviceCode())
                .calculateFee(decimal(weight), rate);
        check(actual.compareTo(decimal(expected)) == 0 && actual.scale() == 0,
                rate.serviceCode() + " " + weight + " kg: expected " + expected + ", got " + actual);
    }

    private static void rejected(ServiceType rate, String weight) {
        try {
            ShippingFeeStrategyFactory.forCode(rate.serviceCode()).calculateFee(decimal(weight), rate);
            throw new AssertionError("Accepted invalid " + rate.serviceCode() + " weight/config: " + weight);
        } catch (IllegalArgumentException expected) {
            checks++;
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
}
