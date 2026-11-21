package com.courier.service;

final class PaymentMethodValidation {
    private PaymentMethodValidation() { }

    static String normalize(String value, boolean required) {
        String normalized = value == null ? null : value.trim();
        if (normalized != null && normalized.isEmpty()) normalized = null;
        if (required && normalized == null) throw new IllegalArgumentException("Cần nhập mã tham chiếu.");
        if (normalized != null && normalized.length() > 100) {
            throw new IllegalArgumentException("Mã tham chiếu không được quá 100 ký tự.");
        }
        return normalized;
    }
}
