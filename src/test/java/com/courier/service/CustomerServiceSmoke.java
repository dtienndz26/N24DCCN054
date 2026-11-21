package com.courier.service;

import com.courier.model.Customer;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Manual C03.2 smoke with fake JDBC; never writes to SQL Server. */
public final class CustomerServiceSmoke {
    private static int checks;

    public static void main(String[] args) throws Exception {
        FakeDatabase database = new FakeDatabase();
        CustomerService service = new CustomerService(database::open);
        AdminSession admin = new AdminSession(7, "test_admin");
        CustomerService.CustomerDraft valid = draft("  Nguyễn Văn An  ", " 0901234567 ", "   ", "  12 Nguyễn Huệ  ");

        expect(CustomerService.VALIDATION_ERROR, "name", () -> service.create(draft(" ", "0901234567", null, "A"), admin));
        expect(CustomerService.VALIDATION_ERROR, "name", () -> service.create(draft("A", "0901234567", null, "A"), admin));
        expect(CustomerService.VALIDATION_ERROR, "name", () -> service.create(draft("A".repeat(101), "0901234567", null, "A"), admin));
        expect(CustomerService.VALIDATION_ERROR, "phone", () -> service.create(draft("An", "123", null, "A"), admin));
        expect(CustomerService.VALIDATION_ERROR, "phone", () -> service.create(draft("An", "090 1234567", null, "A"), admin));
        expect(CustomerService.VALIDATION_ERROR, "email", () -> service.create(draft("An", "0901234567", "invalid", "A"), admin));
        expect(CustomerService.VALIDATION_ERROR, "email", () -> service.create(draft("An", "0901234567", "a".repeat(146) + "@b.co", "A"), admin));
        for (String invalidEmail : List.of("a@b..com", "a@-x.com", "a@x-.com",
                "a..b@example.com", "a@.example.com", ".a@example.com", "a.@example.com")) {
            expect(CustomerService.VALIDATION_ERROR, "email",
                    () -> service.create(draft("An", "0901234567", invalidEmail, "A"), admin));
        }
        expect(CustomerService.VALIDATION_ERROR, "address", () -> service.create(draft("An", "0901234567", null, " "), admin));
        expect(CustomerService.VALIDATION_ERROR, "address", () -> service.create(draft("An", "0901234567", null, "A".repeat(256)), admin));
        check(database.opened == 0, "Invalid input opened JDBC.");

        FakeDatabase emailDatabase = new FakeDatabase();
        CustomerService emailService = new CustomerService(emailDatabase::open);
        for (String email : List.of("an.nguyen@example.com", "duc.le@example.com",
                "foo+tag@example.com", "a".repeat(145) + "@b.co")) {
            check(emailService.create(draft("An", "0901234567", " " + email + " ", "A"), admin)
                    .getEmail().equals(email), "Valid email was rejected or not trimmed.");
        }
        emailDatabase.closedResources();

        Customer first = service.create(valid, admin);
        check(first.getCustomerId() == 1 && first.getName().equals("Nguyễn Văn An"), "Insert did not normalize Unicode name.");
        check(first.getEmail() == null && first.getAddress().equals("12 Nguyễn Huệ"), "Blank email or address mapping differs.");
        check(first.isActive() && first.getCreatedAt() != null, "Database defaults were not returned.");
        check(database.transactionBegins == 1 && database.commits == 1 && database.rollbacks == 0,
                "Insert did not begin and commit exactly one transaction.");
        database.closedResources();

        Customer second = service.create(draft("Đức", "0901234567", "duc@example.com", "Huế"), admin);
        check(second.getCustomerId() == 2 && second.getPhone().equals(first.getPhone()), "Duplicate phone was rejected.");
        Customer third = service.create(draft("Trần Bình", "+84901234567", null, "Hà Nội"), admin);
        check(third.getCustomerId() == 3, "+84 phone was rejected.");
        check(service.search("", null, admin).size() == 3, "Blank search should list all customers.");
        check(service.search("", true, admin).size() == 3 && service.search("", false, admin).isEmpty(), "Status filter failed.");
        check(ids(service.search("KH1", null, admin)).equals(List.of(1)), "Derived customer code search failed.");
        check(ids(service.search("0901234567", null, admin)).equals(List.of(1, 2)), "Phone search failed.");
        check(ids(service.search("Nguyen", null, admin)).equals(List.of(1)), "Accent-insensitive name search failed.");
        check(ids(service.search("Tran", null, admin)).equals(List.of(3)), "Second accent-insensitive name search failed.");
        check(ids(service.search("d", null, admin)).equals(ids(service.search("Đ", null, admin))), "Đ/d name search differed.");
        check(service.getById(1, admin).isPresent() && service.getById(999, admin).isEmpty(), "Detail/missing ID read failed.");
        check(database.sql.stream().anyMatch(s -> s.contains("COLLATE Vietnamese_CI_AI") && s.contains("REPLACE")),
                "SQL search normalization missing.");
        service.search("x' OR 1=1", null, admin);
        check(database.sql.stream().noneMatch(s -> s.contains("x' OR 1=1")), "Search term was concatenated into SQL.");
        database.closedResources();

        Customer updated = service.update(1, draft("Nguyễn Văn Mới", "0901234567", " new@example.com ", "Địa chỉ mới"), first, admin);
        check(updated.getName().equals("Nguyễn Văn Mới") && updated.getEmail().equals("new@example.com"), "Profile update failed.");
        check(updated.isActive() && updated.getCreatedAt().equals(first.getCreatedAt()), "Profile update changed status/created_at.");
        int commitsBeforeStale = database.commits;
        int rollbacksBeforeStale = database.rollbacks;
        int lockedReadsBeforeStale = database.lockedReads;
        expect(CustomerService.STALE_DATA, null, () -> service.update(1, draft("Ghi đè", "0901234567", null, "X"), first, admin));
        check(database.commits == commitsBeforeStale && database.rollbacks == rollbacksBeforeStale + 1,
                "Stale update did not rollback.");
        check(database.lockedReads == lockedReadsBeforeStale + 1,
                "ExpectedOriginal was compared without an update/hold lock.");
        check(service.getById(1, admin).orElseThrow().getName().equals(updated.getName()), "Stale update overwrote newer data.");
        expect(CustomerService.NOT_FOUND, null, () -> service.update(999, draft("Khách mới", "0901234567", null, "X"),
                new Customer(999, "Old", "0901234567", null, "X", true, first.getCreatedAt()), admin));
        expect(CustomerService.VALIDATION_ERROR, "customerId", () -> service.update(2, valid, first, admin));

        Customer inactive = service.setActive(1, false, updated, admin);
        check(!inactive.isActive() && service.search("", false, admin).size() == 1, "Deactivation failed.");
        expect(CustomerService.STALE_DATA, null, () -> service.setActive(1, true, updated, admin));
        Customer restored = service.setActive(1, true, inactive, admin);
        check(restored.isActive() && restored.getCreatedAt().equals(first.getCreatedAt()), "Reactivation changed immutable data.");
        int noOpCommits = database.commits;
        check(service.setActive(1, true, restored, admin).isActive() && database.commits == noOpCommits + 1,
                "Idempotent status command failed.");
        database.closedResources();

        database.adminActive = false;
        int writesBeforeInactive = database.commits;
        expect(CustomerService.SESSION_INVALID, null, () -> service.create(valid, admin));
        check(database.commits == writesBeforeInactive && database.rollbacks > 0, "Inactive Admin caused a write.");
        database.adminActive = true;
        expect(CustomerService.SESSION_INVALID, null,
                () -> service.create(valid, new AdminSession(999, "missing_admin")));
        expect(CustomerService.SESSION_INVALID, null, () -> service.create(valid, null));
        new AuthenticationService().logout(admin);
        int openedBeforeInvalid = database.opened;
        expect(CustomerService.SESSION_INVALID, null, () -> service.create(valid, admin));
        expect(CustomerService.SESSION_INVALID, null, () -> service.search("", null, admin));
        check(database.opened == openedBeforeInvalid, "Invalid session opened JDBC.");
        database.closedResources();

        AdminSession activeAgain = new AdminSession(7, "test_admin");
        database.failNextUpdate = true;
        int rollbackBeforeSqlError = database.rollbacks;
        try {
            service.update(1, draft("Đổi tên", "0901234567", null, "X"), restored, activeAgain);
            throw new AssertionError("SQL failure was swallowed.");
        } catch (SQLException expected) {
            check("40001".equals(expected.getSQLState()) && expected.getErrorCode() == 1205,
                    "SQLState/errorCode were lost.");
            check(expected.getCause() instanceof SQLException, "Original SQLException cause was lost.");
        }
        check(database.rollbacks == rollbackBeforeSqlError + 1, "SQL failure did not rollback.");
        check(service.getById(1, activeAgain).orElseThrow().getName().equals(restored.getName()), "SQL failure changed data.");
        database.closedResources();

        database.failNextReadAfterWrite = true;
        int commitsBeforePartialFailure = database.commits;
        int rollbacksBeforePartialFailure = database.rollbacks;
        try {
            service.update(1, draft("Đổi tên", "0901234567", null, "X"), restored, activeAgain);
            throw new AssertionError("Post-update SQL failure was swallowed.");
        } catch (SQLException expected) {
            check("40002".equals(expected.getSQLState()) && expected.getErrorCode() == 1206,
                    "Post-update SQL error details were lost.");
        }
        check(database.commits == commitsBeforePartialFailure && database.rollbacks == rollbacksBeforePartialFailure + 1,
                "A failure after DML did not explicitly rollback.");
        check(service.getById(1, activeAgain).orElseThrow().getName().equals(restored.getName()),
                "A failure after DML changed committed data.");
        database.closedResources();

        FakeDatabase readDatabase = new FakeDatabase();
        CustomerService readService = new CustomerService(readDatabase::open);
        AdminSession readAdmin = new AdminSession(7, "read_admin");
        readService.create(draft("Nguyễn Văn An", "0901234567", null, "Hà Nội"), readAdmin);
        int opensBeforeRead = readDatabase.opened;
        int adminChecksBeforeRead = readDatabase.adminReads;
        int customerQueriesBeforeRead = readDatabase.customerReads;
        check(readService.search("Nguyen", null, readAdmin).size() == 1, "Active Admin cannot search.");
        check(readDatabase.opened == opensBeforeRead + 1
                        && readDatabase.adminReads == adminChecksBeforeRead + 1
                        && readDatabase.customerReads == customerQueriesBeforeRead + 1,
                "Search did not check Admin and read customers on one connection.");
        opensBeforeRead = readDatabase.opened;
        adminChecksBeforeRead = readDatabase.adminReads;
        customerQueriesBeforeRead = readDatabase.customerReads;
        check(readService.getById(1, readAdmin).isPresent(), "Active Admin cannot read customer detail.");
        check(readDatabase.opened == opensBeforeRead + 1
                        && readDatabase.adminReads == adminChecksBeforeRead + 1
                        && readDatabase.customerReads == customerQueriesBeforeRead + 1,
                "Detail did not check Admin and read customers on one connection.");
        check(readDatabase.transactionBegins == 1, "Read operation began a write transaction.");
        readDatabase.closedResources();

        readDatabase.adminActive = false;
        customerQueriesBeforeRead = readDatabase.customerReads;
        expect(CustomerService.SESSION_INVALID, null, () -> readService.search("", null, readAdmin));
        expect(CustomerService.SESSION_INVALID, null, () -> readService.getById(1, readAdmin));
        check(readDatabase.customerReads == customerQueriesBeforeRead,
                "Inactive Admin reached customer queries.");
        readDatabase.closedResources();

        readDatabase.adminActive = true;
        AdminSession missingAdmin = new AdminSession(999, "missing_admin");
        customerQueriesBeforeRead = readDatabase.customerReads;
        expect(CustomerService.SESSION_INVALID, null, () -> readService.search("", null, missingAdmin));
        expect(CustomerService.SESSION_INVALID, null, () -> readService.getById(1, missingAdmin));
        check(readDatabase.customerReads == customerQueriesBeforeRead,
                "Missing Admin reached customer queries.");
        readDatabase.closedResources();

        new AuthenticationService().logout(readAdmin);
        opensBeforeRead = readDatabase.opened;
        expect(CustomerService.SESSION_INVALID, null, () -> readService.search("", null, readAdmin));
        expect(CustomerService.SESSION_INVALID, null, () -> readService.getById(1, readAdmin));
        expect(CustomerService.SESSION_INVALID, null, () -> readService.search("", null, null));
        expect(CustomerService.SESSION_INVALID, null, () -> readService.getById(1, null));
        check(readDatabase.opened == opensBeforeRead, "Invalid read session opened JDBC.");
        readDatabase.closedResources();

        AdminSession sqlReadAdmin = new AdminSession(7, "sql_read_admin");
        customerQueriesBeforeRead = readDatabase.customerReads;
        readDatabase.failNextAdminRead = true;
        expectAdminReadSql(() -> readService.search("", null, sqlReadAdmin));
        readDatabase.failNextAdminRead = true;
        expectAdminReadSql(() -> readService.getById(1, sqlReadAdmin));
        check(readDatabase.customerReads == customerQueriesBeforeRead,
                "Failed Admin read still queried customers.");
        check(readDatabase.transactionBegins == 1, "Failed read began a write transaction.");
        readDatabase.closedResources();
        System.out.println("C03.2 PASS: " + checks + " checks; fake JDBC only, no SQL Server writes.");
    }

