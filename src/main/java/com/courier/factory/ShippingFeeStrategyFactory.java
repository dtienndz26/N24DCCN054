package com.courier.factory;

import com.courier.model.enums.ServiceCode;
import com.courier.strategy.ExpressShippingFeeStrategy;
import com.courier.strategy.SameDayShippingFeeStrategy;
import com.courier.strategy.ShippingFeeStrategy;
import com.courier.strategy.StandardShippingFeeStrategy;

/** Selects the pricing rule, while service_types supplies all prices and limits. */
public final class ShippingFeeStrategyFactory {
    private static final ShippingFeeStrategy STANDARD = new StandardShippingFeeStrategy();
    private static final ShippingFeeStrategy EXPRESS = new ExpressShippingFeeStrategy();
    private static final ShippingFeeStrategy SAME_DAY = new SameDayShippingFeeStrategy();

    private ShippingFeeStrategyFactory() { }

    public static ShippingFeeStrategy forCode(ServiceCode code) {
        if (code == null) throw new IllegalArgumentException("Missing service code.");
        return switch (code) {
            case STANDARD -> STANDARD;
            case EXPRESS -> EXPRESS;
            case SAME_DAY -> SAME_DAY;
        };
    }
}
