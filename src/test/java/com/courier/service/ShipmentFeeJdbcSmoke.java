package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.ServiceTypeDAO;
import com.courier.dao.ShipmentDAO;
import com.courier.model.ServiceType;
import com.courier.model.Shipment;
import com.courier.model.enums.ServiceCode;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/** Explicit read-only S02 JDBC smoke; never run automatically by Maven Verify. */
public final class ShipmentFeeJdbcSmoke {
    private static final String SERVER = "LAPTOP-ANHCCB9R";
    private static final String DATABASE = "CourierManagement_S01_Test_20261117_01";
    private static int checks;

    private ShipmentFeeJdbcSmoke() { }

    public static void main(String[] args) throws Exception {
        if (args.length != 0) throw new IllegalArgumentException("No command arguments are accepted.");
        try (Connection conn = ConnectionFactory.getConnection()) {
            requireTarget(conn);
            int adminId = activeAdminId(conn);
            List<Shipment> before = new ShipmentDAO().findAll(conn);
            check(!before.isEmpty(), "No seed shipments");
            List<ServiceType> rates = new ServiceTypeDAO().listAvailable(conn);
            check(rates.size() == 3, "Expected three active services");
            ShipmentService service = new ShipmentService();
            AdminSession session = new AdminSession(adminId, "admin_demo");
            checkQuote(service, session, rates, ServiceCode.STANDARD, "2", "30000", "0");
            checkQuote(service, session, rates, ServiceCode.EXPRESS, "2", "45000", "0");
            checkQuote(service, session, rates, ServiceCode.EXPRESS, "3", "55000", "0");
            checkQuote(service, session, rates, ServiceCode.EXPRESS, "4", "75000", "10000");
            checkQuote(service, session, rates, ServiceCode.SAME_DAY, "2", "85000", "20000");
            expect(service, session, rates, ServiceCode.SAME_DAY, "6", ShipmentService.WEIGHT_EXCEEDED);
            try {
                service.quoteFee(BigDecimal.ONE, Integer.MAX_VALUE, session);
                throw new AssertionError("Unknown service was accepted");
            } catch (ShipmentService.ShipmentException expected) {
                check(ShipmentService.NOT_FOUND.equals(expected.getCode()), "Wrong missing-service error");
            }
            session.invalidate();
            try {
                service.quoteFee(BigDecimal.ONE, rates.get(0).serviceTypeId(), session);
                throw new AssertionError("Logged-out session was accepted");
            } catch (ShipmentService.ShipmentException expected) {
                check(ShipmentService.SESSION_INVALID.equals(expected.getCode()), "Wrong session error");
            }
            check(new ShipmentDAO().findAll(conn).equals(before), "Stored shipments or fees changed");
            System.out.println("S02 JDBC read-only PASS: " + checks + " checks; database=" + DATABASE);
        }
    }

    private static void checkQuote(ShipmentService service, AdminSession session, List<ServiceType> rates,
                                   ServiceCode code, String weight, String total, String surcharge) throws Exception {
        ServiceType rate = find(rates, code);
        ShipmentService.FeeQuote quote = service.quoteFee(new BigDecimal(weight), rate.serviceTypeId(), session);
        check(quote.serviceCode() == code && quote.serviceTypeId() == rate.serviceTypeId()
                        && quote.totalFee().compareTo(new BigDecimal(total)) == 0
                        && quote.surchargeApplied().compareTo(new BigDecimal(surcharge)) == 0,
                "Wrong SQL-backed quote for " + code + "/" + weight);
    }

    private static void expect(ShipmentService service, AdminSession session, List<ServiceType> rates,
                               ServiceCode code, String weight, String expectedCode) throws Exception {
        try {
            service.quoteFee(new BigDecimal(weight), find(rates, code).serviceTypeId(), session);
            throw new AssertionError("Accepted invalid quote");
        } catch (ShipmentService.ShipmentException expected) {
            check(expectedCode.equals(expected.getCode()), "Wrong business error: " + expected.getCode());
        }
    }

    private static ServiceType find(List<ServiceType> rates, ServiceCode code) {
        return rates.stream().filter(rate -> rate.serviceCode() == code).findFirst().orElseThrow();
    }

    private static void requireTarget(Connection conn) throws SQLException {
        try (Statement statement = conn.createStatement();
             ResultSet result = statement.executeQuery(
                     "SELECT CONVERT(nvarchar(128), SERVERPROPERTY('ServerName')), DB_NAME()")) {
            check(result.next() && SERVER.equalsIgnoreCase(result.getString(1))
                    && DATABASE.equals(result.getString(2)), "Wrong SQL Server or database");
        }
    }

    private static int activeAdminId(Connection conn) throws SQLException {
        try (PreparedStatement statement = conn.prepareStatement(
                "SELECT admin_id FROM dbo.admins WHERE username = ? AND is_active = 1")) {
            statement.setString(1, "admin_demo");
            try (ResultSet result = statement.executeQuery()) {
                check(result.next(), "No active demo admin");
                int id = result.getInt(1);
                check(!result.next(), "Duplicate demo admin");
                return id;
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
}
