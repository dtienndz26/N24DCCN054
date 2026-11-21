package com.courier.service;

import com.courier.model.enums.PaymentMethodCode;

public final class EWalletPayment implements PaymentMethod {
    @Override public PaymentMethodCode code() { return PaymentMethodCode.E_WALLET; }

    @Override public String validateReference(String referenceCode) {
        return PaymentMethodValidation.normalize(referenceCode, true);
    }
}
