package com.courier.model.enums;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Manual B06 check; no framework, JDBC connection or database mutation. */
public final class CommonEnumsSmoke {
    private static int codes;
    private static int domains;

    public static void main(String[] args) throws Exception {
        Path root = args.length == 0 ? Path.of(".") : Path.of(args[0]);
        String sql = Files.readString(root.resolve("sql/01_schema.sql"));
        Map<String, Class<?>> enums = new LinkedHashMap<>();
        verify(enums, ShipmentStatus.class, "CHO_PHAN_CONG DA_PHAN_CONG DA_LAY_HANG DANG_GIAO DA_GIAO GIAO_THAT_BAI CHO_HOAN_HANG DA_HOAN_HANG DA_HUY",
                sql, "CK_shipments_status:status", "CK_tracking_logs_old_status:old_status", "CK_tracking_logs_new_status:new_status");
        verify(enums, AssignmentStatus.class, "ACTIVE CLOSED COMPLETED", sql, "CK_assignments_lifecycle:status");
        verify(enums, AssignmentEndReason.class, "UNASSIGNED CANCELED DELIVERED RETURNED", sql, "CK_assignments_lifecycle:end_reason");
        verify(enums, TransactionType.class, "SHIPPING_FEE COD_COLLECTED COD_REMITTED", sql,
                "CK_payments_transaction_type:transaction_type", "CK_payments_assignment:transaction_type");
        verify(enums, PaymentMethodCode.class, "CASH BANK_TRANSFER E_WALLET", sql, "CK_payments_method:payment_method");
        verify(enums, ServiceCode.class, "STANDARD EXPRESS SAME_DAY", sql, "CK_service_types_code:service_code");
        verify(enums, VehicleType.class, "MOTORBIKE VAN TRUCK", sql, "CK_vehicles_type:vehicle_type");
        verify(enums, VehicleStatus.class, "ACTIVE MAINTENANCE INACTIVE", sql, "CK_vehicles_status:status");
        verify(enums, ShipperWorkStatus.class, "ACTIVE ON_LEAVE", sql, "CK_shippers_work_status:work_status");
        try {
            AssignmentEndReason.valueOf("CANCELLED");
            throw new IllegalStateException("Misspelled CANCELLED must be rejected.");
        } catch (IllegalArgumentException expected) {
            // The approved code is CANCELED.
        }
        checkDeclarations(root.resolve("src/main/java"), enums);
        System.out.printf("B06 PASS: %d unique enums, %d exact codes, %d SQL domains; values/name/valueOf and invalid codes checked.%n",
                enums.size(), codes, domains);
    }

    private static <E extends Enum<E>> void verify(Map<String, Class<?>> enums, Class<E> type,
                                                  String expected, String sql, String... mappings) throws Exception {
        String[] names = expected.split(" ");
        E[] values = type.getEnumConstants(); // The same constants exposed by values().
        check(Arrays.equals(names, Arrays.stream(values).map(Enum::name).toArray(String[]::new)),
                type.getSimpleName() + " codes differ from the approved list.");
        check(Arrays.equals(values, (Object[]) type.getMethod("values").invoke(null)), "values() differs.");
        for (E value : values) {
            check(Enum.valueOf(type, value.name()) == value, "valueOf/name round-trip failed.");
            check(value.toString().equals(value.name()), "toString must retain the database code.");
        }
        check(type.getMethod("toString").getDeclaringClass() == Enum.class, "Do not override toString.");
        try {
            Enum.valueOf(type, "INVALID_CODE");
            throw new IllegalStateException("Invalid code was accepted.");
        } catch (IllegalArgumentException expectedFailure) {
            // Invalid database codes must not silently map to a default value.
        }
        Set<String> expectedSet = Set.of(names);
        for (String mapping : mappings) {
            String[] parts = mapping.split(":");
            check(expectedSet.equals(sqlCodes(sql, parts[0], parts[1])), "SQL domain differs: " + mapping);
            domains++;
        }
        enums.put(type.getSimpleName(), type);
        codes += values.length;
        System.out.println("PASS " + type.getSimpleName() + ": " + values.length + " codes");
    }

    /** Extracts only = and IN literals for the requested column in a named CHECK. */
    private static Set<String> sqlCodes(String sql, String constraint, String column) {
        var block = Pattern.compile("ADD CONSTRAINT " + Pattern.quote(constraint) + "\\b(.*?);", Pattern.DOTALL).matcher(sql);
        check(block.find(), "Missing CHECK " + constraint);
        var predicates = Pattern.compile("\\b" + Pattern.quote(column)
                + "\\s*(?:=\\s*'([A-Z_]+)'|IN\\s*\\(([^)]*)\\))").matcher(block.group(1));
        Set<String> found = new HashSet<>();
        while (predicates.find()) {
            if (predicates.group(1) != null) found.add(predicates.group(1));
            else {
                var literal = Pattern.compile("'([A-Z_]+)'").matcher(predicates.group(2));
                while (literal.find()) found.add(literal.group(1));
            }
        }
        check(!found.isEmpty(), "No domain found for " + constraint + ":" + column);
        return found;
    }

    private static void checkDeclarations(Path source, Map<String, Class<?>> expected) throws IOException {
        Map<String, Integer> declarations = new LinkedHashMap<>();
        try (var paths = Files.walk(source)) {
            for (Path path : paths.filter(p -> p.toString().endsWith(".java")).toList()) {
                String text = Files.readString(path).replaceAll("(?s)/\\*.*?\\*/|//[^\\r\\n]*", "");
                var matches = Pattern.compile("\\benum\\s+(\\w+)\\s*\\{").matcher(text);
                while (matches.find()) {
                    String name = matches.group(1);
                    check(expected.containsKey(name), "Unexpected enum definition: " + path);
                    check(text.contains("package com.courier.model.enums;"), "Enum in wrong package: " + path);
                    declarations.merge(name, 1, Integer::sum);
                }
            }
        }
        check(declarations.keySet().equals(expected.keySet()), "Missing enum declarations.");
        check(declarations.values().stream().allMatch(n -> n == 1), "Duplicate enum declarations.");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
