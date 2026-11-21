package com.courier.strategy;

import com.courier.model.ServiceType;
import java.math.BigDecimal;

public final class StandardShippingFeeStrategy implements ShippingFeeStrategy {
    @Override
    public BigDecimal calculateFee(BigDecimal weightKg, ServiceType rate) {
        return ShippingFeeStrategy.baseAndExtra(weightKg, rate);
    }
}
