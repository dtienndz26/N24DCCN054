package com.courier.dao;

import com.courier.model.ShipmentDetail.PaymentRow;
import com.courier.model.enums.PaymentMethodCode;
import com.courier.model.enums.ShipmentStatus;
import com.courier.model.enums.TransactionType;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Payment queries and writes; the caller owns the Connection and its transaction. */
public final class PaymentDAO {
    public record CodReconciliationRow(int shipmentId, String trackingCode, int collectedPaymentId,
                                       int assignmentId, int shipperId, String shipperName,
                                       String shipmentStatus, BigDecimal shipmentCodAmount,
                                       String assignmentStatus, String endReason,
                                       BigDecimal collectedAmount, LocalDateTime collectedAt,
                                       Integer remittedPaymentId, Integer remittedAssignmentId,
                                       BigDecimal remittedAmount, LocalDateTime remittedAt) { }

    public record MissingCodRow(int shipmentId, String trackingCode, int assignmentId,
                                int shipperId, String shipperName, BigDecimal codAmount,
                                LocalDateTime deliveredAt) { }

    public record ShipperOption(int shipperId, String name) { }

    /** One row per collected COD payment. The remittance date never filters the collection period. */
    public List<CodReconciliationRow> findCodReconciliationRows(Connection conn, Integer shipperId,
                                                                 LocalDateTime fromInclusive,
                                                                 LocalDateTime toExclusive) throws SQLException {
        String sql = """
                SELECT s.shipment_id, s.tracking_code, s.status AS shipment_status,
                       s.cod_amount AS shipment_cod_amount,
                       c.payment_id AS collected_payment_id, c.assignment_id AS collected_assignment_id,
                       c.amount AS collected_amount, c.recorded_at AS collected_at,
                       a.shipper_id, sh.name AS shipper_name, a.status AS assignment_status, a.end_reason,
                       r.payment_id AS remitted_payment_id, r.assignment_id AS remitted_assignment_id,
                       r.amount AS remitted_amount, r.recorded_at AS remitted_at
                FROM dbo.payments AS c
                JOIN dbo.shipments AS s ON s.shipment_id = c.shipment_id
                JOIN dbo.assignments AS a ON a.assignment_id = c.assignment_id
                    AND a.shipment_id = c.shipment_id
                JOIN dbo.shippers AS sh ON sh.shipper_id = a.shipper_id
                LEFT JOIN dbo.payments AS r ON r.shipment_id = c.shipment_id
                    AND r.transaction_type = 'COD_REMITTED'
                WHERE c.transaction_type = 'COD_COLLECTED'
                  AND c.recorded_at >= ? AND c.recorded_at < ?
                  AND (? IS NULL OR a.shipper_id = ?)
                ORDER BY c.recorded_at, c.payment_id
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setTimestamp(1, Timestamp.valueOf(fromInclusive));
            statement.setTimestamp(2, Timestamp.valueOf(toExclusive));
            if (shipperId == null) {
                statement.setNull(3, Types.INTEGER);
                statement.setNull(4, Types.INTEGER);
            } else {
                statement.setInt(3, shipperId);
                statement.setInt(4, shipperId);
            }
            try (ResultSet result = statement.executeQuery()) {
                List<CodReconciliationRow> rows = new ArrayList<>();
                while (result.next()) {
                    int remittedId = result.getInt("remitted_payment_id");
                    Integer remittedPaymentId = result.wasNull() ? null : remittedId;
                    int remittedAssignment = result.getInt("remitted_assignment_id");
                    Integer remittedAssignmentId = result.wasNull() ? null : remittedAssignment;
                    Timestamp remittedAt = result.getTimestamp("remitted_at");
                    rows.add(new CodReconciliationRow(result.getInt("shipment_id"),
                            result.getString("tracking_code"), result.getInt("collected_payment_id"),
                            result.getInt("collected_assignment_id"), result.getInt("shipper_id"),
                            result.getNString("shipper_name"), result.getString("shipment_status"),
                            result.getBigDecimal("shipment_cod_amount"), result.getString("assignment_status"),
                            result.getString("end_reason"), result.getBigDecimal("collected_amount"),
                            result.getTimestamp("collected_at").toLocalDateTime(), remittedPaymentId,
                            remittedAssignmentId, result.getBigDecimal("remitted_amount"),
                            remittedAt == null ? null : remittedAt.toLocalDateTime()));
                }
                return List.copyOf(rows);
            }
        }
    }

    /** Delivered shipments without a confirmed COD collection; no collection-date predicate exists. */
    public List<MissingCodRow> findMissingCodRows(Connection conn, Integer shipperId) throws SQLException {
        String sql = """
                SELECT s.shipment_id, s.tracking_code, a.assignment_id, a.shipper_id,
                       sh.name AS shipper_name, s.cod_amount,
                       (SELECT MAX(t.changed_at) FROM dbo.tracking_logs AS t
                        WHERE t.shipment_id = s.shipment_id AND t.new_status = 'DA_GIAO') AS delivered_at
                FROM dbo.shipments AS s
                JOIN dbo.assignments AS a ON a.shipment_id = s.shipment_id
                    AND a.status = 'COMPLETED' AND a.end_reason = 'DELIVERED'
                JOIN dbo.shippers AS sh ON sh.shipper_id = a.shipper_id
                WHERE s.status = 'DA_GIAO' AND s.cod_amount > 0
                  AND NOT EXISTS (SELECT 1 FROM dbo.payments AS c
                                  WHERE c.shipment_id = s.shipment_id
                                    AND c.transaction_type = 'COD_COLLECTED')
                  AND (? IS NULL OR a.shipper_id = ?)
                ORDER BY s.shipment_id
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            if (shipperId == null) {
                statement.setNull(1, Types.INTEGER);
                statement.setNull(2, Types.INTEGER);
            } else {
                statement.setInt(1, shipperId);
                statement.setInt(2, shipperId);
            }
            try (ResultSet result = statement.executeQuery()) {
                List<MissingCodRow> rows = new ArrayList<>();
                while (result.next()) {
                    Timestamp deliveredAt = result.getTimestamp("delivered_at");
                    rows.add(new MissingCodRow(result.getInt("shipment_id"), result.getString("tracking_code"),
                            result.getInt("assignment_id"), result.getInt("shipper_id"),
                            result.getNString("shipper_name"), result.getBigDecimal("cod_amount"),
                            deliveredAt == null ? null : deliveredAt.toLocalDateTime()));
                }
                return List.copyOf(rows);
            }
        }
    }

    public List<ShipperOption> listReconciliationShippers(Connection conn) throws SQLException {
        String sql = "SELECT shipper_id, name FROM dbo.shippers ORDER BY name, shipper_id";
        try (PreparedStatement statement = conn.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            List<ShipperOption> rows = new ArrayList<>();
            while (result.next()) rows.add(new ShipperOption(result.getInt("shipper_id"), result.getNString("name")));
            return List.copyOf(rows);
        }
    }

    public record ShippingFeeRow(int shipmentId, String trackingCode, String senderName,
                                 ShipmentStatus status, BigDecimal shippingFee,
                                 Integer paymentId, PaymentMethodCode method,
                                 String referenceCode, LocalDateTime recordedAt) {
        public boolean alreadyRecorded() { return paymentId != null; }
    }

    public record CodRow(int shipmentId, String trackingCode, ShipmentStatus status,
                         BigDecimal codAmount, int deliveredAssignmentCount,
                         Integer deliveredAssignmentId, String deliveredShipperName,
                         Integer paymentId, PaymentMethodCode method,
                         String referenceCode, LocalDateTime recordedAt) {
        public boolean alreadyCollected() { return paymentId != null; }
    }

    public record PendingRemittanceRow(int shipmentId, String trackingCode, int collectedPaymentId,
                                       int assignmentId, int shipperId, String shipperName,
                                       BigDecimal amount, LocalDateTime collectedAt) { }

    public record CollectedPayment(int paymentId, int assignmentId, int assignmentShipmentId,
                                   int shipperId, BigDecimal amount, String assignmentStatus,
                                   String endReason) { }

    public record InsertedPayment(int paymentId, LocalDateTime recordedAt) { }
    public record StoredCodPayment(int paymentId, int assignmentId, BigDecimal amount) { }

    /** Eligible candidates only; the writer rechecks every condition after locking shipments. */
    public List<PendingRemittanceRow> listPendingRemittance(Connection conn, Integer shipperId)
            throws SQLException {
        String sql = """
                SELECT s.shipment_id, s.tracking_code, c.payment_id, c.assignment_id,
                       a.shipper_id, sp.name AS shipper_name, c.amount, c.recorded_at
                FROM dbo.payments AS c
                JOIN dbo.shipments AS s ON s.shipment_id = c.shipment_id
                JOIN dbo.assignments AS a ON a.assignment_id = c.assignment_id
                    AND a.shipment_id = s.shipment_id
                JOIN dbo.shippers AS sp ON sp.shipper_id = a.shipper_id
                WHERE c.transaction_type = 'COD_COLLECTED' AND s.status = 'DA_GIAO'
                  AND s.cod_amount = c.amount AND c.amount > 0
                  AND a.status = 'COMPLETED' AND a.end_reason = 'DELIVERED'
                  AND (SELECT COUNT(*) FROM dbo.assignments AS delivered
                       WHERE delivered.shipment_id = s.shipment_id
                         AND delivered.status = 'COMPLETED'
                         AND delivered.end_reason = 'DELIVERED') = 1
                  AND NOT EXISTS (SELECT 1 FROM dbo.payments AS r
                                  WHERE r.shipment_id = s.shipment_id
                                    AND r.transaction_type = 'COD_REMITTED')
                  AND (? IS NULL OR a.shipper_id = ?)
                ORDER BY a.shipper_id, c.recorded_at, s.shipment_id
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            if (shipperId == null) {
                statement.setNull(1, Types.INTEGER);
                statement.setNull(2, Types.INTEGER);
            } else {
                statement.setInt(1, shipperId);
                statement.setInt(2, shipperId);
            }
            try (ResultSet result = statement.executeQuery()) {
                List<PendingRemittanceRow> rows = new ArrayList<>();
                while (result.next()) {
                    rows.add(new PendingRemittanceRow(result.getInt("shipment_id"),
                            result.getString("tracking_code"), result.getInt("payment_id"),
                            result.getInt("assignment_id"), result.getInt("shipper_id"),
                            result.getNString("shipper_name"), result.getBigDecimal("amount"),
                            result.getTimestamp("recorded_at").toLocalDateTime()));
                }
                return List.copyOf(rows);
            }
        }
    }

    public Optional<CollectedPayment> findCollectedForRemittance(Connection conn, int shipmentId)
            throws SQLException {
        String sql = """
                SELECT c.payment_id, c.assignment_id, a.shipment_id AS assignment_shipment_id,
                       a.shipper_id, c.amount, a.status AS assignment_status, a.end_reason
                FROM dbo.payments AS c WITH (UPDLOCK, HOLDLOCK)
                JOIN dbo.assignments AS a ON a.assignment_id = c.assignment_id
                WHERE c.shipment_id = ? AND c.transaction_type = 'COD_COLLECTED'
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipmentId);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) return Optional.empty();
                return Optional.of(new CollectedPayment(result.getInt("payment_id"),
                        result.getInt("assignment_id"), result.getInt("assignment_shipment_id"),
                        result.getInt("shipper_id"), result.getBigDecimal("amount"),
                        result.getString("assignment_status"), result.getString("end_reason")));
            }
        }
    }

    public Optional<StoredCodPayment> findCodPayment(Connection conn, int shipmentId, TransactionType type)
            throws SQLException {
        String sql = "SELECT payment_id, assignment_id, amount FROM dbo.payments "
                + "WHERE shipment_id = ? AND transaction_type = ?";
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipmentId);
            statement.setString(2, type.name());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(new StoredCodPayment(result.getInt("payment_id"),
                        result.getInt("assignment_id"), result.getBigDecimal("amount"))) : Optional.empty();
            }
        }
    }

    public InsertedPayment insertCodRemitted(Connection conn, int shipmentId, int assignmentId,
                                              BigDecimal amount, PaymentMethodCode method,
                                              String referenceCode, int adminId) throws SQLException {
        if (conn.getAutoCommit()) throw new SQLException("Payment insert requires a transaction.", "25000");
        String sql = """
                INSERT INTO dbo.payments
                    (shipment_id, assignment_id, transaction_type, amount, payment_method, reference_code, admin_id)
                OUTPUT INSERTED.payment_id, INSERTED.recorded_at
                VALUES (?, ?, 'COD_REMITTED', ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipmentId);
            statement.setInt(2, assignmentId);
            statement.setBigDecimal(3, amount);
            statement.setString(4, method.name());
            if (referenceCode == null) statement.setNull(5, Types.NVARCHAR);
            else statement.setNString(5, referenceCode);
            statement.setInt(6, adminId);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) return new InsertedPayment(result.getInt(1),
                        result.getTimestamp(2).toLocalDateTime());
            }
        }
        throw new SQLException("Payment insert returned no ID.", "HY000");
    }

    /** One row per shipment; only the SHIPPING_FEE payment is joined. */
    public List<ShippingFeeRow> listShippingFeeRows(Connection conn) throws SQLException {
        String sql = """
                SELECT s.shipment_id, s.tracking_code, c.name AS sender_name, s.status,
                       s.shipping_fee, p.payment_id, p.payment_method, p.reference_code, p.recorded_at
                FROM dbo.shipments AS s
                JOIN dbo.customers AS c ON c.customer_id = s.sender_customer_id
                LEFT JOIN dbo.payments AS p
                  ON p.shipment_id = s.shipment_id AND p.transaction_type = 'SHIPPING_FEE'
                ORDER BY s.created_at DESC, s.shipment_id DESC
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            List<ShippingFeeRow> rows = new ArrayList<>();
            while (result.next()) {
                int paymentId = result.getInt("payment_id");
                Integer existingId = result.wasNull() ? null : paymentId;
                String method = result.getString("payment_method");
                Timestamp recorded = result.getTimestamp("recorded_at");
                rows.add(new ShippingFeeRow(result.getInt("shipment_id"), result.getString("tracking_code"),
                        result.getNString("sender_name"), ShipmentStatus.valueOf(result.getString("status")),
                        result.getBigDecimal("shipping_fee"), existingId,
                        method == null ? null : PaymentMethodCode.valueOf(method),
                        result.getNString("reference_code"), recorded == null ? null : recorded.toLocalDateTime()));
            }
            return List.copyOf(rows);
        } catch (SQLException e) {
            throw new SQLException("Cannot read shipping fee rows from SQL Server.",
                    e.getSQLState(), e.getErrorCode(), e);
        }
    }

    /** One row per shipment; exposes a delivered assignment only when exactly one exists. */
    public List<CodRow> listCodRows(Connection conn) throws SQLException {
        String sql = """
                WITH delivered AS (
                    SELECT a.shipment_id, COUNT(*) AS delivered_count,
                           MIN(a.assignment_id) AS assignment_id, MIN(sp.name) AS shipper_name
                    FROM dbo.assignments AS a
                    JOIN dbo.shippers AS sp ON sp.shipper_id = a.shipper_id
                    WHERE a.status = 'COMPLETED' AND a.end_reason = 'DELIVERED'
                    GROUP BY a.shipment_id
                )
                SELECT s.shipment_id, s.tracking_code, s.status, s.cod_amount,
                       COALESCE(d.delivered_count, 0) AS delivered_count,
                       CASE WHEN d.delivered_count = 1 THEN d.assignment_id END AS delivered_assignment_id,
                       CASE WHEN d.delivered_count = 1 THEN d.shipper_name END AS delivered_shipper_name,
                       p.payment_id, p.payment_method, p.reference_code, p.recorded_at
                FROM dbo.shipments AS s
                LEFT JOIN delivered AS d ON d.shipment_id = s.shipment_id
                LEFT JOIN dbo.payments AS p
                  ON p.shipment_id = s.shipment_id AND p.transaction_type = 'COD_COLLECTED'
                ORDER BY s.created_at DESC, s.shipment_id DESC
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            List<CodRow> rows = new ArrayList<>();
            while (result.next()) {
                int deliveredId = result.getInt("delivered_assignment_id");
                Integer assignmentId = result.wasNull() ? null : deliveredId;
                int paymentId = result.getInt("payment_id");
                Integer existingPaymentId = result.wasNull() ? null : paymentId;
                String method = result.getString("payment_method");
                Timestamp recorded = result.getTimestamp("recorded_at");
                rows.add(new CodRow(result.getInt("shipment_id"), result.getString("tracking_code"),
                        ShipmentStatus.valueOf(result.getString("status")), result.getBigDecimal("cod_amount"),
                        result.getInt("delivered_count"), assignmentId,
                        result.getNString("delivered_shipper_name"), existingPaymentId,
                        method == null ? null : PaymentMethodCode.valueOf(method),
                        result.getNString("reference_code"), recorded == null ? null : recorded.toLocalDateTime()));
            }
            return List.copyOf(rows);
        } catch (SQLException e) {
            throw new SQLException("Cannot read COD collection rows from SQL Server.",
                    e.getSQLState(), e.getErrorCode(), e);
        }
    }

    public boolean existsByShipmentAndType(Connection conn, int shipmentId, TransactionType type)
            throws SQLException {
        String sql = "SELECT 1 FROM dbo.payments WITH (UPDLOCK, HOLDLOCK) "
                + "WHERE shipment_id = ? AND transaction_type = ?";
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipmentId);
            statement.setString(2, type.name());
            try (ResultSet result = statement.executeQuery()) { return result.next(); }
        }
    }

    public int insertShippingFee(Connection conn, int shipmentId, BigDecimal amount,
                                 PaymentMethodCode method, String referenceCode, int adminId)
            throws SQLException {
        if (conn.getAutoCommit()) throw new SQLException("Payment insert requires a transaction.", "25000");
        String sql = """
                INSERT INTO dbo.payments
                    (shipment_id, assignment_id, transaction_type, amount, payment_method, reference_code, admin_id)
                OUTPUT INSERTED.payment_id
                VALUES (?, NULL, 'SHIPPING_FEE', ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipmentId);
            statement.setBigDecimal(2, amount);
            statement.setString(3, method.name());
            if (referenceCode == null) statement.setNull(4, Types.NVARCHAR);
            else statement.setNString(4, referenceCode);
            statement.setInt(5, adminId);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) return result.getInt(1);
            }
        } catch (SQLException e) {
            throw new SQLException("Cannot record the shipping fee in SQL Server.",
                    e.getSQLState(), e.getErrorCode(), e);
        }
        throw new SQLException("Payment insert returned no ID.", "HY000");
    }

    public int insertCodCollected(Connection conn, int shipmentId, int assignmentId, BigDecimal amount,
                                  PaymentMethodCode method, String referenceCode, int adminId)
            throws SQLException {
        if (conn.getAutoCommit()) throw new SQLException("Payment insert requires a transaction.", "25000");
        String sql = """
                INSERT INTO dbo.payments
                    (shipment_id, assignment_id, transaction_type, amount, payment_method, reference_code, admin_id)
                OUTPUT INSERTED.payment_id
                VALUES (?, ?, 'COD_COLLECTED', ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipmentId);
            statement.setInt(2, assignmentId);
            statement.setBigDecimal(3, amount);
            statement.setString(4, method.name());
            if (referenceCode == null) statement.setNull(5, Types.NVARCHAR);
            else statement.setNString(5, referenceCode);
            statement.setInt(6, adminId);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) return result.getInt(1);
            }
        } catch (SQLException e) {
            throw new SQLException("Cannot record COD collection in SQL Server.",
                    e.getSQLState(), e.getErrorCode(), e);
        }
        throw new SQLException("Payment insert returned no ID.", "HY000");
    }

    public List<PaymentRow> findByShipmentId(Connection conn, int shipmentId) throws SQLException {
        String sql = """
                SELECT payment_id, transaction_type, amount, payment_method,
                       reference_code, recorded_at, assignment_id, admin_id
                FROM dbo.payments WHERE shipment_id = ?
                ORDER BY recorded_at, payment_id
                """;
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, shipmentId);
            try (ResultSet result = statement.executeQuery()) {
                List<PaymentRow> rows = new ArrayList<>();
                while (result.next()) {
                    int assignmentId = result.getInt("assignment_id");
                    Integer historicalAssignmentId = result.wasNull() ? null : assignmentId;
                    rows.add(new PaymentRow(result.getInt("payment_id"),
                            TransactionType.valueOf(result.getString("transaction_type")),
                            result.getBigDecimal("amount"),
                            PaymentMethodCode.valueOf(result.getString("payment_method")),
                            result.getNString("reference_code"),
                            result.getTimestamp("recorded_at").toLocalDateTime(),
                            historicalAssignmentId, result.getInt("admin_id")));
                }
                return List.copyOf(rows);
            }
        } catch (SQLException e) {
            throw new SQLException("Cannot read shipment payments from SQL Server.",
                    e.getSQLState(), e.getErrorCode(), e);
        }
    }
}
