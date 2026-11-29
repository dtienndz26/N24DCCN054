package com.courier.service;

import com.courier.model.enums.PaymentMethodCode;

public interface PaymentMethod {
    PaymentMethodCode code();

    String validateReference(String referenceCode) throws IllegalArgumentException;
}
