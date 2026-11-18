package com.courier.strategy;

import com.courier.model.ServiceType;
import java.math.BigDecimal;

public final class SameDayShippingFeeStrategy implements ShippingFeeStrategy {
    @Override
    public BigDecimal calculateFee(BigDecimal weightKg, ServiceType rate) {
        BigDecimal basic = ShippingFeeStrategy.baseAndExtra(weightKg, rate);
        if (rate.surchargeAmount() == null || rate.surchargeAmount().signum() < 0) {
            throw new IllegalArgumentException("Invalid Same-day surcharge configuration.");
        }
        return basic.add(rate.surchargeAmount());
    }
}
