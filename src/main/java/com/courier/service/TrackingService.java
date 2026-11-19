package com.courier.service;

import com.courier.dao.TrackingLogDAO;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;

/** Minimal tracking operation needed by S04 shipment creation. */
public final class TrackingService {
    private final TrackingLogDAO trackingLogs;

    public TrackingService() {
        this(new TrackingLogDAO());
    }

    TrackingService(TrackingLogDAO trackingLogs) {
        this.trackingLogs = Objects.requireNonNull(trackingLogs, "trackingLogs");
    }

    /**
     * Appends the initial CHO_PHAN_CONG log using the shipment creator's connection.
     * Transaction ownership stays with the caller (ShipmentService).
     */
    public void appendInitialLog(Connection conn, int shipmentId, int adminId, String note)
            throws SQLException {
        trackingLogs.insertInitial(conn, shipmentId, adminId, note);
    }
}
