package com.courier.strategy;

import com.courier.model.ServiceType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/** Calculates a fee from the current service_types rate; never persists it. */
public interface ShippingFeeStrategy {
    BigDecimal calculateFee(BigDecimal weightKg, ServiceType rate);

    /** The first kilogram is included; each fraction beyond it counts as one unit. */
    static int extraUnits(BigDecimal weightKg) {
        Objects.requireNonNull(weightKg, "weightKg");
        if (weightKg.signum() <= 0) throw new IllegalArgumentException("Weight must be positive.");
        return weightKg.subtract(BigDecimal.ONE).max(BigDecimal.ZERO)
                .setScale(0, RoundingMode.CEILING).intValueExact();
    }

    static BigDecimal baseAndExtra(BigDecimal weightKg, ServiceType rate) {
        Objects.requireNonNull(rate, "rate");
        Objects.requireNonNull(rate.baseFee(), "baseFee");
        Objects.requireNonNull(rate.extraKgFee(), "extraKgFee");
        Objects.requireNonNull(rate.maxWeightKg(), "maxWeightKg");
        if (rate.baseFee().signum() <= 0 || rate.extraKgFee().signum() < 0
                || rate.maxWeightKg().signum() <= 0) {
            throw new IllegalArgumentException("Invalid service rate.");
        }
        if (weightKg.compareTo(rate.maxWeightKg()) > 0) {
            throw new IllegalArgumentException("Weight exceeds service limit.");
        }
        return rate.baseFee().add(rate.extraKgFee()
                .multiply(BigDecimal.valueOf(extraUnits(weightKg))));
    }
}
