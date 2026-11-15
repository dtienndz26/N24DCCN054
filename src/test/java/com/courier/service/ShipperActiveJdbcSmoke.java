package com.courier.service;

import com.courier.config.ConnectionFactory;
import java.sql.*;
import java.util.Arrays;

/** SELECT-only probe, explicitly restricted to the approved C04 test database. */
public final class ShipperActiveJdbcSmoke {
    public static void main(String[] args) throws Exception {
        String expected = "CourierManagement_C04_Test_20261115_01";
        int checks = 0;
        try (Connection conn = ConnectionFactory.getConnection()) {
            if (!expected.equals(conn.getCatalog())) throw new AssertionError("Wrong test database");
            int adminId;
            try (PreparedStatement p = conn.prepareStatement(
                    "SELECT admin_id FROM dbo.admins WHERE username='admin_demo' AND is_active=1");
                 ResultSet r = p.executeQuery()) {
                if (!r.next()) throw new AssertionError("No active test admin");
                adminId = r.getInt(1);
            }
            AdminSession session = new AdminSession(adminId, "admin_demo");
            ShipperService service = new ShipperService();
            byte[][] before = fingerprints(conn);
            int emptyLists = 0;
            int twoActiveLists = 0;
            for (var shipper : service.search("", null, session)) {
                var rows = service.getActiveShipments(shipper.getId(), session);
                if (rows.isEmpty()) emptyLists++;
                if (rows.size() == 2) twoActiveLists++;
                try (PreparedStatement p = conn.prepareStatement(
                        "SELECT COUNT(*) FROM dbo.assignments WHERE shipper_id=? AND status='ACTIVE'")) {
                    p.setInt(1, shipper.getId());
                    try (ResultSet r = p.executeQuery()) {
                        r.next();
                        if (rows.size() != r.getInt(1)) throw new AssertionError("Wrong ACTIVE count");
                        checks++;
                    }
                }
                for (var row : rows) {
                    if (row.trackingCode() == null || row.recipientName() == null
                            || row.deliveryAddress() == null || row.assignedAt() == null
                            || row.weightKg().signum() <= 0) throw new AssertionError("Incorrect mapping");
                    checks++;
                    try (PreparedStatement p = conn.prepareStatement("""
                            SELECT s.shipment_id, s.tracking_code, s.recipient_name, s.delivery_address,
                                   s.weight_kg, s.status, a.vehicle_id, a.assigned_at
                            FROM dbo.assignments a JOIN dbo.shipments s ON s.shipment_id=a.shipment_id
                            WHERE a.assignment_id=? AND a.shipper_id=? AND a.status='ACTIVE'
                            """)) {
                        p.setInt(1, row.assignmentId());
                        p.setInt(2, shipper.getId());
                        try (ResultSet r = p.executeQuery()) {
                            if (!r.next() || r.getInt("shipment_id") != row.shipmentId()
                                    || !r.getString("tracking_code").equals(row.trackingCode())
                                    || !r.getNString("recipient_name").equals(row.recipientName())
                                    || !r.getNString("delivery_address").equals(row.deliveryAddress())
                                    || r.getBigDecimal("weight_kg").compareTo(row.weightKg()) != 0
                                    || !r.getString("status").equals(row.status().name())
                                    || r.getInt("vehicle_id") != row.vehicleId()
                                    || !r.getTimestamp("assigned_at").toLocalDateTime().equals(row.assignedAt()))
                                throw new AssertionError("E06/E08: shipment does not belong to selected shipper");
                            checks++;
                        }
                    }
                }
            }
            if (emptyLists == 0 || twoActiveLists == 0)
                throw new AssertionError("E05/E06 fixtures absent: need empty and two-ACTIVE shippers");
            checks += 2;
            byte[][] after = fingerprints(conn);
            for (int i = 0; i < before.length; i++) {
                if (!Arrays.equals(before[i], after[i])) throw new AssertionError("E10: data changed during read");
                checks++;
            }
            System.out.println("E05/E06/E08/E10 SQL: empty_shippers=" + emptyLists
                    + "; two_ACTIVE_shippers=" + twoActiveLists
                    + "; assignments/shipments/tracking SHA-256 unchanged");
            System.out.println("C04 ACTIVE JDBC PASS: " + checks + " checks; SELECT only; database=" + expected);
        }
    }

    private static byte[][] fingerprints(Connection conn) throws SQLException {
        // These table names and ordering keys are fixed test constants, not user input.
        String[][] tables = {{"assignments", "assignment_id"}, {"shipments", "shipment_id"},
                {"tracking_logs", "tracking_id"}};
        byte[][] result = new byte[tables.length][];
        for (int i = 0; i < tables.length; i++) {
            String sql = "SELECT HASHBYTES('SHA2_256', CONVERT(NVARCHAR(MAX), (SELECT * FROM dbo."
                    + tables[i][0] + " ORDER BY " + tables[i][1] + " FOR XML RAW, BINARY BASE64)))";
            try (PreparedStatement p = conn.prepareStatement(sql); ResultSet r = p.executeQuery()) {
                r.next();
                result[i] = r.getBytes(1);
            }
        }
        return result;
    }
}
