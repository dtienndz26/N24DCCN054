package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.AdminDAO;
import com.courier.dao.CustomerDAO;
import com.courier.model.Customer;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/** Customer rules and write transactions; Swing code never owns a JDBC connection. */
public final class CustomerService {
    public static final String VALIDATION_ERROR = "VALIDATION_ERROR";
    public static final String SESSION_INVALID = "SESSION_INVALID";
    public static final String NOT_FOUND = "NOT_FOUND";
    public static final String STALE_DATA = "STALE_DATA";

    private static final Pattern PHONE = Pattern.compile("(?:0[0-9]{9}|\\+84[0-9]{9})");
    // A practical form rule: dots separate nonempty local parts; domain labels cannot start/end with '-'.
    private static final Pattern EMAIL = Pattern.compile(
            "[A-Za-z0-9_%+-]+(?:\\.[A-Za-z0-9_%+-]+)*@"
                    + "[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?"
                    + "(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)*\\.[A-Za-z]{2,}");
    private final CustomerDAO customers = new CustomerDAO();
    private final AdminDAO admins = new AdminDAO();
    private final ConnectionProvider connections;

    public CustomerService() {
        this(ConnectionFactory::getConnection);
    }

    // Allows transaction and error tests without writing to a project database.
    CustomerService(ConnectionProvider connections) {
        this.connections = Objects.requireNonNull(connections);
    }

    /** Blank/null keyword matches every customer; null active includes both statuses. */
    public List<Customer> search(String keyword, Boolean active, AdminSession session)
            throws SQLException, CustomerException {
        requireSession(session);
        try (Connection conn = connections.open()) {
            if (!session.isValid() || !admins.isActiveById(conn, session.getAdminId())) {
                throw error(SESSION_INVALID, null, "Phiên Admin không còn hợp lệ.");
            }
            return customers.search(conn, keyword == null ? "" : keyword.trim(), active);
        }
    }

    public Optional<Customer> getById(int customerId, AdminSession session)
            throws SQLException, CustomerException {
        requireSession(session);
        try (Connection conn = connections.open()) {
            if (!session.isValid() || !admins.isActiveById(conn, session.getAdminId())) {
                throw error(SESSION_INVALID, null, "Phiên Admin không còn hợp lệ.");
            }
            if (customerId <= 0) return Optional.empty();
            return customers.findById(conn, customerId);
        }
    }

    public Customer create(CustomerDraft draft, AdminSession session) throws SQLException, CustomerException {
        requireSession(session);
        CustomerDraft valid = normalize(draft);
        return write(session, conn -> customers.insert(conn, valid.name(), valid.phone(),
                valid.email(), valid.address()));
    }

    public Customer update(int customerId, CustomerDraft draft, Customer expectedOriginal,
                           AdminSession session) throws SQLException, CustomerException {
        requireSession(session);
        requireSnapshot(customerId, expectedOriginal);
        CustomerDraft valid = normalize(draft);
        return write(session, conn -> {
            Customer current = lockedCurrent(conn, customerId, expectedOriginal);
            requireOne(customers.updateProfile(conn, customerId, valid.name(), valid.phone(),
                    valid.email(), valid.address()));
            return customers.findById(conn, current.getCustomerId())
                    .orElseThrow(() -> new SQLException("Updated customer row is missing.", "HY000"));
        });
    }

    public Customer setActive(int customerId, boolean active, Customer expectedOriginal,
                              AdminSession session) throws SQLException, CustomerException {
        requireSession(session);
        requireSnapshot(customerId, expectedOriginal);
        return write(session, conn -> {
            Customer current = lockedCurrent(conn, customerId, expectedOriginal);
            if (current.isActive() == active) return current;
            requireOne(customers.setActive(conn, customerId, active));
            return customers.findById(conn, customerId)
                    .orElseThrow(() -> new SQLException("Updated customer row is missing.", "HY000"));
        });
    }

