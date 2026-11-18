package com.courier.strategy;

import com.courier.model.ServiceType;
import java.math.BigDecimal;

public final class ExpressShippingFeeStrategy implements ShippingFeeStrategy {
    @Override
    public BigDecimal calculateFee(BigDecimal weightKg, ServiceType rate) {
        BigDecimal basic = ShippingFeeStrategy.baseAndExtra(weightKg, rate);
        if (rate.surchargeThresholdKg() == null || rate.surchargeThresholdKg().signum() <= 0
                || rate.surchargeAmount() == null || rate.surchargeAmount().signum() < 0) {
            throw new IllegalArgumentException("Invalid Express surcharge configuration.");
        }
        return weightKg.compareTo(rate.surchargeThresholdKg()) > 0
                ? basic.add(rate.surchargeAmount()) : basic;
    }
}
