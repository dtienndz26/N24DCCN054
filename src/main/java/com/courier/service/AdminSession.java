package com.courier.service;

/** In-memory application identity; only the service package can create or invalidate it. */
public final class AdminSession {
    private final int adminId;
    private final String username;
    private volatile boolean valid = true;

    AdminSession(int adminId, String username) {
        this.adminId = adminId;
        this.username = username;
    }

    public int getAdminId() { return adminId; }
    public String getUsername() { return username; }
    public boolean isValid() { return valid; }

    void invalidate() { valid = false; }
}
