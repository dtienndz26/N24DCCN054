package com.courier.service;

import com.courier.dao.AssignmentDAO.AssignmentHistoryRow;
import com.courier.model.ShipmentDetail.AssignmentRow;
import java.time.LocalDateTime;
import java.util.List;

/** Offline check that the S05 service mapping retains all ordered history rows. */
public final class ShipmentAssignmentMappingSmoke {
    private ShipmentAssignmentMappingSmoke() { }

    public static void main(String[] args) {
        LocalDateTime firstTime = LocalDateTime.of(2026, 11, 20, 10, 0);
        LocalDateTime secondTime = firstTime.plusHours(1);
        List<AssignmentHistoryRow> history = List.of(
                new AssignmentHistoryRow(1, 2, "Shipper A", 7, "OLD-PLATE", firstTime,
                        firstTime.plusMinutes(30), "CLOSED", "UNASSIGNED"),
                new AssignmentHistoryRow(2, 3, "Shipper B", 8, "NEW-PLATE", secondTime,
                        secondTime.plusMinutes(30), "CLOSED", "UNASSIGNED"),
                new AssignmentHistoryRow(3, 4, "Shipper C", 9, "THIRD-PLATE", secondTime.plusHours(1),
                        null, "ACTIVE", null));
        List<AssignmentRow> mapped = ShipmentService.assignmentRows(history);
        check(mapped.size() == 3, "all history rows retained");
        check(mapped.get(0).assignmentId() == 1 && mapped.get(1).assignmentId() == 2
                && mapped.get(2).assignmentId() == 3, "input order retained");
        check(mapped.get(0).vehicleId() == 7 && "OLD-PLATE".equals(mapped.get(0).plateNumber()),
                "historical vehicle retained");
        check(mapped.get(2).endedAt() == null && mapped.get(2).endReason() == null,
                "nullable end retained");
        check("Shipper C".equals(mapped.get(2).shipperName()), "last row retained");
        System.out.println("S05 assignment mapping PASS: 5 checks (offline)");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
