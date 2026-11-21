package com.courier.service;

import com.courier.model.enums.PaymentMethodCode;

/** Validates the small set of fields needed to record a manual payment method. */
public interface PaymentMethod {
    PaymentMethodCode code();

    String validateReference(String referenceCode) throws IllegalArgumentException;
}
