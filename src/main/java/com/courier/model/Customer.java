package com.courier.model;

import java.time.LocalDateTime;

/** Seven columns of dbo.customers. Email is nullable; DATETIME2 has no time zone. */
public final class Customer {
    private final int customerId;
    private final String name;
    private final String phone;
    private final String email;
    private final String address;
    private final boolean active;
    private final LocalDateTime createdAt;

    public Customer(int customerId, String name, String phone, String email,
                    String address, boolean active, LocalDateTime createdAt) {
        this.customerId = customerId;
        this.name = name;
        this.phone = phone;
        this.email = email;
        this.address = address;
        this.active = active;
        this.createdAt = createdAt;
    }

    public int getCustomerId() { return customerId; }
    public String getName() { return name; }
    public String getPhone() { return phone; }
    public String getEmail() { return email; }
    public String getAddress() { return address; }
    public boolean isActive() { return active; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
