package com.courier.service;

import at.favre.lib.crypto.bcrypt.BCrypt;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLDataException;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Optional;

/** Independent C01.3/C01.5 smoke; real BCrypt and fake JDBC, never connects to SQL Server. */
public final class AuthenticationServiceSmoke {
    // Public pyca/bcrypt 5.0.0 test vector, unrelated to the B04 account:
    // https://github.com/pyca/bcrypt/blob/5.0.0/tests/test_bcrypt.py
    private static final String PUBLIC_PASSWORD = "Kk4DQuMMfZL9o";
    private static final String PUBLIC_HASH = "$2b$04$cVWp4XaNU8a4v1uMRum2SO026BWLIoQMD/TXg5uZV.0P.uO8m3YEm";
    private static int checks;

    public static void main(String[] args) throws Exception {
        Fixture success = new Fixture(PUBLIC_HASH);
        AdminSession session = login(success, " fixture_user ", PUBLIC_PASSWORD).orElseThrow();
        check(session.getAdminId() == 37 && session.getUsername().equals("fixture_user") && session.isValid(), "Session identity differs from DAO data.");
        check(success.boundUsername.equals("fixture_user"), "Username was not trimmed.");
        check(success.connectionClosed && success.statementClosed && success.resultClosed, "Successful login leaked JDBC resources.");
        check(login(new Fixture(PUBLIC_HASH), "fixture_user", "wrong-public-password").isEmpty(), "Wrong password accepted.");

        Fixture missing = new Fixture(PUBLIC_HASH);
        missing.found = false;
        check(login(missing, "unknown_user", PUBLIC_PASSWORD).isEmpty() && missing.connectionClosed, "Unknown account accepted or connection leaked.");
        Fixture inactive = new Fixture("invalid hash must not be verified for an inactive account");
        inactive.active = false;
        check(login(inactive, "fixture_user", PUBLIC_PASSWORD).isEmpty() && inactive.connectionClosed, "Inactive account accepted.");

        for (String username : new String[]{null, "", "   ", "x".repeat(51)}) {
            Fixture invalid = new Fixture(PUBLIC_HASH);
            check(login(invalid, username, PUBLIC_PASSWORD).isEmpty() && invalid.opens == 0, "Invalid username reached JDBC.");
        }
        for (String password : new String[]{null, "", "x".repeat(73), "\u00e9".repeat(37)}) {
            Fixture invalid = new Fixture(PUBLIC_HASH);
            check(login(invalid, "fixture_user", password).isEmpty() && invalid.opens == 0, "Invalid password reached JDBC or was truncated.");
        }

        char[] spaced = " public C01 fixture ".toCharArray();
        String cost12Hash;
        try {
            cost12Hash = BCrypt.with(BCrypt.Version.VERSION_2B).hashToString(12, spaced);
        } finally {
            Arrays.fill(spaced, '\0');
        }
        check(cost12Hash.startsWith("$2b$12$"), "Fixture is not BCrypt 2b/cost12.");
        check(login(new Fixture(cost12Hash), "fixture_user", " public C01 fixture ").isPresent(), "Password spaces were altered.");
        check(login(new Fixture(cost12Hash), "fixture_user", "public C01 fixture").isEmpty(), "Trimmed password accepted.");

        for (String password : new String[]{"x".repeat(71), "x".repeat(72), "\u00e9".repeat(36)}) {
            char[] chars = password.toCharArray();
            String hash;
            try {
                hash = BCrypt.with(BCrypt.Version.VERSION_2B).hashToString(4, chars);
            } finally {
                Arrays.fill(chars, '\0');
            }
            check(login(new Fixture(hash), "fixture_user", password).isPresent(), "Valid UTF-8 boundary password rejected.");
        }

        for (String hash : new String[]{null, "", "not-a-bcrypt-hash", PUBLIC_HASH.replace("$04$", "$03$")}) {
            Fixture corrupt = new Fixture(hash);
            SQLDataException error = expect(SQLDataException.class, () -> login(corrupt, "fixture_user", PUBLIC_PASSWORD));
            check("22000".equals(error.getSQLState()) && error.getCause() == null, "Hash error classification or diagnostics unsafe.");
            check(error.getMessage().equals("Stored admin password hash is invalid or unsupported."), "Hash error message is not sanitized.");
            check(corrupt.connectionClosed && corrupt.statementClosed && corrupt.resultClosed, "Corrupt hash leaked JDBC resources.");
        }

        SQLException jdbcFailure = new SQLException("synthetic JDBC failure", "08001", 4321);
        AuthenticationService disconnected = new AuthenticationService(() -> { throw jdbcFailure; });
        char[] failedPassword = PUBLIC_PASSWORD.toCharArray();
        SQLException openError = expect(SQLException.class, () -> disconnected.login("fixture_user", failedPassword));
        check(openError == jdbcFailure, "Connection error was swallowed or changed.");
        checkWiped(failedPassword);
        Fixture queryFailure = new Fixture(PUBLIC_HASH);
        queryFailure.queryFailure = jdbcFailure;
        SQLException queryError = expect(SQLException.class, () -> login(queryFailure, "fixture_user", PUBLIC_PASSWORD));
        check(queryError.getCause() == jdbcFailure && queryError.getErrorCode() == 4321, "DAO error context lost.");
        check(queryFailure.connectionClosed && queryFailure.statementClosed, "Query failure leaked resources.");
        Fixture closeFailure = new Fixture(PUBLIC_HASH);
        closeFailure.closeFailure = jdbcFailure;
        check(expect(SQLException.class, () -> login(closeFailure, "fixture_user", PUBLIC_PASSWORD)) == jdbcFailure, "Connection close failure was treated as authentication success.");

        check(AdminSession.class.getConstructors().length == 0, "UI can directly construct a session.");
        for (var field : AdminSession.class.getDeclaredFields()) {
            check(field.getName().equals("adminId") || field.getName().equals("username") || field.getName().equals("valid"), "Unexpected session data.");
            check(Modifier.isPrivate(field.getModifiers()), "Session field is exposed.");
        }
        check(!Modifier.isPublic(AdminSession.class.getDeclaredMethod("invalidate").getModifiers()), "UI can invalidate sessions directly.");
        AuthenticationService offline = new AuthenticationService(() -> {
            throw new AssertionError("Logout must not open a JDBC connection.");
        });
        offline.logout(session);
        check(!session.isValid(), "Logout did not invalidate the session.");
        offline.logout(session);
        offline.logout(null);
        check(!session.isValid(), "Repeated logout changed the old session.");
        AdminSession newer = login(new Fixture(PUBLIC_HASH), "fixture_user", PUBLIC_PASSWORD).orElseThrow();
        check(newer != session && newer.isValid(), "Login after logout did not create a fresh valid session.");
        offline.logout(session);
        check(newer.isValid(), "Logging out an old session invalidated the new one.");
        offline.logout(newer);
        check(!newer.isValid(), "New session could not be logged out.");
        System.out.printf("C01.3/C01.5 PASS: %d checks; BCrypt, authentication, password wiping, JDBC errors, safe session and offline/idempotent logout. No database connection.%n", checks);
    }

