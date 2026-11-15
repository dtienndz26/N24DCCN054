package com.courier.dao;

import com.courier.model.Assignment;
import com.courier.model.enums.*;
import java.sql.*;
import java.util.*;
import java.time.*;

public class AssignmentDAO {
    public int insertActive(Connection c, int shipment, int shipper, int vehicle)
            throws SQLException {

        String sql = """
                INSERT INTO dbo.assignments
                    (shipment_id, shipper_id, vehicle_id, status)
                VALUES (?, ?, ?, 'ACTIVE')
                """;

        try (PreparedStatement p = c.prepareStatement(
                sql, Statement.RETURN_GENERATED_KEYS)) {

            p.setInt(1, shipment);
            p.setInt(2, shipper);
            p.setInt(3, vehicle);

            p.executeUpdate();

            try (ResultSet r = p.getGeneratedKeys()) {
                if (r.next()) {
                    return r.getInt(1);
                }
            }
        }

        throw new SQLException("Không lấy được assignment_id.");
    }

    public void closeActive(
            Connection c,
            int shipment,
            AssignmentEndReason reason
    ) throws SQLException {

        String status = (reason == AssignmentEndReason.DELIVERED
                || reason == AssignmentEndReason.RETURNED)
                ? "COMPLETED"
                : "CLOSED";

        String sql = """
                UPDATE dbo.assignments
                SET status = ?,
                    end_reason = ?,
                    ended_at = SYSDATETIME()
                WHERE shipment_id = ?
                  AND status = 'ACTIVE'
                """;

        try (PreparedStatement p = c.prepareStatement(sql)) {

            p.setString(1, status);
            p.setString(2, reason.name());
            p.setInt(3, shipment);

            if (p.executeUpdate() != 1) {
                throw new SQLException(
                        "Không tìm thấy phân công ACTIVE."
                );
            }
        }
    }

    public Assignment findActive(Connection c, int shipment)
            throws SQLException {

        String sql = """
                SELECT TOP 1 *
                FROM dbo.assignments
                WHERE shipment_id = ?
                  AND status = 'ACTIVE'
                """;

        try (PreparedStatement p = c.prepareStatement(sql)) {

            p.setInt(1, shipment);

            try (ResultSet r = p.executeQuery()) {

                if (!r.next()) {
                    return null;
                }

                Timestamp assignedAt = r.getTimestamp("assigned_at");
                Timestamp endedAt = r.getTimestamp("ended_at");

                String endReason = r.getString("end_reason");

                return new Assignment(
                        r.getInt("assignment_id"),
                        r.getInt("shipment_id"),
                        r.getInt("shipper_id"),
                        r.getInt("vehicle_id"),
                        assignedAt.toLocalDateTime(),
                        endedAt == null
                                ? null
                                : endedAt.toLocalDateTime(),
                        AssignmentStatus.valueOf(
                                r.getString("status")
                        ),
                        endReason == null
                                ? null
                                : AssignmentEndReason.valueOf(endReason)
                );
            }
        }
    }

    public List<Assignment> findByShipper(Connection c, int shipper)
            throws SQLException {

        List<Assignment> out = new ArrayList<>();

        String sql = """
                SELECT *
                FROM dbo.assignments
                WHERE shipper_id = ?
                ORDER BY assigned_at DESC, assignment_id DESC
                """;

        try (PreparedStatement p = c.prepareStatement(sql)) {

            p.setInt(1, shipper);

            try (ResultSet r = p.executeQuery()) {

                while (r.next()) {

                    Timestamp assignedAt = r.getTimestamp("assigned_at");
                    Timestamp endedAt = r.getTimestamp("ended_at");

                    String endReason = r.getString("end_reason");

                    Assignment assignment = new Assignment(
                            r.getInt("assignment_id"),
                            r.getInt("shipment_id"),
                            r.getInt("shipper_id"),
                            r.getInt("vehicle_id"),
                            assignedAt.toLocalDateTime(),
                            endedAt == null
                                    ? null
                                    : endedAt.toLocalDateTime(),
                            AssignmentStatus.valueOf(
                                    r.getString("status")
                            ),
                            endReason == null
                                    ? null
                                    : AssignmentEndReason.valueOf(endReason)
                    );

                    out.add(assignment);
                }
            }
        }

        return out;
    }
}