    private static CustomerService.CustomerDraft draft(String name, String phone, String email, String address) {
        return new CustomerService.CustomerDraft(name, phone, email, address);
    }

    private static List<Integer> ids(List<Customer> rows) {
        return rows.stream().map(Customer::getCustomerId).toList();
    }

    private static void expect(String code, String field, Action action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Expected business error " + code);
        } catch (CustomerService.CustomerException expected) {
            check(code.equals(expected.getCode()) && Objects.equals(field, expected.getField()),
                    "Wrong business error code/field.");
        }
    }

    private static void expectAdminReadSql(Action action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Expected SQLException from Admin read.");
        } catch (SQLException expected) {
            check("08001".equals(expected.getSQLState()) && expected.getErrorCode() == 4060,
                    "Admin read SQLState/errorCode were lost or converted to SESSION_INVALID.");
            check(expected.getCause() instanceof SQLException, "Admin read SQLException cause was lost.");
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }

    @FunctionalInterface
    private interface Action {
        void run() throws Exception;
    }

    private static final class FakeDatabase {
        private final Map<Integer, Customer> committed = new LinkedHashMap<>();
        private final List<String> sql = new ArrayList<>();
        private int nextId = 1;
        private int opened;
        private int closed;
        private int openStatements;
        private int openResults;
        private int transactionBegins;
        private int lockedReads;
        private int adminReads;
        private int customerReads;
        private int commits;
        private int rollbacks;
        private boolean adminActive = true;
        private boolean failNextUpdate;
        private boolean failNextReadAfterWrite;
        private boolean failNextAdminRead;
        private final LocalDateTime now = LocalDateTime.of(2026, 11, 14, 12, 0);

        private Connection open() {
            opened++;
            return new FakeConnection(this).proxy();
        }

        private void closedResources() {
            check(opened == closed && openStatements == 0 && openResults == 0,
                    "JDBC connection, statement or result was leaked.");
        }
    }

    private static final class FakeConnection implements InvocationHandler {
        private final FakeDatabase db;
        private Map<Integer, Customer> rows;
        private final Set<Integer> lockedIds = new HashSet<>();
        private boolean autoCommit = true;
        private boolean adminChecked;
        private boolean wrote;
        private boolean closed;

        private FakeConnection(FakeDatabase db) {
            this.db = db;
            this.rows = new LinkedHashMap<>(db.committed);
        }

        private Connection proxy() {
            return CustomerServiceSmoke.proxy(Connection.class, this);
        }

        private void requireWriteTransaction() {
            if (autoCommit) throw new AssertionError("DML ran before setAutoCommit(false).");
        }

        @Override
        public Object invoke(Object ignored, java.lang.reflect.Method method, Object[] args) throws Throwable {
            return switch (method.getName()) {
                case "prepareStatement" -> {
                    String query = (String) args[0];
                    db.sql.add(query);
                    db.openStatements++;
                    yield new FakeStatement(this, query).proxy();
                }
                case "setAutoCommit" -> {
                    boolean requested = (Boolean) args[0];
                    if (autoCommit && !requested) db.transactionBegins++;
                    autoCommit = requested;
                    yield null;
                }
                case "commit" -> {
                    requireWriteTransaction();
                    db.committed.clear();
                    db.committed.putAll(rows);
                    db.commits++;
                    yield null;
                }
                case "rollback" -> {
                    requireWriteTransaction();
                    rows = new LinkedHashMap<>(db.committed);
                    wrote = false;
                    db.rollbacks++;
                    yield null;
                }
                case "close" -> {
                    if (!closed) { closed = true; db.closed++; }
                    yield null;
                }
                case "isClosed" -> closed;
                default -> throw new UnsupportedOperationException("Unexpected Connection call: " + method.getName());
            };
        }
    }

    private static final class FakeStatement implements InvocationHandler {
        private final FakeConnection conn;
        private final String query;
        private final Map<Integer, Object> params = new LinkedHashMap<>();
        private boolean closed;

        private FakeStatement(FakeConnection conn, String query) {
            this.conn = conn;
            this.query = query;
        }

        private PreparedStatement proxy() {
            return CustomerServiceSmoke.proxy(PreparedStatement.class, this);
        }

        @Override
        public Object invoke(Object ignored, java.lang.reflect.Method method, Object[] args) throws Throwable {
            String name = method.getName();
            if (name.startsWith("set") && args != null && args.length >= 2) {
                params.put((Integer) args[0], name.equals("setNull") ? null : args[1]);
                return null;
            }
            return switch (name) {
                case "executeQuery" -> result(query());
                case "executeUpdate" -> update();
                case "close" -> {
                    if (!closed) { closed = true; conn.db.openStatements--; }
                    yield null;
                }
                default -> throw new UnsupportedOperationException("Unexpected PreparedStatement call: " + name);
            };
        }

        private ResultSet result(List<Map<String, Object>> data) {
            conn.db.openResults++;
            return CustomerServiceSmoke.proxy(ResultSet.class, new FakeResult(conn.db, data));
        }

        private List<Map<String, Object>> query() throws SQLException {
            String normalized = query.toLowerCase(Locale.ROOT);
            if (normalized.contains("from dbo.admins")) {
                conn.db.adminReads++;
                if (conn.db.failNextAdminRead) {
                    conn.db.failNextAdminRead = false;
                    throw new SQLException("Synthetic admin read failure.", "08001", 4060);
                }
                conn.adminChecked = true;
                return Objects.equals(params.get(1), 7)
                        ? List.of(Map.of("is_active", conn.db.adminActive)) : List.of();
            }
            if (normalized.startsWith("insert into dbo.customers")) {
                conn.requireWriteTransaction();
                int id = conn.db.nextId++;
                Customer customer = new Customer(id, (String) params.get(1), (String) params.get(2),
                        (String) params.get(3), (String) params.get(4), true, conn.db.now);
                conn.rows.put(id, customer);
                conn.wrote = true;
                return List.of(row(customer));
            }
            if (normalized.contains("where customer_id = ?")) {
                if (!conn.adminChecked) throw new AssertionError("Customer read used a connection without Admin check.");
                conn.db.customerReads++;
                int id = (Integer) params.get(1);
                if (normalized.contains("with (updlock, holdlock)")) {
                    conn.requireWriteTransaction();
                    conn.lockedIds.add(id);
                    conn.db.lockedReads++;
                }
                if (conn.wrote && conn.db.failNextReadAfterWrite) {
                    conn.db.failNextReadAfterWrite = false;
                    throw new SQLException("Synthetic post-update failure.", "40002", 1206);
                }
                Customer customer = conn.rows.get(id);
                return customer == null ? List.of() : List.of(row(customer));
            }
            if (normalized.contains("from dbo.customers")) {
                if (!conn.adminChecked) throw new AssertionError("Customer search used a connection without Admin check.");
                conn.db.customerReads++;
                String keyword = String.valueOf(params.getOrDefault(1, ""));
                Boolean active = normalized.contains("is_active = ?")
                        ? (Boolean) params.get(normalized.contains("charindex") ? 4 : 1) : null;
                List<Map<String, Object>> matches = new ArrayList<>();
                for (Customer customer : conn.rows.values()) {
                    if (active != null && customer.isActive() != active) continue;
                    if (normalized.contains("charindex") && !matches(customer, keyword)) continue;
                    matches.add(row(customer));
                }
                return matches;
            }
            throw new SQLException("Unexpected fake query.");
        }

        private int update() throws SQLException {
            conn.requireWriteTransaction();
            String normalized = query.toLowerCase(Locale.ROOT);
            int id = (Integer) params.get(normalized.contains("set name = ?") ? 5 : 2);
            if (!conn.lockedIds.contains(id)) {
                throw new AssertionError("Customer DML ran without prior UPDLOCK, HOLDLOCK read.");
            }
            if (conn.db.failNextUpdate) {
                conn.db.failNextUpdate = false;
                throw new SQLException("Synthetic database failure.", "40001", 1205);
            }
            if (normalized.contains("set name = ?")) {
                Customer old = conn.rows.get(id);
                if (old == null) return 0;
                conn.rows.put(id, new Customer(id, (String) params.get(1), (String) params.get(2),
                        (String) params.get(3), (String) params.get(4), old.isActive(), old.getCreatedAt()));
                conn.wrote = true;
                return 1;
            }
            if (normalized.contains("set is_active = ?")) {
                Customer old = conn.rows.get(id);
                if (old == null) return 0;
                conn.rows.put(id, new Customer(id, old.getName(), old.getPhone(), old.getEmail(),
                        old.getAddress(), (Boolean) params.get(1), old.getCreatedAt()));
                conn.wrote = true;
                return 1;
            }
            throw new SQLException("Unexpected fake update.");
        }

        private static boolean matches(Customer c, String keyword) {
            String normalized = fold(keyword);
            return ("KH" + c.getCustomerId()).toLowerCase(Locale.ROOT).contains(keyword.toLowerCase(Locale.ROOT))
                    || c.getPhone().contains(keyword) || fold(c.getName()).contains(normalized);
        }

        private static String fold(String value) {
            return Normalizer.normalize(value.replace('Đ', 'D').replace('đ', 'd'), Normalizer.Form.NFD)
                    .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
        }
    }

    private static final class FakeResult implements InvocationHandler {
        private final FakeDatabase db;
        private final List<Map<String, Object>> data;
        private int index = -1;
        private boolean closed;

        private FakeResult(FakeDatabase db, List<Map<String, Object>> data) {
            this.db = db;
            this.data = data;
        }

        @Override
        public Object invoke(Object ignored, java.lang.reflect.Method method, Object[] args) {
            return switch (method.getName()) {
                case "next" -> ++index < data.size();
                case "getInt" -> ((Number) value(args)).intValue();
                case "getString", "getNString" -> (String) value(args);
                case "getBoolean" -> (Boolean) value(args);
                case "getTimestamp" -> Timestamp.valueOf((LocalDateTime) value(args));
                case "close" -> {
                    if (!closed) { closed = true; db.openResults--; }
                    yield null;
                }
                default -> throw new UnsupportedOperationException("Unexpected ResultSet call: " + method.getName());
            };
        }

        private Object value(Object[] args) {
            return data.get(index).get((String) args[0]);
        }
    }

    private static Map<String, Object> row(Customer c) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("customer_id", c.getCustomerId());
        values.put("name", c.getName());
        values.put("phone", c.getPhone());
        values.put("email", c.getEmail());
        values.put("address", c.getAddress());
        values.put("is_active", c.isActive());
        values.put("created_at", c.getCreatedAt());
        return values;
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }
}
