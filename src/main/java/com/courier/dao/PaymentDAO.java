package com.courier.dao;

import com.courier.model.ShipmentDetail.PaymentRow;
import com.courier.model.enums.PaymentMethodCode;
import com.courier.model.enums.TransactionType;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Read-only payment history for S05; the caller owns the Connection. */
public final class PaymentDAO {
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
