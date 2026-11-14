package com.courier.model;

/** Application account data for DAO/authentication use; never expose the hash to UI. */
public final class Admin {
    private final int adminId;
    private final String username;
    private final String passwordHash;
    private final boolean active;

    public Admin(int adminId, String username, String passwordHash, boolean active) {
        this.adminId = adminId;
        this.username = username;
        this.passwordHash = passwordHash;
        this.active = active;
    }

    public int getAdminId() { return adminId; }
    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public boolean isActive() { return active; }
}
