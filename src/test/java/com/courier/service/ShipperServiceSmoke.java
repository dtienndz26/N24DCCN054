package com.courier.service;

import com.courier.model.Shipper;
import com.courier.model.enums.ShipperWorkStatus;
import java.lang.reflect.*;
import java.sql.*;
import java.util.*;
import java.text.Normalizer;

/** Offline C04 service checks with a fake JDBC connection; NOT SQL Server acceptance. */
public final class ShipperServiceSmoke {
    private static int checks;
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        checks++;
    }
    private static void business(String code, Action action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Expected business error: " + code);
        } catch (ShipperService.ShipperException ex) {
            check(code.equals(ex.getCode()), "Wrong error code: " + ex.getCode() + " expected " + code);
        }
    }
    private static void sqlError(Action action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Expected SQLException");
        } catch (SQLException ex) {
            check("08001".equals(ex.getSQLState()), "SQLState was lost: " + ex.getSQLState());
            check(ex.getErrorCode() == 4060 && ex.getCause() instanceof SQLException,
                    "SQL error code/cause lost");
        }
    }
    @FunctionalInterface interface Action { void run() throws Exception; }
    private static ShipperService.ShipperDraft draft(String name, String phone, String area, int max) {
        return new ShipperService.ShipperDraft(name, phone, area, max);
    }
    public static void main(String[] args) throws Exception {
        check(Modifier.isAbstract(com.courier.model.Employee.class.getModifiers()),
                "Employee must be abstract according to C04 design");
        FakeDB db = new FakeDB();
        ShipperService s = new ShipperService(db::open);
        AdminSession admin = new AdminSession(7, "local_admin");
        ShipperService.ShipperDraft valid = draft(" Nguyen Van An ", " 0901234567 ", "   ", 5);

        business(ShipperService.VALIDATION_ERROR, () -> s.create(draft(" ", "0901234567", "", 5), admin));
        business(ShipperService.VALIDATION_ERROR, () -> s.create(draft("a".repeat(101), "0901234567", "", 5), admin));
        business(ShipperService.VALIDATION_ERROR, () -> s.create(draft("A", "123", "", 5), admin));
        business(ShipperService.VALIDATION_ERROR, () -> s.create(draft("A", "090 1234567", "", 5), admin));
        business(ShipperService.VALIDATION_ERROR, () -> s.create(draft("A", "0901234567", "", 0), admin));
        business(ShipperService.VALIDATION_ERROR, () -> s.create(draft("A", "0901234567", "a".repeat(101), 5), admin));
        check(db.openCount == 0, "Invalid input opened JDBC");

        Shipper a = s.create(valid, admin);
        check(a.getId() == 1 && a.getName().equals("Nguyen Van An"), "Create did not normalize name");
        check(a.getServiceArea() == null && a.getWorkStatus() == ShipperWorkStatus.ACTIVE,
                "Create did not preserve NULL/ACTIVE");
        check(a.getRemainingSlots() == 5 && a.getActiveCount() == 0, "Initial counts wrong");
        check(db.commits == 1 && db.rollbacks == 0 && db.serializableWrites == 1,
                "Create did not use serializable transaction");
        Shipper b = s.create(draft("Tran Binh", "+84901234567", "Vung Tau", 4), admin);
        check(b.getId() == 2, "Second insert failed");
        check(s.search("", null, admin).size() == 2, "Blank search failed");
        check(s.search("sp1", null, admin).get(0).getId() == 1, "SP code search failed");
        check(s.search("nguyen", null, admin).get(0).getId() == 1, "Name search failed");
        check(s.search("090123", null, admin).get(0).getId() == 1, "Phone search failed");
        check(s.search("", ShipperWorkStatus.ACTIVE, admin).size() == 2, "ACTIVE filter failed");
        check(s.getById(1, admin).isPresent() && s.getById(999, admin).isEmpty(), "Details failed");
        check(db.lockedReads == 0, "Reads unexpectedly requested write locks");

        db.activeRows.add(new HashMap<>(Map.of("shipper_id", 1, "assignment_status", "ACTIVE",
                "assignment_id", 10, "shipment_id", 20, "tracking_code", "VD20",
                "recipient_name", "Người Nhận", "delivery_address", "Hà Nội",
                "weight_kg", new java.math.BigDecimal("2.50"), "status", "GIAO_THAT_BAI",
                "vehicle_id", 3)));
        db.activeRows.get(0).put("assigned_at", Timestamp.valueOf("2026-11-15 10:00:00"));
        Map<String,Object> closedRow = new HashMap<>(db.activeRows.get(0));
        closedRow.put("assignment_status", "CLOSED");
        db.activeRows.add(closedRow);
        Map<String,Object> completedRow = new HashMap<>(closedRow);
        completedRow.put("assignment_status", "COMPLETED");
        db.activeRows.add(completedRow);
        Map<String,Object> secondActive = new HashMap<>(db.activeRows.get(0));
        secondActive.put("assignment_id", 11);
        secondActive.put("shipment_id", 21);
        secondActive.put("tracking_code", "VD21");
        db.activeRows.add(secondActive);
        Map<String,Object> otherShipper = new HashMap<>(secondActive);
        otherShipper.put("shipper_id", 2);
        otherShipper.put("shipment_id", 22);
        otherShipper.put("tracking_code", "VD22");
        db.activeRows.add(otherShipper);
        var assignments = s.getActiveShipments(1, admin);
        check(assignments.size() == 2 && assignments.get(0).shipmentId() == 20
                && assignments.get(1).shipmentId() == 21, "E06/E07: ACTIVE filter/ID wrong");
        check(assignments.get(0).recipientName().equals("Người Nhận")
                && assignments.get(0).weightKg().toPlainString().equals("2.50"), "Unicode/decimal mapping");
        check(assignments.get(0).status().name().equals("GIAO_THAT_BAI"),
                "ACTIVE assignment was excluded because delivery failed");
        check(assignments.get(0).assignedAt().equals(java.time.LocalDateTime.of(2026,11,15,10,0)),
                "Assignment time mapping");
        check(s.getActiveShipments(2, admin).get(0).trackingCode().equals("VD22"),
                "E08: Other shipper leaked assignments");
        check(s.getActiveShipments(999, admin).isEmpty(), "E05: empty ACTIVE list");
        check(s.getActiveShipments(0, admin).isEmpty(), "Invalid ID should be empty after Admin check");
        check(db.commits == 2 && db.serializableWrites == 2, "Read started a write transaction");
        db.failActiveRead = true;
        sqlError(() -> s.getActiveShipments(1, admin));
        db.failActiveRead = false;

        Shipper modified = s.update(1, draft("Nguyen Van B", "0901234567", "Ba Ria", 3), a, admin);
        check(modified.getName().equals("Nguyen Van B") && modified.getMaxActiveShipments() == 3,
                "Profile update failed");
        check(db.lockedReads > 0, "Update did not perform locked read");
        business(ShipperService.STALE_DATA,
                () -> s.update(1, draft("Overwrite", "0901234567", "", 5), a, admin));
        check(s.getById(1, admin).orElseThrow().getName().equals("Nguyen Van B"), "Stale edit overwrote data");

        db.counts.put(1, 2);
        Shipper withTwo = s.getById(1, admin).orElseThrow();
        check(withTwo.getActiveCount() == 2 && withTwo.getRemainingSlots() == 1,
                "ACTIVE assignment count/remaining slots wrong");
        business(ShipperService.CAPACITY_TOO_LOW,
                () -> s.update(1, draft("Nguyen Van B", "0901234567", "Ba Ria", 1), withTwo, admin));
        Shipper maxTwo = s.update(1, draft("Nguyen Van B", "0901234567", "Ba Ria", 2), withTwo, admin);
        check(maxTwo.getMaxActiveShipments() == 2 && maxTwo.getRemainingSlots() == 0,
                "max equals ACTIVE count should succeed");
        business(ShipperService.ACTIVE_ASSIGNMENTS,
                () -> s.setWorkStatus(1, ShipperWorkStatus.ON_LEAVE, maxTwo, admin));
        db.counts.put(1, 0);
        Shipper empty = s.getById(1, admin).orElseThrow();
        Shipper leave = s.setWorkStatus(1, ShipperWorkStatus.ON_LEAVE, empty, admin);
        check(!leave.isWorking() && s.search("", ShipperWorkStatus.ON_LEAVE, admin).size() == 1,
                "ON_LEAVE failed/filter wrong");
        Shipper active = s.setWorkStatus(1, ShipperWorkStatus.ACTIVE, leave, admin);
        check(active.isWorking(), "Reactivation failed");
        business(ShipperService.STALE_DATA,
                () -> s.setWorkStatus(1, ShipperWorkStatus.ON_LEAVE, leave, admin));

        // Headless table-sort / model row mapping check (partial C04-T19).
        System.setProperty("java.awt.headless", "true");
        List<Shipper> rowsForUi = s.search("", null, admin);
        int opensBeforePanel = db.openCount;
        final int[] sortedId = {-1};
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            try {
                com.courier.ui.ShipperPanel panel = new com.courier.ui.ShipperPanel(s, admin);
                Method show = panel.getClass().getDeclaredMethod("showShippers", List.class);
                show.setAccessible(true);
                show.invoke(panel, rowsForUi);
                java.lang.reflect.Field tableField = panel.getClass().getDeclaredField("table");
                tableField.setAccessible(true);
                javax.swing.JTable table = (javax.swing.JTable) tableField.get(panel);
                table.getRowSorter().setSortKeys(List.of(
                        new javax.swing.RowSorter.SortKey(1, javax.swing.SortOrder.DESCENDING)));
                table.getRowSorter().allRowsChanged();
                table.setRowSelectionInterval(0, 0);
                Method selected = panel.getClass().getDeclaredMethod("selectedShipper");
                selected.setAccessible(true);
                sortedId[0] = ((Shipper) selected.invoke(panel)).getId();
            } catch (Exception error) {
                throw new RuntimeException(error);
            }
        });
        check(sortedId[0] == 2, "Selected wrong ID after table sort");
        check(db.openCount == opensBeforePanel,
                "Constructing ShipperPanel performed an eager DB query");

        int commitsBefore = db.commits;
        db.failNextUpdatedRead = true;
        sqlError(() -> s.update(1, draft("Should Rollback", "0901234567", "Ba Ria", 2), active, admin));
        check(db.commits == commitsBefore && db.rollbacks > 0, "Read-after-DML failure not rolled back");
        check(s.getById(1, admin).orElseThrow().getName().equals("Nguyen Van B"),
                "Data changed despite transaction rollback");

        // A refresh uses a new Connection after commit. Its failure must not undo/retry the write.
        int rowsBeforeInsert = db.committed.size();
        int commitsBeforeInsert = db.commits;
        Shipper inserted = s.create(draft("E02 Saved Insert", "0901234599", "", 5), admin);
        db.failSearch = true;
        sqlError(() -> s.search("", null, admin));
        db.failSearch = false;
        check(db.committed.size() == rowsBeforeInsert + 1 && db.commits == commitsBeforeInsert + 1,
                "E02: refresh retried INSERT");
        check(s.search("E02 Saved Insert", null, admin).size() == 1
                && s.getById(inserted.getId(), admin).isPresent(), "E02: manual refresh could not recover");
        Shipper fresh = s.getById(1, admin).orElseThrow();
        int commitsBeforeRefresh = db.commits;
        Shipper saved = s.update(1, draft("Saved Before Refresh", "0901234567", "Ba Ria", 2), fresh, admin);
        db.failSearch = true;
        sqlError(() -> s.search("", null, admin));
        db.failSearch = false;
        check(db.commits == commitsBeforeRefresh + 1
                && s.getById(saved.getId(), admin).orElseThrow().getName().equals("Saved Before Refresh"),
                "Refresh failure retried/undid committed write");
        Shipper beforeStatus = s.getById(saved.getId(), admin).orElseThrow();
        int commitsBeforeStatus = db.commits;
        s.setWorkStatus(beforeStatus.getId(), ShipperWorkStatus.ON_LEAVE, beforeStatus, admin);
        db.failSearch = true;
        sqlError(() -> s.search("", null, admin));
        db.failSearch = false;
        check(db.commits == commitsBeforeStatus + 1
                && !s.getById(beforeStatus.getId(), admin).orElseThrow().isWorking(),
                "E03: refresh retried/undid status write");
        db.activeAdmin = false;
        business(ShipperService.SESSION_INVALID, () -> s.create(valid, admin));
        business(ShipperService.SESSION_INVALID, () -> s.search("", null, admin));
        business(ShipperService.SESSION_INVALID, () -> s.getById(0, admin));
        business(ShipperService.SESSION_INVALID, () -> s.getActiveShipments(1, admin));
        business(ShipperService.SESSION_INVALID, () -> s.getActiveShipments(0, admin));
        business(ShipperService.SESSION_INVALID, () -> s.getActiveShipments(1, null));
        db.activeAdmin = true;
        db.adminExists = false;
        business(ShipperService.SESSION_INVALID, () -> s.getActiveShipments(1, admin));
        db.adminExists = true;
        admin.invalidate();
        int opensBefore = db.openCount;
        business(ShipperService.SESSION_INVALID, () -> s.create(valid, admin));
        business(ShipperService.SESSION_INVALID, () -> s.getById(1, admin));
        business(ShipperService.SESSION_INVALID, () -> s.getActiveShipments(1, admin));
        check(db.openCount == opensBefore, "Logged-out session opened JDBC");
        check(db.openCount == db.closeCount && db.statementsOpen == 0 && db.resultsOpen == 0,
                "JDBC resources not closed");
        System.out.println("C04 offline Service smoke PASS: " + checks + " assertions; simulated JDBC only.");
    }

    private static final class Row {
        int id, max; String name, phone, area; String status; Integer vehicleId;
        Row(int id, String name, String phone, String area, String status, int max, Integer vehicleId) {
            this.id=id; this.name=name; this.phone=phone; this.area=area; this.status=status;
            this.max=max; this.vehicleId=vehicleId;
        }
        Row copy() { return new Row(id, name, phone, area, status, max, vehicleId); }
        Map<String,Object> asMap(int count) {
            Map<String,Object> map = new HashMap<>();
            map.put("shipper_id",id); map.put("name",name); map.put("phone",phone);
            map.put("service_area",area); map.put("work_status",status);
            map.put("max_active_shipments",max); map.put("vehicle_id",vehicleId);
            map.put("active_count",count);
            return map;
        }
    }
    private static LinkedHashMap<Integer,Row> copy(Map<Integer,Row> old) {
        LinkedHashMap<Integer,Row> result = new LinkedHashMap<>();
        old.forEach((id,r) -> result.put(id,r.copy())); return result;
    }
    private static final class FakeDB {
        LinkedHashMap<Integer,Row> committed = new LinkedHashMap<>();
        final Map<Integer,Integer> counts = new HashMap<>();
        boolean activeAdmin = true;
        boolean adminExists = true;
        boolean failNextUpdatedRead;
        boolean failActiveRead;
        boolean failSearch;
        final List<Map<String,Object>> activeRows = new ArrayList<>();
        int nextId = 1, openCount, closeCount, lockedReads, commits, rollbacks,
                serializableWrites, statementsOpen, resultsOpen;
        Connection open() {
            openCount++;
            return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{Connection.class}, new Conn(this));
        }
    }
    private static final class Conn implements InvocationHandler {
        final FakeDB db; LinkedHashMap<Integer,Row> rows; boolean wrote;
        Conn(FakeDB db) { this.db=db; rows=copy(db.committed); }
        public Object invoke(Object proxy, Method m, Object[] a) throws Throwable {
            switch(m.getName()) {
                case "prepareStatement" -> {
                    db.statementsOpen++;
                    return Proxy.newProxyInstance(getClass().getClassLoader(),
                            new Class<?>[]{PreparedStatement.class}, new Stmt(this,(String)a[0]));
                }
                case "setTransactionIsolation" -> {
                    if (((Integer)a[0]) == Connection.TRANSACTION_SERIALIZABLE) db.serializableWrites++;
                    return null;
                }
                case "setAutoCommit" -> { return null; }
                case "commit" -> { db.committed=copy(rows); db.commits++; return null; }
                case "rollback" -> { db.rollbacks++; rows=copy(db.committed); return null; }
                case "close" -> { db.closeCount++; return null; }
                case "isClosed" -> { return false; }
                case "toString" -> { return "C04 fake connection"; }
            }
            throw new UnsupportedOperationException("Connection."+m.getName());
        }
    }
    private static final class Stmt implements InvocationHandler {
        final Conn conn; final String sql; final Map<Integer,Object> p = new HashMap<>();
        Stmt(Conn conn,String sql) { this.conn=conn; this.sql=sql; }
        private static String norm(String s) {
            if (s==null) return "";
            String x=s.replace((char)0x0110,'D').replace((char)0x0111,'d');
            return Normalizer.normalize(x,Normalizer.Form.NFD)
                    .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        }
        private Object query() throws SQLException {
            FakeDB db=conn.db;
            List<Map<String,Object>> list=new ArrayList<>();
            if (sql.contains("SELECT is_active FROM dbo.admins")) {
                if (db.adminExists && Objects.equals(p.get(1),7)) list.add(Map.of("is_active",db.activeAdmin));
            } else if (sql.contains("JOIN dbo.shipments s")) {
                if (db.failActiveRead) throw new SQLException("Forced ACTIVE read failure", "08001", 4060);
                if (!sql.contains("a.shipper_id = ? AND a.status = 'ACTIVE'"))
                    throw new AssertionError("Missing parameterized shipper/ACTIVE filters");
                for (Map<String,Object> row : db.activeRows) {
                    if (Objects.equals(row.get("shipper_id"), p.get(1))
                            && "ACTIVE".equals(row.get("assignment_status"))) list.add(row);
                }
            } else if (sql.contains("INSERT INTO dbo.shippers")) {
                int id=db.nextId++;
                Row r=new Row(id,(String)p.get(1),(String)p.get(2),(String)p.get(3),"ACTIVE",
                        (Integer)p.get(4),null);
                conn.rows.put(id,r); conn.wrote=true;
                list.add(r.asMap(0));
            } else if (sql.contains("FROM dbo.shippers s")) {
                if (db.failSearch && !sql.contains("s.shipper_id = ?"))
                    throw new SQLException("Refresh failure after committed write", "08001", 4060);
                if (conn.wrote && db.failNextUpdatedRead) {
                    db.failNextUpdatedRead=false;
                    throw new SQLException("Forced read failure after DML", "08001", 4060);
                }
                if (sql.contains("UPDLOCK")) db.lockedReads++;
                boolean byId=sql.contains("s.shipper_id = ?");
                boolean term=sql.contains("CHARINDEX(");
                boolean status=sql.contains("s.work_status = ?");
                for (Row r:conn.rows.values()) {
                    if (byId && r.id != ((Integer)p.get(1))) continue;
                    if (!byId && term) {
                        String k=norm((String)p.get(1));
                        if (!norm("SP"+r.id).contains(k) && !norm(r.phone).contains(k)
                                && !norm(r.name).contains(k)) continue;
                    }
                    if (status && !r.status.equals(p.get(term?4:1))) continue;
                    list.add(r.asMap(db.counts.getOrDefault(r.id,0)));
                }
            } else throw new SQLException("Unsupported query: "+sql);
            db.resultsOpen++;
            return Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ResultSet.class},
                    new RS(db,list));
        }
        private int update() throws SQLException {
            if (sql.contains("SET name = ?")) {
                int id=(Integer)p.get(5); Row r=conn.rows.get(id);
                if(r==null) return 0;
                r.name=(String)p.get(1); r.phone=(String)p.get(2); r.area=(String)p.get(3);
                r.max=(Integer)p.get(4); conn.wrote=true; return 1;
            }
            if (sql.contains("SET work_status = ?")) {
                int id=(Integer)p.get(2); Row r=conn.rows.get(id);
                if(r==null) return 0;
                r.status=(String)p.get(1); conn.wrote=true; return 1;
            }
            throw new SQLException("Unsupported update: "+sql);
        }
        public Object invoke(Object proxy,Method m,Object[] a) throws Throwable {
            String n=m.getName();
            switch(n) {
                case "setString", "setNString", "setInt" -> {p.put((Integer)a[0],a[1]);return null;}
                case "setNull" -> {p.put((Integer)a[0],null);return null;}
                case "executeQuery" -> {return query();}
                case "executeUpdate" -> {return update();}
                case "close" -> {conn.db.statementsOpen--;return null;}
                case "toString" -> {return "C04 fake stmt";}
            }
            throw new UnsupportedOperationException("Statement."+n);
        }
    }
    private static final class RS implements InvocationHandler {
        final FakeDB db; final List<Map<String,Object>> rows;
        int at=-1; boolean wasNull;
        RS(FakeDB db,List<Map<String,Object>> rows) {this.db=db;this.rows=rows;}
        public Object invoke(Object proxy, Method m, Object[] a) throws Throwable {
            String n=m.getName();
            switch(n) {
                case "next" -> {return ++at<rows.size();}
                case "close" -> {db.resultsOpen--;return null;}
                case "wasNull" -> {return wasNull;}
                case "getBigDecimal", "getTimestamp" -> {return rows.get(at).get(a[0]);}
                case "getString", "getNString", "getInt", "getBoolean" -> {
                    Object value=rows.get(at).get(a[0]); wasNull=value==null;
                    if (n.equals("getInt")) return value==null?0:((Number)value).intValue();
                    if (n.equals("getBoolean")) return value!=null&&(Boolean)value;
                    return value==null?null:value.toString();
                }
                case "toString" -> {return "C04 fake resultset";}
            }
            throw new UnsupportedOperationException("ResultSet."+n);
        }
    }
}
