package com.courier.service;

import com.courier.model.enums.ShipmentStatus;

/** Snapshot confirmed by the Admin before cancellation. */
public record CancelCommand(int shipmentId, ShipmentStatus expectedStatus,
                            int expectedLastTrackingId, Integer expectedAssignmentId,
                            String reason) { }
