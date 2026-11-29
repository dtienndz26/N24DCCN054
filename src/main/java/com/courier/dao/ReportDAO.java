package com.courier.dao;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Read-only projections for Dashboard and reports. The caller owns the Connection. */
public class ReportDAO {
    public record DashboardNumbers(long created, long inTransit, long delivered, BigDecimal fees) { }
    public record WorkRow(int shipmentId, String trackingCode, String recipientName,
                          LocalDateTime createdAt, LocalDateTime failedAt, String failureNote,
                          String status) { }
    public record ShipmentRow(int shipmentId, String trackingCode, LocalDateTime createdAt,
                              String serviceCode, String status, BigDecimal shippingFee) { }
    public record CompletionRow(int shipmentId, int trackingId, LocalDateTime completedAt,
                                String status, Integer assignmentId, Integer shipperId,
                                String shipperName) { }
    public record FeeRow(int paymentId, LocalDateTime recordedAt, String serviceCode,
                         BigDecimal amount) { }
    public record ShipperOption(int shipperId, String name) { }

    public LocalDateTime databaseNow(Connection conn) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement("SELECT SYSDATETIME() AS database_now");
             ResultSet result = statement.executeQuery()) {
            result.next();
            return result.getTimestamp("database_now").toLocalDateTime();
        }
    }

    public DashboardNumbers dashboardNumbers(Connection conn, LocalDateTime start,
                                              LocalDateTime end) throws SQLException {
        String sql = """
                SELECT
                  (SELECT COUNT_BIG(*) FROM dbo.shipments WHERE created_at >= ? AND created_at < ?) AS created_count,
                  (SELECT COUNT_BIG(*) FROM dbo.shipments WHERE status = 'DANG_GIAO') AS in_transit_count,
                  (SELECT COUNT_BIG(DISTINCT shipment_id) FROM dbo.tracking_logs
                   WHERE new_status = 'DA_GIAO' AND changed_at >= ? AND changed_at < ?) AS delivered_count,
                  (SELECT COALESCE(SUM(amount), 0) FROM dbo.payments
                   WHERE transaction_type = 'SHIPPING_FEE' AND recorded_at >= ? AND recorded_at < ?) AS fee_total
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setTimestamp(1, Timestamp.valueOf(start));
            statement.setTimestamp(2, Timestamp.valueOf(end));
            statement.setTimestamp(3, Timestamp.valueOf(start));
            statement.setTimestamp(4, Timestamp.valueOf(end));
            statement.setTimestamp(5, Timestamp.valueOf(start));
            statement.setTimestamp(6, Timestamp.valueOf(end));
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return new DashboardNumbers(result.getLong("created_count"),
                        result.getLong("in_transit_count"), result.getLong("delivered_count"),
                        result.getBigDecimal("fee_total"));
            }
        }
    }

    public List<WorkRow> pendingAssignments(Connection conn) throws SQLException {
        String sql = """
                SELECT TOP (20) shipment_id, tracking_code, recipient_name, created_at, status
                FROM dbo.shipments WHERE status = 'CHO_PHAN_CONG'
                ORDER BY created_at DESC, shipment_id DESC
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            List<WorkRow> rows = new ArrayList<>();
            while (result.next()) rows.add(new WorkRow(result.getInt("shipment_id"),
                    result.getString("tracking_code"), result.getNString("recipient_name"),
                    time(result, "created_at"), null, null, result.getString("status")));
            return List.copyOf(rows);
        }
    }

    public List<WorkRow> failedDeliveries(Connection conn) throws SQLException {
        String sql = """
                SELECT TOP (20) s.shipment_id, s.tracking_code, s.recipient_name, s.created_at,
                       s.status, last_failure.changed_at AS failed_at, last_failure.note AS failure_note
                FROM dbo.shipments AS s
                OUTER APPLY (
                  SELECT TOP (1) t.changed_at, t.note FROM dbo.tracking_logs AS t
                  WHERE t.shipment_id = s.shipment_id AND t.new_status = 'GIAO_THAT_BAI'
                  ORDER BY t.changed_at DESC, t.tracking_id DESC
                ) AS last_failure
                WHERE s.status = 'GIAO_THAT_BAI'
                ORDER BY last_failure.changed_at DESC, s.shipment_id DESC
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            List<WorkRow> rows = new ArrayList<>();
            while (result.next()) rows.add(new WorkRow(result.getInt("shipment_id"),
                    result.getString("tracking_code"), result.getNString("recipient_name"),
                    time(result, "created_at"), time(result, "failed_at"),
                    result.getNString("failure_note"), result.getString("status")));
            return List.copyOf(rows);
        }
    }

    public List<ShipmentRow> shipmentRows(Connection conn, LocalDateTime start,
                                          LocalDateTime end) throws SQLException {
        String sql = """
                SELECT s.shipment_id, s.tracking_code, s.created_at, st.service_code,
                       s.status, s.shipping_fee
                FROM dbo.shipments AS s
                JOIN dbo.service_types AS st ON st.service_type_id = s.service_type_id
                WHERE s.created_at >= ? AND s.created_at < ?
                ORDER BY s.created_at, s.shipment_id
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            bounds(statement, start, end);
            try (ResultSet result = statement.executeQuery()) {
                List<ShipmentRow> rows = new ArrayList<>();
                while (result.next()) rows.add(new ShipmentRow(result.getInt("shipment_id"),
                        result.getString("tracking_code"), time(result, "created_at"),
                        result.getString("service_code"), result.getString("status"),
                        result.getBigDecimal("shipping_fee")));
                return List.copyOf(rows);
            }
        }
    }

    public List<CompletionRow> completionRows(Connection conn, LocalDateTime start,
                                               LocalDateTime end) throws SQLException {
        String sql = """
                WITH terminal AS (
                  SELECT t.shipment_id, t.tracking_id, t.changed_at, t.new_status,
                         ROW_NUMBER() OVER (PARTITION BY t.shipment_id
                           ORDER BY t.changed_at DESC, t.tracking_id DESC) AS rn
                  FROM dbo.tracking_logs AS t
                  WHERE t.new_status IN ('DA_GIAO', 'DA_HOAN_HANG')
                )
                SELECT t.shipment_id, t.tracking_id, t.changed_at, t.new_status,
                       a.assignment_id, a.shipper_id, sh.name AS shipper_name
                FROM terminal AS t
                JOIN dbo.shipments AS s ON s.shipment_id = t.shipment_id AND s.status = t.new_status
                LEFT JOIN dbo.assignments AS a ON a.shipment_id = t.shipment_id
                  AND a.status = 'COMPLETED'
                  AND a.end_reason = CASE t.new_status
                    WHEN 'DA_GIAO' THEN 'DELIVERED' ELSE 'RETURNED' END
                LEFT JOIN dbo.shippers AS sh ON sh.shipper_id = a.shipper_id
                WHERE t.rn = 1 AND t.changed_at >= ? AND t.changed_at < ?
                ORDER BY t.changed_at, t.tracking_id
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            bounds(statement, start, end);
            try (ResultSet result = statement.executeQuery()) {
                List<CompletionRow> rows = new ArrayList<>();
                while (result.next()) rows.add(new CompletionRow(result.getInt("shipment_id"),
                        result.getInt("tracking_id"), time(result, "changed_at"),
                        result.getString("new_status"), nullableInt(result, "assignment_id"),
                        nullableInt(result, "shipper_id"), result.getNString("shipper_name")));
                return List.copyOf(rows);
            }
        }
    }

    public List<ShipperOption> shippers(Connection conn) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement(
                "SELECT shipper_id, name FROM dbo.shippers ORDER BY name, shipper_id");
             ResultSet result = statement.executeQuery()) {
            List<ShipperOption> rows = new ArrayList<>();
            while (result.next()) rows.add(new ShipperOption(result.getInt("shipper_id"),
                    result.getNString("name")));
            return List.copyOf(rows);
        }
    }

    public List<FeeRow> feeRows(Connection conn, LocalDateTime start,
                                LocalDateTime end) throws SQLException {
        String sql = """
                SELECT p.payment_id, p.recorded_at, st.service_code, p.amount
                FROM dbo.payments AS p
                JOIN dbo.shipments AS s ON s.shipment_id = p.shipment_id
                JOIN dbo.service_types AS st ON st.service_type_id = s.service_type_id
                WHERE p.transaction_type = 'SHIPPING_FEE'
                  AND p.recorded_at >= ? AND p.recorded_at < ?
                ORDER BY p.recorded_at, p.payment_id
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            bounds(statement, start, end);
            try (ResultSet result = statement.executeQuery()) {
                List<FeeRow> rows = new ArrayList<>();
                while (result.next()) rows.add(new FeeRow(result.getInt("payment_id"),
                        time(result, "recorded_at"), result.getString("service_code"),
                        result.getBigDecimal("amount")));
                return List.copyOf(rows);
            }
        }
    }

    private static void bounds(PreparedStatement statement, LocalDateTime start,
                               LocalDateTime end) throws SQLException {
        statement.setTimestamp(1, Timestamp.valueOf(start));
        statement.setTimestamp(2, Timestamp.valueOf(end));
    }

    private static LocalDateTime time(ResultSet result, String column) throws SQLException {
        Timestamp value = result.getTimestamp(column);
        return value == null ? null : value.toLocalDateTime();
    }

    private static Integer nullableInt(ResultSet result, String column) throws SQLException {
        int value = result.getInt(column);
        return result.wasNull() ? null : value;
    }
}
