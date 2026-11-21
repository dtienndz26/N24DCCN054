package com.courier.service;

import com.courier.model.enums.PaymentMethodCode;

public final class BankTransferPayment implements PaymentMethod {
    @Override public PaymentMethodCode code() { return PaymentMethodCode.BANK_TRANSFER; }

    @Override public String validateReference(String referenceCode) {
        return PaymentMethodValidation.normalize(referenceCode, true);
    }
}
