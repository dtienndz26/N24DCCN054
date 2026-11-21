package com.courier.dao;

import com.courier.factory.VehicleFactory;
import com.courier.model.Vehicle;
import com.courier.model.Shipper;
import com.courier.model.enums.VehicleType;
import com.courier.model.enums.VehicleStatus;
import java.sql.*;
import java.math.BigDecimal;
import java.util.*;

/** JDBC only. The caller owns the Connection and transaction. No physical deletion. */
public final class VehicleDAO {
    private static final String COLUMNS = "vehicle_id, plate_number, vehicle_type, capacity_kg, status";

    private Vehicle map(ResultSet r) throws SQLException {
        return VehicleFactory.create(r.getInt("vehicle_id"), r.getString("plate_number"),
                VehicleType.valueOf(r.getString("vehicle_type")), r.getBigDecimal("capacity_kg"),
                VehicleStatus.valueOf(r.getString("status")));
    }

    public List<Vehicle> findAll(Connection c) throws SQLException {
        return search(c, "", null, null);
    }

    public List<Vehicle> search(Connection c, String keyword, VehicleType type, VehicleStatus status)
            throws SQLException {
        String term = keyword == null ? "" : keyword.trim().toUpperCase(Locale.ROOT);
        String sql = "SELECT " + COLUMNS + " FROM dbo.vehicles WHERE 1=1"
                + (term.isEmpty() ? "" : " AND (CHARINDEX(?, 'XE' + CONVERT(VARCHAR(11), vehicle_id)) > 0 "
                        + "OR CHARINDEX(?, plate_number COLLATE Latin1_General_CI_AS) > 0)")
                + (type == null ? "" : " AND vehicle_type = ?")
                + (status == null ? "" : " AND status = ?") + " ORDER BY vehicle_id";
        try (PreparedStatement p = c.prepareStatement(sql)) {
            int index = 1;
            if (!term.isEmpty()) {
                p.setString(index++, term);
                p.setString(index++, term);
            }
            if (type != null) p.setString(index++, type.name());
            if (status != null) p.setString(index++, status.name());
            return list(p);
        }
    }

    private List<Vehicle> list(PreparedStatement p) throws SQLException {
        List<Vehicle> result = new ArrayList<>();
        try (ResultSet r = p.executeQuery()) {
            while (r.next()) result.add(map(r));
        }
        return List.copyOf(result);
    }

    public Optional<Vehicle> findById(Connection c, int id) throws SQLException {
        return readById(c, id, false);
    }

    /** Retains the existing DAO signature; caller must already own a transaction. */
    public Vehicle lockById(Connection c, int id) throws SQLException {
        return readById(c, id, true).orElse(null);
    }

    private Optional<Vehicle> readById(Connection c, int id, boolean lock) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM dbo.vehicles"
                + (lock ? " WITH (UPDLOCK, HOLDLOCK)" : "") + " WHERE vehicle_id = ?";
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setInt(1, id);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? Optional.of(map(r)) : Optional.empty();
            }
        }
    }

    public List<Vehicle> listAvailable(Connection c) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("""
                SELECT v.vehicle_id, v.plate_number, v.vehicle_type, v.capacity_kg, v.status
                FROM dbo.vehicles v
                WHERE v.status = 'ACTIVE'
                  AND NOT EXISTS (SELECT 1 FROM dbo.shippers s WHERE s.vehicle_id = v.vehicle_id)
                  AND NOT EXISTS (SELECT 1 FROM dbo.assignments a
                                  WHERE a.vehicle_id = v.vehicle_id AND a.status = 'ACTIVE')
                ORDER BY v.vehicle_id
                """)) {
            return list(p);
        }
    }

    public Optional<Shipper> findCurrentShipper(Connection c, int vehicleId) throws SQLException {
        Integer id = findCurrentShipperId(c, vehicleId);
        return id == null ? Optional.empty() : new ShipperDAO().findById(c, id);
    }

    public Integer findCurrentShipperId(Connection c, int vehicleId) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(
                "SELECT shipper_id FROM dbo.shippers WHERE vehicle_id = ?")) {
            p.setInt(1, vehicleId);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? r.getInt(1) : null;
            }
        }
    }

    public boolean plateExists(Connection c, String plate, int excludingId) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(
                "SELECT vehicle_id FROM dbo.vehicles WHERE plate_number = ? AND vehicle_id <> ?")) {
            p.setString(1, plate);
            p.setInt(2, excludingId);
            try (ResultSet r = p.executeQuery()) { return r.next(); }
        }
    }

    public int insert(Connection c, String plate, VehicleType type, BigDecimal capacity,
                      VehicleStatus status) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("""
                INSERT INTO dbo.vehicles (plate_number, vehicle_type, capacity_kg, status)
                VALUES (?, ?, ?, ?)
                """, Statement.RETURN_GENERATED_KEYS)) {
            p.setString(1, plate);
            p.setString(2, type.name());
            p.setBigDecimal(3, capacity);
            p.setString(4, status.name());
            if (p.executeUpdate() != 1) throw new SQLException("Unexpected vehicle insert count", "HY000");
            try (ResultSet r = p.getGeneratedKeys()) {
                if (r.next()) return r.getInt(1);
            }
        }
        throw new SQLException("Missing generated vehicle ID", "HY000");
    }

    public void update(Connection c, Vehicle v) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("""
                UPDATE dbo.vehicles SET plate_number = ?, vehicle_type = ?, capacity_kg = ?, status = ?
                WHERE vehicle_id = ?
                """)) {
            p.setString(1, v.getPlateNumber());
            p.setString(2, v.getType().name());
            p.setBigDecimal(3, v.getCapacityKg());
            p.setString(4, v.getStatus().name());
            p.setInt(5, v.getId());
            if (p.executeUpdate() != 1) throw new SQLException("Unexpected vehicle update count", "HY000");
        }
    }

    public boolean hasActiveAssignments(Connection c, int id) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(
                "SELECT assignment_id FROM dbo.assignments WHERE vehicle_id = ? AND status = 'ACTIVE'")) {
            p.setInt(1, id);
            try (ResultSet r = p.executeQuery()) { return r.next(); }
        }
    }

    public BigDecimal activeWeight(Connection c, int id) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("""
                SELECT COALESCE(SUM(s.weight_kg), 0)
                FROM dbo.assignments a JOIN dbo.shipments s ON s.shipment_id = a.shipment_id
                WHERE a.vehicle_id = ? AND a.status = 'ACTIVE'
                """)) {
            p.setInt(1, id);
            try (ResultSet r = p.executeQuery()) { r.next(); return r.getBigDecimal(1); }
        }
    }
}
