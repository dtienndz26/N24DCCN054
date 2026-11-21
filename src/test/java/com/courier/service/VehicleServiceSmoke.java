package com.courier.service;

import com.courier.factory.VehicleFactory;
import com.courier.model.*;
import com.courier.model.enums.*;
import java.lang.reflect.*;
import java.math.BigDecimal;
import java.sql.*;
import java.util.*;

/** Offline JDBC contract tests. Does not prove SQL Server locking or concurrency. */
public final class VehicleServiceSmoke {
    private static int checks;
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }
    @FunctionalInterface interface Action { void run() throws Exception; }
    private static void error(String code, Action action) throws Exception {
        try { action.run(); throw new AssertionError("Expected " + code); }
        catch (VehicleService.VehicleException e) { check(code.equals(e.getCode()), "Wrong vehicle error " + e.getCode()); }
        catch (ShipperService.ShipperException e) { check(code.equals(e.getCode()), "Wrong shipper error " + e.getCode()); }
    }
    private static BigDecimal kg(String v) { return new BigDecimal(v); }
    private static VehicleService.VehicleDraft draft(String plate, VehicleType type, String capacity) {
        return new VehicleService.VehicleDraft(plate, type, kg(capacity));
    }
    public static void main(String[] args) throws Exception {
        check(Modifier.isAbstract(Vehicle.class.getModifiers()), "Vehicle must be abstract");
        Vehicle bike = VehicleFactory.create(1,"BIKE",VehicleType.MOTORBIKE,kg("10"),VehicleStatus.ACTIVE);
        Vehicle van = VehicleFactory.create(2,"VAN",VehicleType.VAN,kg("500"),VehicleStatus.ACTIVE);
        Vehicle truck = VehicleFactory.create(3,"TRUCK",VehicleType.TRUCK,kg("1500"),VehicleStatus.ACTIVE);
        check(bike instanceof Motorbike && van instanceof Van && truck instanceof Truck, "Factory subtype");
        check(bike.getType()==VehicleType.MOTORBIKE && van.getType()==VehicleType.VAN
                && truck.getType()==VehicleType.TRUCK, "Single type truth");
        check(bike.supportsShipment(kg("10"),"STANDARD") && !bike.supportsShipment(kg("10.01"),"STANDARD"), "Bike actual capacity");
        Vehicle largerBike=VehicleFactory.create(4,"B",VehicleType.MOTORBIKE,kg("50"),VehicleStatus.ACTIVE);
        check(largerBike.supportsShipment(kg("20"),"STANDARD") && !largerBike.supportsShipment(kg("20.01"),"STANDARD"), "Bike 20kg");
        check(van.supportsShipment(kg("500"),"SAME_DAY") && !van.supportsShipment(kg("501"),"STANDARD"), "Van capacity");
        check(!truck.supportsShipment(kg("1"),"SAME_DAY") && truck.supportsShipment(kg("1500"),"EXPRESS")
                && !truck.supportsShipment(kg("1501"),"STANDARD"), "Truck policy");
        for (Vehicle v : List.of(bike,van,truck)) {
            check(!v.supportsShipment(null,"STANDARD"), "Null weight");
            check(!v.supportsShipment(kg("0"),"STANDARD"), "Zero weight");
            check(!v.supportsShipment(kg("-1"),"STANDARD"), "Negative weight");
        }
        DB db=new DB();
        VehicleService s=new VehicleService(db::open);
        ShipperService sh=new ShipperService(db::open);
        AdminSession admin=new AdminSession(1,"test");
        for (String plate : Arrays.asList(null,"","  ","A".repeat(21)))
            error("VALIDATION_ERROR", () -> s.create(plate,VehicleType.VAN,kg("1"),admin));
        for (String value : List.of("0","-1","1.234","1000000","999999.999"))
            error("VALIDATION_ERROR", () -> s.create("P",VehicleType.VAN,kg(value),admin));
        error("VALIDATION_ERROR", () -> s.create("P",null,kg("1"),admin));
        error("VALIDATION_ERROR", () -> s.create("P",VehicleType.VAN,null,admin));
        check(db.opens==0,"Validation opened JDBC");
        for(Action legacy : List.<Action>of(() -> s.list(), () -> s.create("P",VehicleType.VAN,kg("1")),
                () -> s.update(van,VehicleType.TRUCK), () -> s.deleteUnused(1))) {
            try {legacy.run();throw new AssertionError("Legacy API enabled");}
            catch(IllegalStateException | UnsupportedOperationException expected){checks++;}
        }
        check(db.opens==0,"Legacy API touched JDBC");
        Vehicle a=s.create("  van-a ",VehicleType.VAN,kg("1.230"),admin);
        check(a.getPlateNumber().equals("VAN-A") && a.getCapacityKg().equals(kg("1.23")),"Normalize create");
        Vehicle b=s.create("VAN-B",VehicleType.VAN,kg("999999.99"),admin);
        check(b.getType()==VehicleType.VAN && b.getStatus()==VehicleStatus.ACTIVE,"Created type/status");
        error("DUPLICATE_PLATE", () -> s.create("van-a",VehicleType.TRUCK,kg("2"),admin));
        db.uniqueNext=true;
        try {s.create("RACE",VehicleType.VAN,kg("2"),admin);throw new AssertionError("Unique race missing");}
        catch(VehicleService.VehicleException e){check(e.getCode().equals("DUPLICATE_PLATE")
                && e.getCause() instanceof SQLException,"SQL UNIQUE cause");}
        check(s.list(admin).size()==2,"List");
        check(s.search("",null,admin).size()==2,"Empty keyword lists all vehicles");
        check(s.search("   ",null,admin).size()==2,"Whitespace keyword lists all vehicles");
        check(s.search(null,null,admin).size()==2,"Null keyword lists all vehicles");
        check(s.search("",VehicleType.VAN,VehicleStatus.ACTIVE,admin).size()==2,
                "Type and status filters work without keyword");
        check(s.search("  ",VehicleType.TRUCK,VehicleStatus.ACTIVE,admin).isEmpty(),
                "Type filter works with whitespace keyword");
        check(s.search("",VehicleStatus.INACTIVE,admin).isEmpty(),
                "Status filter works without keyword");
        check(s.search("xe"+a.getId(),null,admin).get(0).getId()==a.getId(),"Search XE");
        check(s.search("van-a",null,admin).size()==1,"Plate search");
        check(s.search("van-a",VehicleType.VAN,VehicleStatus.ACTIVE,admin).size()==1,"Search/type/status");
        check(s.search("' OR 1=1 --",null,admin).isEmpty(),"Parameterized search");
        check(s.getById(999,admin).isEmpty() && s.getById(0,admin).isEmpty(),"Missing details");
        Vehicle changed=s.update(a.getId(),draft(" new-a ",VehicleType.TRUCK,"1.230"),a,admin);
        check(changed.getPlateNumber().equals("NEW-A") && changed instanceof Truck,"Normalize update/type");
        error("STALE_DATA", () -> s.update(a.getId(),draft("OLD",VehicleType.VAN,"1"),a,admin));
        error("VALIDATION_ERROR", () -> s.setStatus(a.getId(),null,changed,admin));
        error("DUPLICATE_PLATE", () -> s.update(a.getId(),draft("van-b",VehicleType.TRUCK,"1.23"),changed,admin));
        Vehicle maintenance=s.setStatus(a.getId(),VehicleStatus.MAINTENANCE,changed,admin);
        check(maintenance.getStatus()==VehicleStatus.MAINTENANCE,"Maintenance");
        error("STALE_DATA", () -> s.setStatus(a.getId(),VehicleStatus.INACTIVE,changed,admin));
        Vehicle inactive=s.setStatus(a.getId(),VehicleStatus.INACTIVE,maintenance,admin);
        Vehicle active=s.setStatus(a.getId(),VehicleStatus.ACTIVE,inactive,admin);
        db.activeVehicles.add(a.getId()); db.weights.put(a.getId(),kg("1"));
        for(VehicleStatus status:List.of(VehicleStatus.MAINTENANCE,VehicleStatus.INACTIVE))
            error("ACTIVE_ASSIGNMENTS", () -> s.setStatus(a.getId(),status,active,admin));
        error("ACTIVE_ASSIGNMENTS", () -> s.update(a.getId(),draft("P",VehicleType.TRUCK,"2"),active,admin));
        error("ACTIVE_ASSIGNMENTS", () -> s.update(a.getId(),draft("P",VehicleType.VAN,"1.23"),active,admin));
        Vehicle same=s.update(a.getId(),draft("RENAME",VehicleType.TRUCK,"1.23"),active,admin);
        check(same.getPlateNumber().equals("RENAME"),"Profile rename with ACTIVE");
        db.activeVehicles.clear();db.weights.clear();
        db.shippers.put(1,shipper(1,null,"ON_LEAVE",0));
        db.shippers.put(2,shipper(2,null,"ACTIVE",0));
        check(s.listAvailable(admin).size()==2,"Available vehicles");
        var assigned=sh.changeCurrentVehicle(1,b.getId(),null,admin);
        check(assigned.getVehicleId().equals(b.getId()) && !assigned.isWorking(),"ON_LEAVE may hold vehicle");
        check(s.getDetails(b.getId(),admin).orElseThrow().currentShipper().getId()==1,"Current shipper details");
        check(s.getDetails(a.getId(),admin).orElseThrow().currentShipper()==null,"Unassigned details");
        check(s.listAvailable(admin).size()==1,"Assigned vehicle excluded");
        error("VEHICLE_UNAVAILABLE", () -> sh.changeCurrentVehicle(2,b.getId(),null,admin));
        ShipperService otherService=new ShipperService(db::open);
        AdminSession otherAdmin=new AdminSession(1,"other_session");
        error("VEHICLE_UNAVAILABLE", () -> otherService.changeCurrentVehicle(2,b.getId(),null,otherAdmin));
        error("STALE_DATA", () -> sh.changeCurrentVehicle(1,a.getId(),null,admin));
        db.shippers.get(1).put("active_count",2);
        error("ACTIVE_ASSIGNMENTS", () -> sh.changeCurrentVehicle(1,a.getId(),b.getId(),admin));
        error("ACTIVE_ASSIGNMENTS", () -> sh.changeCurrentVehicle(1,null,b.getId(),admin));
        db.shippers.get(1).put("active_count",0);
        db.locks.clear();
        sh.changeCurrentVehicle(1,a.getId(),b.getId(),admin);
        check(db.locks.equals(List.of("S1","V"+a.getId(),"V"+b.getId())),"Parent lock ordering");
        sh.changeCurrentVehicle(1,null,a.getId(),admin);
        check(db.shippers.get(1).get("vehicle_id")==null,"Unassign NULL");
        Vehicle bNow=s.getById(b.getId(),admin).orElseThrow();
        for(VehicleStatus status:List.of(VehicleStatus.MAINTENANCE,VehicleStatus.INACTIVE)) {
            Vehicle blocked=s.setStatus(b.getId(),status,bNow,admin);
            error("VEHICLE_UNAVAILABLE", () -> sh.changeCurrentVehicle(2,b.getId(),null,admin));
            bNow=s.setStatus(b.getId(),VehicleStatus.ACTIVE,blocked,admin);
        }
        error("NOT_FOUND", () -> sh.changeCurrentVehicle(999,a.getId(),null,admin));
        error("NOT_FOUND", () -> sh.changeCurrentVehicle(2,999,null,admin));
        db.activeVehicles.add(b.getId());
        error("VEHICLE_UNAVAILABLE", () -> sh.changeCurrentVehicle(2,b.getId(),null,admin));
        db.activeVehicles.clear();
        db.uniqueNext=true;
        try {sh.changeCurrentVehicle(2,b.getId(),null,admin);throw new AssertionError("Unique link race missing");}
        catch(ShipperService.ShipperException e){check(e.getCode().equals("VEHICLE_UNAVAILABLE")
                && e.getCause() instanceof SQLException,"Link UNIQUE cause");}
        for(boolean exists:List.of(true,false)) {
            db.adminExists=exists;db.adminActive=false;
            error("SESSION_INVALID", () -> s.list(admin));
            error("SESSION_INVALID", () -> s.getById(0,admin));
            error("SESSION_INVALID", () -> s.getDetails(a.getId(),admin));
            error("SESSION_INVALID", () -> s.listAvailable(admin));
            error("SESSION_INVALID", () -> s.create("BAD",VehicleType.VAN,kg("1"),admin));
            error("SESSION_INVALID", () -> sh.changeCurrentVehicle(2,b.getId(),null,admin));
        }
        db.adminExists=true;db.adminActive=true;
        error("SESSION_INVALID", () -> s.list(null));
        AdminSession logout=new AdminSession(1,"test");logout.invalidate();
        int opens=db.opens;
        error("SESSION_INVALID", () -> s.list(logout));
        error("SESSION_INVALID", () -> sh.changeCurrentVehicle(2,b.getId(),null,logout));
        check(db.opens==opens,"Logout opened JDBC");
        String plateBefore=s.getById(a.getId(),admin).orElseThrow().getPlateNumber();
        Vehicle snapshot=s.getById(a.getId(),admin).orElseThrow();
        db.failAfterDml=true;
        try {s.update(a.getId(),draft("ROLLBACK",VehicleType.TRUCK,"1.23"),snapshot,admin);
            throw new AssertionError("Missing forced failure");}
        catch(SQLException e){check(e.getSQLState().equals("08001") && e.getErrorCode()==4060,"SQL error preserved");}
        check(s.getById(a.getId(),admin).orElseThrow().getPlateNumber().equals(plateBefore),"Vehicle DML rollback");
        db.failAfterDml=true;
        try {sh.changeCurrentVehicle(2,b.getId(),null,admin);throw new AssertionError("Missing link failure");}
        catch(SQLException e){check(e.getSQLState().equals("08001") && e.getCause()!=null,"Link SQL cause preserved");}
        check(db.shippers.get(2).get("vehicle_id")==null,"Link rollback");
        db.failCommit=true;
        try {s.create("COMMITFAIL",VehicleType.VAN,kg("2"),admin);throw new AssertionError("Missing commit failure");}
        catch(SQLException e){check(e.getSQLState().equals("40001"),"Commit error preserved");}
        check(s.search("COMMITFAIL",null,admin).isEmpty(),"Commit failure rollback");
        check(db.opens==db.closes && db.statements==0 && db.results==0,"JDBC resource leak");
        check(db.commits>0 && db.rollbacks>0,"Transaction paths not exercised");
        check(db.historyWrites==0,"Historical assignments modified");
        System.out.println("C05.2 PASS: "+checks+" assertions; JDBC mo phong, khong ket noi SQL Server.");
    }

    private static Map<String,Object> shipper(int id,Integer vehicle,String status,int count) {
        Map<String,Object> r=new HashMap<>();r.put("shipper_id",id);r.put("name","SP"+id);
        r.put("phone","0901234567");r.put("service_area",null);r.put("work_status",status);
        r.put("max_active_shipments",5);r.put("vehicle_id",vehicle);r.put("active_count",count);return r;
    }
    private static Map<Integer,Map<String,Object>> copy(Map<Integer,Map<String,Object>> rows) {
        Map<Integer,Map<String,Object>> result=new LinkedHashMap<>();
        rows.forEach((id,row)->result.put(id,new HashMap<>(row)));return result;
    }
    private static final class DB {
        Map<Integer,Map<String,Object>> vehicles=new LinkedHashMap<>(),shippers=new LinkedHashMap<>();
        Set<Integer> activeVehicles=new HashSet<>();Map<Integer,BigDecimal> weights=new HashMap<>();
        List<String> locks=new ArrayList<>();
        boolean adminActive=true,adminExists=true,uniqueNext,failAfterDml,failCommit;
        int opens,closes,statements,results,commits,rollbacks,nextId=1,historyWrites;
        Connection open(){opens++;return (Connection)Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{Connection.class},new Conn(this));}
    }
    private static final class Conn implements InvocationHandler {
        final DB db;Map<Integer,Map<String,Object>> vehicles,shippers;boolean tx,wrote,closed;int generated;
        Conn(DB db){this.db=db;vehicles=copy(db.vehicles);shippers=copy(db.shippers);}
        public Object invoke(Object proxy,Method method,Object[] a)throws Throwable {
            return switch(method.getName()) {
                case "prepareStatement" -> {db.statements++;yield Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{PreparedStatement.class},new Stmt(this,(String)a[0]));}
                case "setAutoCommit" -> {tx=!(Boolean)a[0];yield null;}
                case "setTransactionIsolation" -> {if((Integer)a[0]!=Connection.TRANSACTION_SERIALIZABLE)throw new AssertionError("Isolation differs from C04");yield null;}
                case "commit" -> {if(!tx)throw new AssertionError("Commit without tx");if(db.failCommit){db.failCommit=false;throw new SQLException("Forced commit failure","40001",1205);}db.vehicles=copy(vehicles);db.shippers=copy(shippers);db.commits++;yield null;}
                case "rollback" -> {db.rollbacks++;vehicles=copy(db.vehicles);shippers=copy(db.shippers);yield null;}
                case "close" -> {if(!closed){db.closes++;closed=true;}yield null;}
                case "isClosed" -> closed;
                default -> throw new UnsupportedOperationException("Connection."+method.getName());
            };
        }
    }
    private static final class Stmt implements InvocationHandler {
        final Conn c;final String sql;final Map<Integer,Object> p=new HashMap<>();boolean closed;
        Stmt(Conn c,String sql){this.c=c;this.sql=sql.replaceAll("\\s+"," ").trim();}
        private Object result(List<Map<String,Object>> rows){c.db.results++;return Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{ResultSet.class},new RS(c.db,rows));}
        private Object query()throws SQLException {
            DB db=c.db;List<Map<String,Object>> out=new ArrayList<>();
            if(c.wrote&&db.failAfterDml){db.failAfterDml=false;throw new SQLException("Forced read after DML","08001",4060);}
            if(sql.contains("dbo.admins")){if(db.adminExists)out.add(Map.of("is_active",db.adminActive));}
            else if(sql.contains("SUM(s.weight_kg)")){out.add(Map.of("#1",db.weights.getOrDefault(p.get(1),kg("0"))));}
            else if(sql.startsWith("SELECT assignment_id")){if(db.activeVehicles.contains(p.get(1)))out.add(Map.of("assignment_id",1));}
            else if(sql.startsWith("SELECT shipper_id FROM dbo.shippers")){
                for(var r:c.shippers.values())if(Objects.equals(r.get("vehicle_id"),p.get(1)))out.add(Map.of("#1",r.get("shipper_id")));
            } else if(sql.startsWith("SELECT s.shipper_id")) {
                if(sql.contains("UPDLOCK")){if(!c.tx||!sql.contains("HOLDLOCK"))throw new AssertionError("Unprotected shipper lock");db.locks.add("S"+p.get(1));}
                var r=c.shippers.get(p.get(1));if(r!=null)out.add(r);
            } else if(sql.startsWith("SELECT vehicle_id FROM dbo.vehicles WHERE plate_number")) {
                for(var r:c.vehicles.values())if(r.get("plate_number").equals(p.get(1))&&!r.get("vehicle_id").equals(p.get(2)))out.add(r);
            } else if(sql.contains("FROM dbo.vehicles")) {
                boolean byId=sql.contains("WHERE vehicle_id = ?");
                if(sql.contains("UPDLOCK")){if(!c.tx||!sql.contains("HOLDLOCK"))throw new AssertionError("Unprotected vehicle lock");db.locks.add("V"+p.get(1));}
                for(var r:c.vehicles.values()) {
                    if(byId&&!Objects.equals(r.get("vehicle_id"),p.get(1)))continue;
                    int index=1;
                    if(sql.contains("CHARINDEX")){
                        String key=((String)p.get(1)).toUpperCase(Locale.ROOT);
                        // SQL Server returns CHARINDEX('', value) = 0; Java contains("") would hide this regression.
                        if(key.isEmpty()||(!("XE"+r.get("vehicle_id")).contains(key)
                                &&!((String)r.get("plate_number")).contains(key)))continue;
                        index=3;
                    }
                    if(sql.contains("AND vehicle_type = ?")&&!Objects.equals(r.get("vehicle_type"),p.get(index++)))continue;
                    if(sql.contains("AND status = ?")&&!Objects.equals(r.get("status"),p.get(index)))continue;
                    if(sql.contains("NOT EXISTS")){
                        if(!r.get("status").equals("ACTIVE")||db.activeVehicles.contains(r.get("vehicle_id")))continue;
                        if(c.shippers.values().stream().anyMatch(s->Objects.equals(s.get("vehicle_id"),r.get("vehicle_id"))))continue;
                    }
                    out.add(r);
                }
            } else throw new AssertionError("Unsupported read: "+sql);
            return result(out);
        }
        private int update()throws SQLException {
            if(!c.tx)throw new AssertionError("DML before setAutoCommit(false)");
            if(sql.contains("dbo.assignments")||sql.contains("dbo.shipments")||sql.contains("tracking_logs")){c.db.historyWrites++;throw new AssertionError("History DML");}
            if(c.db.uniqueNext){c.db.uniqueNext=false;throw new SQLException("Forced UNIQUE race","23000",2627);}
            if(sql.startsWith("INSERT INTO dbo.vehicles")){
                c.generated=c.db.nextId++;Map<String,Object> r=new HashMap<>();r.put("vehicle_id",c.generated);
                r.put("plate_number",p.get(1));r.put("vehicle_type",p.get(2));r.put("capacity_kg",p.get(3));r.put("status",p.get(4));
                c.vehicles.put(c.generated,r);c.wrote=true;return 1;
            }
            if(sql.startsWith("UPDATE dbo.vehicles")){
                var r=c.vehicles.get(p.get(5));if(r==null)return 0;
                r.put("plate_number",p.get(1));r.put("vehicle_type",p.get(2));r.put("capacity_kg",p.get(3));r.put("status",p.get(4));c.wrote=true;return 1;
            }
            if(sql.startsWith("UPDATE dbo.shippers SET vehicle_id")){
                var r=c.shippers.get(p.get(2));if(r==null)return 0;
                if(p.get(1)!=null&&c.shippers.values().stream().anyMatch(s->!s.get("shipper_id").equals(p.get(2))&&Objects.equals(s.get("vehicle_id"),p.get(1))))throw new SQLException("Unique vehicle owner","23000",2601);
                r.put("vehicle_id",p.get(1));c.wrote=true;return 1;
            }
            throw new AssertionError("Unexpected DML "+sql);
        }
        public Object invoke(Object proxy,Method m,Object[] a)throws Throwable {
            return switch(m.getName()) {
                case "setString","setInt","setBigDecimal" -> {p.put((Integer)a[0],a[1]);yield null;}
                case "setNull" -> {p.put((Integer)a[0],null);yield null;}
                case "executeQuery" -> query();
                case "executeUpdate" -> update();
                case "getGeneratedKeys" -> result(List.of(Map.of("#1",c.generated)));
                case "close" -> {if(!closed){c.db.statements--;closed=true;}yield null;}
                default -> throw new UnsupportedOperationException("Statement."+m.getName());
            };
        }
    }
    private static final class RS implements InvocationHandler {
        final DB db;final List<Map<String,Object>> rows;int at=-1;boolean wasNull,closed;
        RS(DB db,List<Map<String,Object>> rows){this.db=db;this.rows=rows;}
        public Object invoke(Object proxy,Method m,Object[] a) {
            String name=m.getName();
            if(name.equals("next"))return ++at<rows.size();
            if(name.equals("close")){if(!closed){db.results--;closed=true;}return null;}
            if(name.equals("wasNull"))return wasNull;
            Object key=a[0] instanceof Integer?"#"+a[0]:a[0];Object value=rows.get(at).get(key);wasNull=value==null;
            return switch(name){case "getInt" -> value==null?0:((Number)value).intValue();case "getBoolean" -> Boolean.TRUE.equals(value);
                case "getString","getNString" -> value==null?null:value.toString();case "getBigDecimal" -> value;
                default -> throw new UnsupportedOperationException("ResultSet."+name);};
        }
    }
}
