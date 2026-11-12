package com.courier.config;

import com.microsoft.sqlserver.jdbc.SQLServerDataSource;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Properties;

/** Opens a new connection owned by the caller. Never logs connection secrets. */
public final class ConnectionFactory {
    private ConnectionFactory() { }

    public static Connection getConnection() throws SQLException {
        String configuredPath = System.getenv("COURIER_DB_CONFIG");
        Path path;
        try {
            path = Path.of(configuredPath == null ? "config.properties" : configuredPath);
        } catch (RuntimeException e) {
            throw new SQLException("Invalid COURIER_DB_CONFIG file path.", "HY000", e);
        }
        Properties config = new Properties();
        if (Files.exists(path)) {
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                config.load(reader);
            } catch (IOException | IllegalArgumentException e) {
                throw new SQLException("Cannot read the local JDBC configuration file.", "HY000", e);
            }
        } else if (configuredPath != null) {
            throw new SQLException("COURIER_DB_CONFIG file does not exist.", "HY000");
        }
        SQLServerDataSource source = new SQLServerDataSource();
        source.setServerName(required(config, "server"));
        source.setPortNumber(number(config, "port", "1433", 1, 65535));
        source.setDatabaseName(required(config, "database"));
        source.setEncrypt(Boolean.toString(flag(config, "encrypt", "true")));
        source.setTrustServerCertificate(flag(config, "trustServerCertificate", "false"));
        source.setLoginTimeout(number(config, "loginTimeout", "5", 1, 120));
        source.setApplicationName("Courier-B05-JDBC");
        boolean integrated = flag(config, "integratedSecurity", "true");
        source.setIntegratedSecurity(integrated);
        if (integrated) {
            source.setAuthenticationScheme("NativeAuthentication");
        } else {
            source.setUser(required(config, "username"));
            source.setPassword(required(config, "password"));
        }
        try {
            return source.getConnection();
        } catch (SQLException e) {
            throw new SQLException("SQL Server connection failed. Check host/port, database, TLS and "
                    + (integrated ? "Windows permissions and matching JDBC auth DLL." : "SQL login credentials."),
                    e.getSQLState(), e.getErrorCode(), e);
        }
    }

    private static String value(Properties config, String key, String fallback) {
        String environment = System.getenv("COURIER_DB_" + key.replaceAll("([a-z])([A-Z])", "$1_$2").toUpperCase(java.util.Locale.ROOT));
        return environment != null ? environment : config.getProperty("db." + key, fallback);
    }

    private static String required(Properties config, String key) throws SQLException {
        String result = value(config, key, "");
        if (result.isBlank() || result.startsWith("YOUR_")) {
            throw new SQLException("Missing JDBC setting: db." + key + " (or COURIER_DB_* environment value).", "HY000");
        }
        return result;
    }

    private static boolean flag(Properties config, String key, String fallback) throws SQLException {
        String result = value(config, key, fallback).trim();
        if (!result.equalsIgnoreCase("true") && !result.equalsIgnoreCase("false")) {
            throw new SQLException("JDBC setting db." + key + " must be true or false.", "HY000");
        }
        return Boolean.parseBoolean(result);
    }

    private static int number(Properties config, String key, String fallback, int min, int max) throws SQLException {
        try {
            int result = Integer.parseInt(value(config, key, fallback).trim());
            if (result >= min && result <= max) return result;
        } catch (NumberFormatException ignored) {
            // Do not print supplied values.
        }
        throw new SQLException("JDBC setting db." + key + " must be an integer from " + min + " to " + max + ".", "HY000");
    }
}
