package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.ServiceTypeDAO;
import com.courier.dao.ShipmentDAO;
import com.courier.model.ServiceType;
import com.courier.model.Shipment;
import com.courier.model.enums.ServiceCode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;

/** Explicit, read-only JDBC smoke. Maven Verify compiles it but does not run it. */
public final class ShipmentReadSmoke {
    private static int checks;

    private ShipmentReadSmoke() { }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException("Pass approved server and database names (read-only).");
        }
        String expectedServer = args[0];
        String expectedDatabase = args[1];
        if (!expectedDatabase.equals("CourierManagement_Demo_01")
                && !expectedDatabase.startsWith("CourierManagement_Seed_Test_")) {
            throw new IllegalArgumentException("Use an approved extended-seed demo/test database.");
        }

        try (Connection conn = ConnectionFactory.getConnection()) {
            int adminId = verifyTargetAndAdmin(conn, expectedServer, expectedDatabase);
            int beforeShipments = count(conn, "dbo.shipments");
            int beforeTracking = count(conn, "dbo.tracking_logs");
            check(beforeShipments > 0, "No extended-seed shipments found");

            AdminSession session = new AdminSession(adminId, "admin_demo");
            ShipmentService service = new ShipmentService();
            List<Shipment> all = service.search(null, session);
            check(all.size() == beforeShipments, "Service list does not match SQL Server");
            check(new ShipmentDAO().findAll(conn).size() == beforeShipments, "DAO list differs");
            Shipment first = all.get(0);
            check(first.shipmentId() > 0 && first.trackingCode().equals("VD" + first.shipmentId()),
                    "Computed tracking code or ID mapping is wrong");
            check(first.createdAt() != null && first.status() != null, "Time/status mapping is wrong");
            check(first.weightKg().signum() > 0 && first.shippingFee().signum() > 0
                    && first.codAmount().signum() >= 0, "Decimal mapping is wrong");
            check(service.getById(first.shipmentId(), session).orElseThrow().equals(first),
                    "Find by ID differs from list");
            check(service.getById(Integer.MAX_VALUE, session).isEmpty(), "Unknown ID was found");

            ShipmentService.ShipmentFilter byCode = new ShipmentService.ShipmentFilter(
                    null, first.trackingCode().toLowerCase(), null, null, null, null);
            List<Shipment> codes = service.search(byCode, session);
            check(codes.size() == 1 && codes.get(0).shipmentId() == first.shipmentId(),
                    "Tracking code filter failed");
            ShipmentService.ShipmentFilter byId = new ShipmentService.ShipmentFilter(
                    first.shipmentId(), null, null, null, null, null);
            check(service.search(byId, session).size() == 1, "ID filter failed");
            String recipient = first.recipientName().substring(0, Math.min(3, first.recipientName().length()));
            ShipmentService.ShipmentFilter byRecipient = new ShipmentService.ShipmentFilter(
                    null, null, recipient, null, null, null);
            check(service.search(byRecipient, session).stream()
                    .anyMatch(row -> row.shipmentId() == first.shipmentId()), "Recipient filter failed");
            ShipmentService.ShipmentFilter byStatus = new ShipmentService.ShipmentFilter(
                    null, null, null, first.status(), null, null);
            List<Shipment> statuses = service.search(byStatus, session);
            check(!statuses.isEmpty() && statuses.stream().allMatch(row -> row.status() == first.status()),
                    "Status filter failed");
            LocalDate date = first.createdAt().toLocalDate();
            ShipmentService.ShipmentFilter byDay = new ShipmentService.ShipmentFilter(
                    null, null, null, null, date, date);
            check(service.search(byDay, session).stream()
                    .anyMatch(row -> row.shipmentId() == first.shipmentId()), "Inclusive date filter failed");
            ShipmentService.ShipmentFilter noMatch = new ShipmentService.ShipmentFilter(
                    Integer.MAX_VALUE, null, null, null, null, null);
            check(service.search(noMatch, session).isEmpty(), "No-match filter returned rows");
            ShipmentService.ShipmentFilter injection = new ShipmentService.ShipmentFilter(
                    null, null, "' OR 1=1 --", null, null, null);
            check(service.search(injection, session).isEmpty(), "Recipient search was not parameterized");
            expectInvalidFilter(service, session, new ShipmentService.ShipmentFilter(
                    0, null, null, null, null, null), "shipmentId");
            expectInvalidFilter(service, session, new ShipmentService.ShipmentFilter(
                    null, "INVALID", null, null, null, null), "trackingCode");
            expectInvalidFilter(service, session, new ShipmentService.ShipmentFilter(
                    null, null, null, null, date.plusDays(1), date), "dateRange");
            try {
                new ShipmentDAO().insert(conn, first.senderCustomerId(), first.recipientName(),
                        first.recipientPhone(), first.pickupAddress(), first.deliveryAddress(),
                        first.goodsDescription(), first.weightKg(), first.serviceTypeId(),
                        first.shippingFee(), first.codAmount(), first.notes());
                throw new AssertionError("INSERT accepted auto-commit without a tracking-log transaction");
            } catch (SQLException expected) {
                check("25000".equals(expected.getSQLState()), "Wrong INSERT transaction guard");
            }

            List<ServiceType> available = service.listAvailableServices(session);
            check(available.size() == countActiveServices(conn), "Available services differ from SQL Server");
            check(available.stream().allMatch(ServiceType::active), "Inactive service was listed");
            ServiceTypeDAO serviceTypes = new ServiceTypeDAO();
            for (ServiceType type : available) {
                check(serviceTypes.findById(conn, type.serviceTypeId()).orElseThrow().equals(type),
                        "ServiceType ID/rate mapping failed");
                check(type.baseFee().signum() > 0 && type.extraKgFee().signum() >= 0
                                && type.surchargeAmount().signum() >= 0 && type.maxWeightKg().signum() > 0,
                        "ServiceType decimal mapping failed");
                if (type.serviceCode() == ServiceCode.EXPRESS) {
                    check(type.surchargeThresholdKg() != null, "Express threshold was lost");
                } else {
                    check(type.surchargeThresholdKg() == null, "Nullable threshold was mapped incorrectly");
                }
            }

            new AuthenticationService().logout(session);
            try {
                service.search(null, session);
                throw new AssertionError("Logged-out session was accepted");
            } catch (ShipmentService.ShipmentException expected) {
                check(ShipmentService.SESSION_INVALID.equals(expected.getCode()),
                        "Wrong logged-out error");
            }
            check(count(conn, "dbo.shipments") == beforeShipments
                    && count(conn, "dbo.tracking_logs") == beforeTracking, "Read smoke changed row counts");
            System.out.println("S01 read-only JDBC PASS: " + checks + " checks, " + beforeShipments
                    + " shipments, " + available.size() + " active services; database=" + expectedDatabase);
        }
    }

    private static int verifyTargetAndAdmin(Connection conn, String server, String database)
            throws SQLException {
        try (Statement statement = conn.createStatement();
             ResultSet result = statement.executeQuery("""
                     SELECT CONVERT(nvarchar(128), SERVERPROPERTY('ServerName')), DB_NAME()
                     """)) {
            check(result.next() && server.equalsIgnoreCase(result.getString(1))
                    && database.equals(result.getString(2)), "Wrong SQL Server or database");
        }
        try (PreparedStatement statement = conn.prepareStatement("""
                SELECT admin_id FROM dbo.admins WHERE username = ? AND is_active = 1
                """)) {
            statement.setString(1, "admin_demo");
            try (ResultSet result = statement.executeQuery()) {
                check(result.next(), "No active demo admin");
                int id = result.getInt(1);
                check(!result.next(), "More than one demo admin");
                return id;
            }
        }
    }

    private static int count(Connection conn, String table) throws SQLException {
        // Only fixed, source-controlled table names are passed to this helper.
        try (Statement statement = conn.createStatement();
             ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            result.next();
            return result.getInt(1);
        }
    }

    private static int countActiveServices(Connection conn) throws SQLException {
        try (Statement statement = conn.createStatement();
             ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM dbo.service_types WHERE is_active = 1")) {
            result.next();
            return result.getInt(1);
        }
    }

    private static void expectInvalidFilter(ShipmentService service, AdminSession session,
                                            ShipmentService.ShipmentFilter filter, String field)
            throws Exception {
        try {
            service.search(filter, session);
            throw new AssertionError("Invalid shipment filter was accepted: " + field);
        } catch (ShipmentService.ShipmentException expected) {
            check(ShipmentService.VALIDATION_ERROR.equals(expected.getCode())
                    && field.equals(expected.getField()), "Wrong filter validation: " + field);
        }
    }
}