    private Customer lockedCurrent(Connection conn, int customerId, Customer expected)
            throws SQLException, CustomerException {
        Customer current = customers.lockById(conn, customerId)
                .orElseThrow(() -> error(NOT_FOUND, null, "Không tìm thấy khách hàng."));
        if (!sameSnapshot(current, expected)) {
            throw error(STALE_DATA, null, "Hồ sơ khách hàng đã thay đổi. Vui lòng tải lại.");
        }
        return current;
    }

    private Customer write(AdminSession session, WriteAction action) throws SQLException, CustomerException {
        try (Connection conn = connections.open()) {
            conn.setAutoCommit(false);
            try {
                if (!session.isValid() || !admins.isActiveById(conn, session.getAdminId())) {
                    throw error(SESSION_INVALID, null, "Phiên Admin không còn hợp lệ.");
                }
                Customer result = action.run(conn);
                conn.commit();
                return result;
            } catch (SQLException | CustomerException | RuntimeException failure) {
                try {
                    conn.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }
        }
    }

    private static void requireSession(AdminSession session) throws CustomerException {
        if (session == null || !session.isValid()) {
            throw error(SESSION_INVALID, null, "Phiên Admin không hợp lệ.");
        }
    }

    private static void requireSnapshot(int customerId, Customer original) throws CustomerException {
        if (customerId <= 0 || original == null || original.getCustomerId() != customerId) {
            throw error(VALIDATION_ERROR, "customerId", "Cần tải hồ sơ khách hàng trước khi sửa.");
        }
    }

    private static void requireOne(int rows) throws SQLException, CustomerException {
        if (rows == 0) throw error(STALE_DATA, null, "Hồ sơ khách hàng đã thay đổi. Vui lòng tải lại.");
        if (rows != 1) throw new SQLException("Unexpected customer update count.", "HY000");
    }

    private static boolean sameSnapshot(Customer a, Customer b) {
        return a.getCustomerId() == b.getCustomerId()
                && Objects.equals(a.getName(), b.getName())
                && Objects.equals(a.getPhone(), b.getPhone())
                && Objects.equals(a.getEmail(), b.getEmail())
                && Objects.equals(a.getAddress(), b.getAddress())
                && a.isActive() == b.isActive()
                && Objects.equals(a.getCreatedAt(), b.getCreatedAt());
    }

    private static CustomerDraft normalize(CustomerDraft draft) throws CustomerException {
        if (draft == null) throw error(VALIDATION_ERROR, null, "Thiếu thông tin khách hàng.");
        String name = trim(draft.name());
        String phone = trim(draft.phone());
        String email = trim(draft.email());
        String address = trim(draft.address());
        if (name.length() < 2 || name.length() > 100) {
            throw error(VALIDATION_ERROR, "name", "Tên khách hàng phải có từ 2 đến 100 ký tự.");
        }
        if (!PHONE.matcher(phone).matches()) {
            throw error(VALIDATION_ERROR, "phone", "Số điện thoại phải có 10 chữ số bắt đầu bằng 0 hoặc +84 và 9 chữ số.");
        }
        if (email.length() > 150 || (!email.isEmpty() && !EMAIL.matcher(email).matches())) {
            throw error(VALIDATION_ERROR, "email", "Email không đúng định dạng hoặc quá 150 ký tự.");
        }
        if (address.isEmpty() || address.length() > 255) {
            throw error(VALIDATION_ERROR, "address", "Địa chỉ phải có từ 1 đến 255 ký tự.");
        }
        return new CustomerDraft(name, phone, email.isEmpty() ? null : email, address);
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static CustomerException error(String code, String field, String message) {
        return new CustomerException(code, field, message);
    }

    public record CustomerDraft(String name, String phone, String email, String address) { }

    /** A safe business error; SQL errors continue as SQLException with their SQLState/cause. */
    public static final class CustomerException extends Exception {
        private final String code;
        private final String field;

        private CustomerException(String code, String field, String message) {
            super(message);
            this.code = code;
            this.field = field;
        }

        public String getCode() { return code; }
        public String getField() { return field; }
    }

    @FunctionalInterface
    interface ConnectionProvider {
        Connection open() throws SQLException;
    }

    @FunctionalInterface
    private interface WriteAction {
        Customer run(Connection conn) throws SQLException, CustomerException;
    }
}
