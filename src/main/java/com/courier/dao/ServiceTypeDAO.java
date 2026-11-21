package com.courier.dao;

import com.courier.model.ServiceType;
import com.courier.model.enums.ServiceCode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Reads the single service price table. The caller owns the Connection. */
public final class ServiceTypeDAO {
    private static final String COLUMNS = "service_type_id, service_code, name, base_fee, "
            + "extra_kg_fee, surcharge_amount, surcharge_threshold_kg, max_weight_kg, is_active";

    public List<ServiceType> listAvailable(Connection conn) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM dbo.service_types WHERE is_active = 1 ORDER BY service_type_id";
        List<ServiceType> services = new ArrayList<>();
        try (PreparedStatement statement = conn.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) services.add(read(result));
            return List.copyOf(services);
        } catch (SQLException e) {
            throw dbError("Cannot read available services from SQL Server.", e);
        }
    }

    /** Includes inactive services so historical shipments retain their service names. */
    public List<ServiceType> listAll(Connection conn) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM dbo.service_types ORDER BY service_type_id";
        List<ServiceType> services = new ArrayList<>();
        try (PreparedStatement statement = conn.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) services.add(read(result));
            return List.copyOf(services);
        } catch (SQLException e) {
            throw dbError("Cannot read services from SQL Server.", e);
        }
    }

    /** Includes inactive rows so the caller can distinguish missing from inactive services. */
    public Optional<ServiceType> findById(Connection conn, int serviceTypeId) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM dbo.service_types WHERE service_type_id = ?";
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, serviceTypeId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(read(result)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw dbError("Cannot read the service from SQL Server.", e);
        }
    }

    /** Holds the rate row while ShipmentService verifies and stores the final fee. */
    public Optional<ServiceType> lockRateById(Connection conn, int serviceTypeId) throws SQLException {
        String sql = "SELECT " + COLUMNS
                + " FROM dbo.service_types WITH (UPDLOCK, HOLDLOCK) WHERE service_type_id = ?";
        try (PreparedStatement statement = conn.prepareStatement(sql)) {
            statement.setInt(1, serviceTypeId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(read(result)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw dbError("Cannot lock the service rate in SQL Server.", e);
        }
    }

    private static ServiceType read(ResultSet result) throws SQLException {
        return new ServiceType(result.getInt("service_type_id"),
                ServiceCode.valueOf(result.getString("service_code")), result.getNString("name"),
                result.getBigDecimal("base_fee"), result.getBigDecimal("extra_kg_fee"),
                result.getBigDecimal("surcharge_amount"), result.getBigDecimal("surcharge_threshold_kg"),
                result.getBigDecimal("max_weight_kg"), result.getBoolean("is_active"));
    }

    private static SQLException dbError(String message, SQLException cause) {
        return new SQLException(message, cause.getSQLState(), cause.getErrorCode(), cause);
    }
}
