package com.courier.dao;

import com.courier.factory.VehicleFactory;
import com.courier.model.Vehicle;
import com.courier.model.enums.*;
import java.sql.*;
import java.util.*;
import java.math.BigDecimal;

public class VehicleDAO {
    private Vehicle map(ResultSet r) throws SQLException {
        return VehicleFactory.create(
                r.getInt("vehicle_id"),
                r.getString("plate_number"),
                VehicleType.valueOf(r.getString("vehicle_type")),
                r.getBigDecimal("capacity_kg"),
                VehicleStatus.valueOf(r.getString("status"))
        );
    }

    public List<Vehicle> findAll(Connection c) throws SQLException {
        List<Vehicle> list = new ArrayList<>();
        String sql = """
                SELECT *
                FROM dbo.vehicles
                ORDER BY vehicle_id
                """;
        try (PreparedStatement p = c.prepareStatement(sql);
             ResultSet r = p.executeQuery()) {
            while (r.next()) {
                list.add(map(r));
            }
        }
        return list;
    }

    public Vehicle lockById(Connection c, int id) throws SQLException {
        String sql = """
                SELECT *
                FROM dbo.vehicles WITH (UPDLOCK, HOLDLOCK)
                WHERE vehicle_id = ?
                """;
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setInt(1, id);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? map(r) : null;
            }
        }
    }

    public int insert(
            Connection c,
            String plate,
            VehicleType type,
            BigDecimal capacity,
            VehicleStatus status
    ) throws SQLException {
        String sql = """
                INSERT INTO dbo.vehicles
                    (plate_number, vehicle_type, capacity_kg, status)
                VALUES (?, ?, ?, ?)
                """;
        try (PreparedStatement p = c.prepareStatement(
                sql, Statement.RETURN_GENERATED_KEYS)) {
            p.setString(1, plate);
            p.setString(2, type.name());
            p.setBigDecimal(3, capacity);
            p.setString(4, status.name());
            p.executeUpdate();
            try (ResultSet r = p.getGeneratedKeys()) {
                if (r.next()) {
                    return r.getInt(1);
                }
            }
        }
        throw new SQLException("Không lấy được vehicle_id.");
    }

    public void update(
            Connection c,
            Vehicle v,
            VehicleType type
    ) throws SQLException {
        String sql = """
                UPDATE dbo.vehicles
                SET plate_number = ?,
                    vehicle_type = ?,
                    capacity_kg = ?,
                    status = ?
                WHERE vehicle_id = ?
                """;
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setString(1, v.getPlateNumber());
            p.setString(2, type.name());
            p.setBigDecimal(3, v.getCapacityKg());
            p.setString(4, v.getStatus().name());
            p.setInt(5, v.getId());
            if (p.executeUpdate() != 1) {
                throw new SQLException("Không tìm thấy phương tiện.");
            }
        }
    }

    public void deleteUnused(Connection c, int id) throws SQLException {
        String sql = """
                DELETE FROM dbo.vehicles
                WHERE vehicle_id = ?
                  AND NOT EXISTS (
                      SELECT 1
                      FROM dbo.assignments
                      WHERE vehicle_id = ?
                  )
                  AND NOT EXISTS (
                      SELECT 1
                      FROM dbo.shippers
                      WHERE vehicle_id = ?
                  )
                """;
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setInt(1, id);
            p.setInt(2, id);
            p.setInt(3, id);
            if (p.executeUpdate() != 1) {
                throw new SQLException(
                        "Không thể xóa xe đang/đã được sử dụng "
                        + "hoặc không tồn tại."
                );
            }
        }
    }

    public int currentShipperCount(Connection c, int id)
            throws SQLException {
        String sql = """
                SELECT COUNT(*)
                FROM dbo.shippers
                WHERE vehicle_id = ?
                """;
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setInt(1, id);
            try (ResultSet r = p.executeQuery()) {
                r.next();
                return r.getInt(1);
            }
        }
    }

    public boolean hasActiveAssignments(Connection c, int id)
            throws SQLException {
        String sql = """
                SELECT CASE
                    WHEN EXISTS (
                        SELECT 1
                        FROM dbo.assignments
                        WHERE vehicle_id = ?
                          AND status = 'ACTIVE'
                    )
                    THEN 1
                    ELSE 0
                END
                """;
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setInt(1, id);
            try (ResultSet r = p.executeQuery()) {
                r.next();
                return r.getBoolean(1);
            }
        }
    }

    public BigDecimal activeWeight(Connection c, int id)
            throws SQLException {
        String sql = """
                SELECT COALESCE(SUM(s.weight_kg), 0)
                FROM dbo.assignments a
                JOIN dbo.shipments s
                    ON s.shipment_id = a.shipment_id
                WHERE a.vehicle_id = ?
                  AND a.status = 'ACTIVE'
                """;
        try (PreparedStatement p = c.prepareStatement(sql)) {
            p.setInt(1, id);
            try (ResultSet r = p.executeQuery()) {
                r.next();
                return r.getBigDecimal(1);
            }
        }
    }
}
