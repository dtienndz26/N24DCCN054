package com.courier.service;

import com.courier.model.enums.PaymentMethodCode;

public final class CashPayment implements PaymentMethod {
    @Override public PaymentMethodCode code() { return PaymentMethodCode.CASH; }

    @Override public String validateReference(String referenceCode) {
        return PaymentMethodValidation.normalize(referenceCode, false);
    }
}
