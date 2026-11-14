package com.courier.service;

import at.favre.lib.crypto.bcrypt.BCrypt;
import com.courier.config.ConnectionFactory;
import com.courier.dao.AdminDAO;
import com.courier.model.Admin;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLDataException;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Optional;

/** Verifies application accounts; SQL Server credentials remain in ConnectionFactory. */
public final class AuthenticationService {
    private final AdminDAO adminDAO = new AdminDAO();
    private final ConnectionProvider connections;

    public AuthenticationService() {
        this(ConnectionFactory::getConnection);
    }

    // Allows an independent JDBC test without changing the database configuration.
    AuthenticationService(ConnectionProvider connections) {
        this.connections = connections;
    }

    /** Invalidates only the supplied in-memory session; repeated logout needs no JDBC. */
    public void logout(AdminSession session) {
        if (session != null) session.invalidate();
    }

    /**
     * Takes ownership of password and clears it on every exit, including errors.
     * Returns empty for invalid input, unknown/inactive accounts or a wrong password.
     * @throws SQLDataException if the stored password hash is invalid or unsupported
     * @throws SQLException if opening, querying or closing the connection fails
     */
    public Optional<AdminSession> login(String username, char[] password) throws SQLException {
        try {
            if (username == null || password == null || password.length == 0 || password.length > 72) {
                return Optional.empty();
            }
            String normalizedUsername = username.trim();
            if (normalizedUsername.isEmpty() || normalizedUsername.length() > 50 || !fitsBcrypt(password)) {
                return Optional.empty();
            }

            Optional<Admin> account;
            try (Connection conn = connections.open()) {
                account = adminDAO.findByUsername(conn, normalizedUsername);
            }
            if (account.isEmpty() || !account.get().isActive()) {
                return Optional.empty();
            }
            Admin admin = account.get();
            if (!verifyPassword(password, admin.getPasswordHash())) {
                return Optional.empty();
            }
            return Optional.of(new AdminSession(admin.getAdminId(), admin.getUsername()));
        } finally {
            if (password != null) Arrays.fill(password, '\0');
        }
    }

    private static boolean fitsBcrypt(char[] password) {
        ByteBuffer encoded = StandardCharsets.UTF_8.encode(CharBuffer.wrap(password));
        try {
            return encoded.remaining() <= 72;
        } finally {
            // The encoder returns a heap buffer; wipe the temporary UTF-8 copy too.
            Arrays.fill(encoded.array(), (byte) 0);
        }
    }

    private static boolean verifyPassword(char[] password, String hash) throws SQLDataException {
        if (hash == null) {
            throw new SQLDataException("Stored admin password hash is invalid or unsupported.", "22000");
        }
        try {
            BCrypt.Result result = BCrypt.verifyer().verify(password, hash);
            if (!result.validFormat) {
                throw new SQLDataException("Stored admin password hash is invalid or unsupported.", "22000");
            }
            return result.verified;
        } catch (IllegalArgumentException e) {
            // BCrypt diagnostics may include stored data; do not retain that message/cause.
            throw new SQLDataException("Stored admin password hash is invalid or unsupported.", "22000");
        }
    }

    @FunctionalInterface
    interface ConnectionProvider {
        Connection open() throws SQLException;
    }
}