    private static Optional<AdminSession> login(Fixture fixture, String username, String password) throws SQLException {
        char[] chars = password == null ? null : password.toCharArray();
        try {
            return new AuthenticationService(fixture::open).login(username, chars);
        } finally {
            if (chars != null) checkWiped(chars);
        }
    }

    private static void checkWiped(char[] chars) {
        for (char value : chars) {
            if (value != '\0') throw new AssertionError("Password array was not wiped.");
        }
        checks++;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }

    private static <T extends Throwable> T expect(Class<T> type, CheckedAction action) throws Exception {
        try {
            action.run();
        } catch (Throwable error) {
            if (!type.isInstance(error)) throw new AssertionError("Unexpected error type.", error);
            checks++;
            return type.cast(error);
        }
        throw new AssertionError("Expected a technical failure.");
    }

    @FunctionalInterface
    private interface CheckedAction { void run() throws Exception; }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    private static final class Fixture {
        private final String hash;
        private boolean found = true, active = true, connectionClosed, statementClosed, resultClosed;
        private int opens;
        private String boundUsername;
        private SQLException queryFailure, closeFailure;

        private Fixture(String hash) { this.hash = hash; }

        private Connection open() {
            opens++;
            ResultSet rows = proxy(ResultSet.class, (p, method, args) -> switch (method.getName()) {
                case "next" -> found;
                case "getInt" -> 37;
                case "getString" -> args[0].equals("username") ? "fixture_user" : hash;
                case "getBoolean" -> active;
                case "close" -> { resultClosed = true; yield null; }
                default -> throw new AssertionError("Unexpected ResultSet operation.");
            });
            PreparedStatement statement = proxy(PreparedStatement.class, (p, method, args) -> switch (method.getName()) {
                case "setString" -> { boundUsername = (String) args[1]; yield null; }
                case "executeQuery" -> { if (queryFailure != null) throw queryFailure; yield rows; }
                case "close" -> { statementClosed = true; yield null; }
                default -> throw new AssertionError("Unexpected Statement operation.");
            });
            return proxy(Connection.class, (p, method, args) -> switch (method.getName()) {
                case "prepareStatement" -> statement;
                case "close" -> { connectionClosed = true; if (closeFailure != null) throw closeFailure; yield null; }
                default -> throw new AssertionError("Unexpected Connection operation.");
            });
        }
    }
}
