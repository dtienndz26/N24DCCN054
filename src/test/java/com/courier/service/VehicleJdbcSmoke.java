package com.courier.service;

import com.courier.config.ConnectionFactory;
import com.courier.dao.ShipperDAO;
import com.courier.dao.VehicleDAO;
import com.courier.model.*;
import com.courier.model.enums.*;
import java.lang.reflect.*;
import java.math.BigDecimal;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import static com.courier.service.JdbcSmokeSupport.*;

/** Opt-in, test-database-only. No fixture creation, deletion, schema changes or GUI. */
public final class VehicleJdbcSmoke {
    private static int checks;
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);checks++;}
    /** Independent inventory oracle: no Service search/filter or baseline reuse. Caller owns Connection. */
    static List<Vehicle> readAuditVehicles(Connection c)throws SQLException {
        List<Vehicle> rows=new ArrayList<>();
        try(PreparedStatement p=c.prepareStatement("""
                SELECT vehicle_id, plate_number, vehicle_type, capacity_kg, status
                FROM dbo.vehicles ORDER BY vehicle_id
                """);ResultSet r=p.executeQuery()){
            while(r.next())rows.add(com.courier.factory.VehicleFactory.create(r.getInt("vehicle_id"),
                    r.getString("plate_number"),VehicleType.valueOf(r.getString("vehicle_type")),
                    r.getBigDecimal("capacity_kg"),VehicleStatus.valueOf(r.getString("status"))));
        }
        return List.copyOf(rows);
    }
    private static boolean sameVehicle(Vehicle a,Vehicle b){
        return a.getId()==b.getId()&&Objects.equals(a.getPlateNumber(),b.getPlateNumber())
                &&a.getType()==b.getType()&&a.getStatus()==b.getStatus()
                &&(a.getCapacityKg()==null?b.getCapacityKg()==null:
                   b.getCapacityKg()!=null&&a.getCapacityKg().compareTo(b.getCapacityKg())==0);
    }
    private static Map<Integer,Vehicle> inventory(List<Vehicle> rows,String label,List<String> errors){
        Map<Integer,Vehicle> byId=new TreeMap<>();
        for(Vehicle row:rows)if(byId.putIfAbsent(row.getId(),row)!=null)
            errors.add("Duplicate vehicle ID in "+label+": "+row.getId());
        return byId;
    }
    /** Pure comparison shared by SQL audit and offline regression; never mutates snapshots. */
    static List<String> vehicleAuditIssues(List<Vehicle> baseline,List<Vehicle> after,
                                          List<Vehicle> created,Map<Integer,Vehicle> expectedCreated){
        List<String> errors=new ArrayList<>();
        Map<Integer,Vehicle> old=inventory(baseline,"baseline",errors);
        Map<Integer,Vehicle> now=inventory(after,"after-test snapshot",errors);
        Map<Integer,Vehicle> made=inventory(created,"created records",errors);
        for(var entry:old.entrySet()){
            Vehicle current=now.get(entry.getKey());
            if(current==null)errors.add("Original vehicle disappeared: "+entry.getKey());
            else if(!sameVehicle(entry.getValue(),current))errors.add("Original vehicle changed: "+entry.getKey());
        }
        for(int id:now.keySet())if(!old.containsKey(id)&&!made.containsKey(id))
            errors.add("Unrecorded new vehicle: "+id);
        for(int id:made.keySet()){
            if(old.containsKey(id))errors.add("Created ID overlaps baseline: "+id);
            Vehicle expected=expectedCreated.get(id);
            if(expected==null||expected.getId()!=id)errors.add("Missing/inconsistent expected created state: "+id);
            Vehicle current=now.get(id);
            if(current==null)errors.add("Created vehicle disappeared: "+id);
            else if(expected!=null&&!sameVehicle(expected,current))errors.add("Unexpected retained vehicle state: "+id);
        }
        for(int id:expectedCreated.keySet())if(!made.containsKey(id))errors.add("Expected state without created record: "+id);
        return List.copyOf(errors);
    }
    static void requireServiceInventory(List<Vehicle> sqlRows,List<Vehicle> serviceRows){
        List<String> differences=vehicleAuditIssues(sqlRows,serviceRows,List.of(),Map.of());
        if(!differences.isEmpty())throw new AssertionError("VehicleService.list() differs from independent SQL inventory: "
                +differences+"; SQL IDs="+sqlRows.stream().map(Vehicle::getId).toList()
                +"; Service IDs="+serviceRows.stream().map(Vehicle::getId).toList());
    }
    private record Options(String database,String server,String suite,int admin,int free,int linked,
                           int active,int maintenance,int inactive,int inactiveAdmin) {
        static Options parse(String[] args){
            Set<String> known=Set.of("approved-database","approved-server","suite","admin-id","free-shipper",
                    "linked-shipper","active-shipper","maintenance-vehicle","inactive-vehicle","inactive-admin");
            Map<String,String> values=new HashMap<>();
            if(args.length%2!=0)throw new IllegalArgumentException("Can cap --option value.");
            for(int i=0;i<args.length;i+=2){
                String key=args[i].startsWith("--")?args[i].substring(2):"";
                if(!known.contains(key)||values.putIfAbsent(key,args[i+1])!=null)throw new IllegalArgumentException("Option khong hop le/trung: "+args[i]);
            }
            String db=values.get("approved-database"),server=values.get("approved-server"),suite=values.get("suite");
            validateTarget(db,server,System.getenv("COURIER_DB_DATABASE"));
            if(!Set.of("seed","extended").contains(suite==null?"":suite))throw new IllegalArgumentException("Can --suite seed|extended");
            boolean extended=suite.equals("extended");
            return new Options(db,server,suite,id(values,"admin-id",true),id(values,"free-shipper",true),
                    id(values,"linked-shipper",true),id(values,"active-shipper",extended),
                    id(values,"maintenance-vehicle",extended),id(values,"inactive-vehicle",extended),
                    id(values,"inactive-admin",extended));
        }
        private static int id(Map<String,String> v,String key,boolean required){
            if(!v.containsKey(key)&&!required)return 0;
            int id=Integer.parseInt(Objects.requireNonNull(v.get(key),"Missing --"+key));
            if(id<=0)throw new IllegalArgumentException("ID phai duong: "+key);return id;
        }
    }
    private record Fixture(AdminSession admin,Shipper free,Shipper linked,Shipper active,
                           List<Vehicle> originalVehicles,Map<String,byte[]> hashes) { }
    @FunctionalInterface private interface Action { void run()throws Exception; }
    private static final class Run {
        final Options o;
        final JdbcSmokeSupport jdbc;
        final VehicleService vehicles;
        final ShipperService shippers;
        final List<Vehicle> created=new CopyOnWriteArrayList<>();
        final Map<Integer,Vehicle> expectedCreated=new ConcurrentHashMap<>();
        final String token=UUID.randomUUID().toString().replace("-","").substring(0,10).toUpperCase(Locale.ROOT);
        Run(Options o){this.o=o;jdbc=new JdbcSmokeSupport(o.database,o.server,ConnectionFactory::getConnection);
            vehicles=new VehicleService(jdbc::open);shippers=new ShipperService(jdbc::open);}
        void need(boolean ok,String reason)throws Blocked {if(!ok)throw new Blocked(reason);}
        Fixture preflight()throws Exception {
            String username;
            try(Connection c=jdbc.open();PreparedStatement p=c.prepareStatement("SELECT username, is_active FROM dbo.admins WHERE admin_id=?")){
                p.setInt(1,o.admin);try(ResultSet r=p.executeQuery()){
                    need(r.next(),"Khong co fixture Admin da chi dinh");
                    need(r.getBoolean("is_active"),"Fixture Admin khong active");username=r.getString("username");
                }
            }
            AdminSession admin=new AdminSession(o.admin,username);
            need(o.free!=o.linked,"Hai fixture Shipper phai khac nhau");
            Shipper free=shippers.getById(o.free,admin).orElseThrow(()->new Blocked("Thieu free-shipper"));
            Shipper linked=shippers.getById(o.linked,admin).orElseThrow(()->new Blocked("Thieu linked-shipper"));
            need(free.getVehicleId()==null&&free.getActiveCount()==0,"free-shipper phai chua xe va khong ACTIVE");
            need(linked.getVehicleId()!=null&&linked.getActiveCount()==0,"linked-shipper phai co xe va khong ACTIVE");
            var old=vehicles.getDetails(linked.getVehicleId(),admin).orElseThrow(()->new Blocked("Thieu xe cu"));
            need(old.vehicle().getStatus()==VehicleStatus.ACTIVE&&old.activeWeightKg().signum()==0
                    &&old.currentShipper()!=null&&old.currentShipper().getId()==linked.getId(),"Xe cu phai ACTIVE, dung chu, khong tai ACTIVE");
            checkIndexes();
            Shipper active=null;
            if(o.suite.equals("extended")){
                need(o.active!=o.free&&o.active!=o.linked,"active-shipper phai rieng");
                active=shippers.getById(o.active,admin).orElseThrow(()->new Blocked("Thieu active-shipper"));
                need(active.isWorking()&&active.getActiveCount()>0&&active.getActiveCount()<=active.getMaxActiveShipments()
                        &&active.getVehicleId()!=null,"active-shipper phai dang lam viec, co xe va so ACTIVE hop le");
                var load=vehicles.getDetails(active.getVehicleId(),admin).orElseThrow();
                need(load.vehicle().getStatus()==VehicleStatus.ACTIVE&&load.activeWeightKg().signum()>0
                        &&load.activeWeightKg().compareTo(load.vehicle().getCapacityKg())<=0,"Thieu xe ACTIVE/tai that hop le");
                need(o.maintenance!=o.inactive,"Hai xe trang thai phai rieng");
                for(int id:List.of(o.maintenance,o.inactive)){
                    var d=vehicles.getDetails(id,admin).orElseThrow(()->new Blocked("Thieu xe trang thai "+id));
                    need(d.currentShipper()==null&&d.activeWeightKg().signum()==0,"Xe trang thai phai chua gan, khong ACTIVE");
                    need(d.vehicle().getStatus()==(id==o.maintenance?VehicleStatus.MAINTENANCE:VehicleStatus.INACTIVE),"Sai trang thai fixture xe");
                }
                try(Connection c=jdbc.open();PreparedStatement p=c.prepareStatement("SELECT is_active FROM dbo.admins WHERE admin_id=?")){
                    p.setInt(1,o.inactiveAdmin);try(ResultSet r=p.executeQuery()){need(r.next()&&!r.getBoolean(1),"Thieu inactive-admin");}
                }
                try(Connection c=jdbc.open();PreparedStatement p=c.prepareStatement("SELECT status, COUNT(*) FROM dbo.assignments WHERE shipper_id=? GROUP BY status")){
                    p.setInt(1,o.linked);Map<String,Integer> counts=new HashMap<>();
                    try(ResultSet r=p.executeQuery()){while(r.next())counts.put(r.getString(1),r.getInt(2));}
                    need(counts.getOrDefault("CLOSED",0)>0&&counts.getOrDefault("COMPLETED",0)>0,
                            "linked-shipper can lich su CLOSED va COMPLETED that");
                }
            }
            List<Vehicle> originalVehicles;
            try(Connection c=jdbc.open()){originalVehicles=readAuditVehicles(c);}
            try{requireServiceInventory(originalVehicles,vehicles.list(admin));}
            catch(AssertionError e){throw new AssertionError("Preflight FAIL before DML: "+e.getMessage(),e);}
            return new Fixture(admin,free,linked,active,originalVehicles,snapshots());
        }
        void checkIndexes()throws Exception {
            try(Connection c=jdbc.open();PreparedStatement p=c.prepareStatement("""
                    SELECT (SELECT COUNT(*) FROM sys.tables WHERE is_ms_shipped=0),
                           (SELECT COUNT(*) FROM sys.columns c JOIN sys.tables t ON c.object_id=t.object_id WHERE t.is_ms_shipped=0),
                           (SELECT COUNT(*) FROM sys.key_constraints WHERE type='PK'),
                           (SELECT COUNT(*) FROM sys.key_constraints WHERE type='UQ'),
                           (SELECT COUNT(*) FROM sys.foreign_keys),
                           (SELECT COUNT(*) FROM sys.check_constraints),
                           (SELECT COUNT(*) FROM sys.foreign_keys WHERE is_disabled=1 OR is_not_trusted=1),
                           (SELECT COUNT(*) FROM sys.check_constraints WHERE is_disabled=1 OR is_not_trusted=1)
                    """);ResultSet r=p.executeQuery()){
                need(r.next()&&r.getInt(1)==9&&r.getInt(2)==71&&r.getInt(3)==9&&r.getInt(4)==7
                        &&r.getInt(5)==11&&r.getInt(6)==28&&r.getInt(7)==0&&r.getInt(8)==0,
                        "Fixture database phai dung schema 9 bang/71 cot, PK/FK/CHECK/UQ bat va trusted");
            }
            try(Connection c=jdbc.open();PreparedStatement p=c.prepareStatement("""
                    SELECT OBJECT_NAME(i.object_id), i.has_filter, i.filter_definition,
                           INDEX_COL(OBJECT_NAME(i.object_id),i.index_id,1),
                           (SELECT COUNT(*) FROM sys.index_columns k WHERE k.object_id=i.object_id
                            AND k.index_id=i.index_id AND k.key_ordinal>0)
                    FROM sys.indexes i WHERE i.is_unique=1 AND i.is_disabled=0
                    AND ((i.object_id=OBJECT_ID('dbo.vehicles') AND i.name='UQ_vehicles_plate_number')
                      OR (i.object_id=OBJECT_ID('dbo.shippers') AND i.name='UX_shippers_current_vehicle'))
                    """);ResultSet r=p.executeQuery()){
                int count=0;
                while(r.next()){
                    boolean shipper=r.getString(1).equals("shippers");
                    need(r.getInt(5)==1&&r.getString(4).equals(shipper?"vehicle_id":"plate_number"),"Sai key SQL UNIQUE");
                    if(shipper)need(r.getBoolean(2)&&r.getString(3)!=null&&r.getString(3).replaceAll("[\\s\\[\\]()]","")
                            .equalsIgnoreCase("vehicle_idISNOTNULL"),"Sai filtered UNIQUE");
                    else need(!r.getBoolean(2),"Plate UNIQUE khong duoc filtered");
                    count++;
                }
                need(count==2,"Thieu SQL UNIQUE indexes");
            }
        }
        Map<String,byte[]> snapshots()throws Exception {
            Map<String,byte[]> hashes=new LinkedHashMap<>();
            try(Connection c=jdbc.open()){
                for(var entry:Map.of("assignments","assignment_id","shipments","shipment_id",
                        "tracking_logs","tracking_id","shippers","shipper_id").entrySet())
                    hashes.put(entry.getKey(),fingerprint(c,entry.getKey(),entry.getValue()));
            }
            return hashes;
        }
        Vehicle create(String suffix,VehicleType type,AdminSession admin)throws Exception {
            String plate="C05-"+token+"-"+suffix;
            System.out.println("INTENDED_NEW_VEHICLE plate="+plate+"; retained, no DELETE");
            Vehicle v=vehicles.create(" "+plate.toLowerCase(Locale.ROOT)+" ",type,new BigDecimal("50.000"),admin);
            created.add(v);expectedCreated.put(v.getId(),v);
            System.out.println("CREATED vehicle_id="+v.getId()+"; plate="+v.getPlateNumber());
            check(v.getType()==type&&v.getStatus()==VehicleStatus.ACTIVE&&v.getPlateNumber().equals(plate)
                    &&v.getCapacityKg().compareTo(new BigDecimal("50"))==0,"T04/T06 create normalization");
            var detail=vehicles.getDetails(v.getId(),admin).orElseThrow();
            check(detail.currentShipper()==null&&detail.activeWeightKg().signum()==0,"New fixture vehicle must be free");
            return v;
        }
        void vehicleError(String code,Action action)throws Exception {
            try{action.run();throw new AssertionError("Expected "+code);}
            catch(VehicleService.VehicleException e){check(e.getCode().equals(code),"Wrong vehicle business error");}
        }
        void shipperError(String code,Action action)throws Exception {
            try{action.run();throw new AssertionError("Expected "+code);}
            catch(ShipperService.ShipperException e){check(e.getCode().equals(code),"Wrong shipper business error");}
        }
        void link(Shipper original,Integer target,Fixture f)throws Exception {
            Shipper current=shippers.getById(original.getId(),f.admin).orElseThrow();
            var changed=shippers.changeCurrentVehicle(original.getId(),target,current.getVehicleId(),f.admin);
            check(Objects.equals(changed.getVehicleId(),target),"Wrong current vehicle after commit");
        }
        void suite(Fixture f)throws Exception {
            Vehicle bike=create("B",VehicleType.MOTORBIKE,f.admin);
            Vehicle van=create("V",VehicleType.VAN,f.admin);
            create("T",VehicleType.TRUCK,f.admin);
            var available=vehicles.listAvailable(f.admin);
            for(Vehicle own:created)check(available.stream().anyMatch(v->v.getId()==own.getId()),"New vehicle absent from available list");
            check(vehicles.getById(van.getId(),f.admin).isPresent(),"T29 persisted on new Connection");
            check(vehicles.search("xe"+van.getId(),null,f.admin).stream().anyMatch(v->v.getId()==van.getId()),"T02 XE search");
            check(vehicles.search(van.getPlateNumber().toLowerCase(Locale.ROOT),null,f.admin).size()==1,"T02 plate search");
            vehicleError("DUPLICATE_PLATE",()->vehicles.create(van.getPlateNumber(),VehicleType.VAN,new BigDecimal("50"),f.admin));
            System.out.println("T07 Service precheck verified; testing actual SQL UNIQUE separately");
            for(String capacity:List.of("0","-1","1.234","1000000"))
                vehicleError("VALIDATION_ERROR",()->vehicles.create("C05-"+token+"-BAD",VehicleType.VAN,new BigDecimal(capacity),f.admin));
            vehicleError("VALIDATION_ERROR",()->vehicles.create(" ",VehicleType.VAN,BigDecimal.ONE,f.admin));
            vehicleError("VALIDATION_ERROR",()->vehicles.create(null,VehicleType.VAN,BigDecimal.ONE,f.admin));
            vehicleError("VALIDATION_ERROR",()->vehicles.create("C05-"+token+"-BAD",VehicleType.VAN,null,f.admin));
            vehicleError("VALIDATION_ERROR",()->vehicles.create("C05-"+token+"-BAD",null,BigDecimal.ONE,f.admin));
            vehicleError("VALIDATION_ERROR",()->vehicles.setStatus(van.getId(),null,van,f.admin));
            uniquePlate(van);
            var updated=vehicles.update(van.getId(),new VehicleService.VehicleDraft(van.getPlateNumber(),VehicleType.VAN,new BigDecimal("51.000")),van,f.admin);
            expectedCreated.put(updated.getId(),updated);
            check(updated.getCapacityKg().compareTo(new BigDecimal("51"))==0,"T11 profile update");
            vehicleError("STALE_DATA",()->vehicles.update(van.getId(),new VehicleService.VehicleDraft(van.getPlateNumber(),VehicleType.TRUCK,new BigDecimal("52")),van,f.admin));
            Vehicle maintenance=vehicles.setStatus(van.getId(),VehicleStatus.MAINTENANCE,updated,f.admin);
            expectedCreated.put(maintenance.getId(),maintenance);
            check(vehicles.search(van.getPlateNumber(),VehicleStatus.MAINTENANCE,f.admin).size()==1,"T03/T13 maintenance filter");
            shipperError("VEHICLE_UNAVAILABLE",()->shippers.changeCurrentVehicle(f.free.getId(),van.getId(),null,f.admin));
            var inactive=vehicles.setStatus(van.getId(),VehicleStatus.INACTIVE,maintenance,f.admin);
            expectedCreated.put(inactive.getId(),inactive);
            check(inactive.getStatus()==VehicleStatus.INACTIVE,"T14 inactive");
            var reactivated=vehicles.setStatus(van.getId(),VehicleStatus.ACTIVE,inactive,f.admin);
            expectedCreated.put(reactivated.getId(),reactivated);
            link(f.free,van.getId(),f);
            check(vehicles.getDetails(van.getId(),f.admin).orElseThrow().currentShipper().getId()==f.free.getId(),"T12 current owner");
            shipperError("VEHICLE_UNAVAILABLE",()->shippers.changeCurrentVehicle(f.linked.getId(),van.getId(),f.linked.getVehicleId(),f.admin));
            link(f.free,bike.getId(),f);link(f.free,null,f);
            check(vehicles.getDetails(van.getId(),f.admin).orElseThrow().currentShipper()==null,"T12/T23 released vehicle");
            uniqueOwner(f,van.getId());
            rollback(van.getId(),f);
            AdminSession loggedOut=new AdminSession(o.admin,"fixture");loggedOut.invalidate();
            vehicleError("SESSION_INVALID",()->vehicles.list(loggedOut));
            shipperError("SESSION_INVALID",()->shippers.changeCurrentVehicle(f.free.getId(),van.getId(),null,loggedOut));
            if(o.suite.equals("extended"))extended(f,van.getId());
            else System.out.println("BLOCKED seed-only: T15/T16/T19 INACTIVE/T20/T21/T26 inactive/T28 real history/T32 real ACTIVE load need extended fixtures");
            race(f,van.getId());
        }
        void uniquePlate(Vehicle v)throws Exception {
            try(Connection c=jdbc.open()){
                c.setAutoCommit(false);
                try{
                    try{new VehicleDAO().insert(c,v.getPlateNumber(),v.getType(),v.getCapacityKg(),v.getStatus());throw new AssertionError("SQL plate UNIQUE accepted duplicate");}
                    catch(SQLException e){check(e.getErrorCode()==2601||e.getErrorCode()==2627,"Unexpected SQL failure instead of UNIQUE");}
                }finally{c.rollback();}
            }
        }
        void uniqueOwner(Fixture f,int vehicle)throws Exception {
            try(Connection c=jdbc.open()){
                c.setAutoCommit(false);
                try{
                    ShipperDAO dao=new ShipperDAO();
                    check(dao.setCurrentVehicle(c,f.free.getId(),vehicle)==1,"SQL UNIQUE fixture first owner");
                    try{dao.setCurrentVehicle(c,f.linked.getId(),vehicle);throw new AssertionError("Filtered UNIQUE accepted two owners");}
                    catch(SQLException e){check(e.getErrorCode()==2601||e.getErrorCode()==2627,"Expected SQL filtered UNIQUE error");}
                }finally{c.rollback();}
            }
        }
        void rollback(int id,Fixture f)throws Exception {
            Vehicle before=vehicles.getById(id,f.admin).orElseThrow();
            VehicleService failing=new VehicleService(this::failBeforeCommit);
            try{failing.update(id,new VehicleService.VehicleDraft(before.getPlateNumber(),before.getType(),new BigDecimal("99")),before,f.admin);throw new AssertionError("Missing injected error");}
            catch(SQLException e){check("40001".equals(e.getSQLState())&&e.getErrorCode()==1205,"Injected error lost");}
            check(vehicles.getById(id,f.admin).orElseThrow().getCapacityKg().compareTo(before.getCapacityKg())==0,"T27 real DML rollback");
            ShipperService failingLink=new ShipperService(this::failBeforeCommit);
            try{failingLink.changeCurrentVehicle(f.free.getId(),id,null,f.admin);throw new AssertionError("Missing injected link error");}
            catch(SQLException e){check("40001".equals(e.getSQLState())&&e.getErrorCode()==1205,"Injected link error lost");}
            check(shippers.getById(f.free.getId(),f.admin).orElseThrow().getVehicleId()==null,"T27 link DML rollback");
        }
        Connection failBeforeCommit()throws SQLException {
            Connection real=jdbc.open();
            return (Connection)Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{Connection.class},(proxy,m,a)->{
                if(m.getName().equals("commit"))throw new SQLException("Injected pre-commit failure","40001",1205);
                try{return m.invoke(real,a);}catch(InvocationTargetException e){throw e.getCause();}
            });
        }
        void extended(Fixture f,int available)throws Exception {
            Vehicle activeVehicle=vehicles.getById(f.active.getVehicleId(),f.admin).orElseThrow();
            for(VehicleStatus status:List.of(VehicleStatus.MAINTENANCE,VehicleStatus.INACTIVE))
                vehicleError("ACTIVE_ASSIGNMENTS",()->vehicles.setStatus(activeVehicle.getId(),status,activeVehicle,f.admin));
            vehicleError("ACTIVE_ASSIGNMENTS",()->vehicles.update(activeVehicle.getId(),new VehicleService.VehicleDraft(activeVehicle.getPlateNumber(),activeVehicle.getType(),activeVehicle.getCapacityKg().add(BigDecimal.ONE)),activeVehicle,f.admin));
            VehicleType other=activeVehicle.getType()==VehicleType.TRUCK?VehicleType.VAN:VehicleType.TRUCK;
            vehicleError("ACTIVE_ASSIGNMENTS",()->vehicles.update(activeVehicle.getId(),new VehicleService.VehicleDraft(activeVehicle.getPlateNumber(),other,activeVehicle.getCapacityKg()),activeVehicle,f.admin));
            shipperError("ACTIVE_ASSIGNMENTS",()->shippers.changeCurrentVehicle(f.active.getId(),available,f.active.getVehicleId(),f.admin));
            shipperError("ACTIVE_ASSIGNMENTS",()->shippers.changeCurrentVehicle(f.active.getId(),null,f.active.getVehicleId(),f.admin));
            for(int target:List.of(o.maintenance,o.inactive))shipperError("VEHICLE_UNAVAILABLE",()->shippers.changeCurrentVehicle(f.free.getId(),target,null,f.admin));
            AdminSession inactive=new AdminSession(o.inactiveAdmin,"fixture");
            vehicleError("SESSION_INVALID",()->vehicles.list(inactive));
            shipperError("SESSION_INVALID",()->shippers.changeCurrentVehicle(f.free.getId(),available,null,inactive));
            BigDecimal actual;
            try(Connection c=jdbc.open();PreparedStatement p=c.prepareStatement("SELECT COALESCE(SUM(s.weight_kg),0) FROM dbo.assignments a JOIN dbo.shipments s ON s.shipment_id=a.shipment_id WHERE a.vehicle_id=? AND a.status='ACTIVE'")){
                p.setInt(1,activeVehicle.getId());try(ResultSet r=p.executeQuery()){r.next();actual=r.getBigDecimal(1);}
            }
            check(vehicles.getDetails(activeVehicle.getId(),f.admin).orElseThrow().activeWeightKg().compareTo(actual)==0,"T32 ACTIVE weight");
            link(f.linked,available,f);link(f.linked,f.linked.getVehicleId(),f);
        }
        void race(Fixture f,int vehicle)throws Exception {
            CountDownLatch ready=new CountDownLatch(2),start=new CountDownLatch(1);
            List<Future<Outcome>> futures=new ArrayList<>();
            for(Shipper original:List.of(f.free,f.linked)){
                futures.add(jdbc.submit(()->{
                    ready.countDown();
                    if(!start.await(5,TimeUnit.SECONDS))return classify(original.getId(),new TimeoutException("Race start barrier"));
                    try{
                        AdminSession session=new AdminSession(o.admin,f.admin.getUsername());
                        shippers.changeCurrentVehicle(original.getId(),vehicle,original.getVehicleId(),session);
                        return classify(original.getId(),null);
                    }catch(Throwable e){return classify(original.getId(),e);}
                }));
            }
            if(!ready.await(5,TimeUnit.SECONDS)){start.countDown();throw new TimeoutException("Race workers not ready");}
            start.countDown();
            List<Outcome> results=new ArrayList<>();
            for(Future<Outcome> future:futures){
                Outcome result=jdbc.await(future,OP_SECONDS);results.add(result);
                System.out.println("RACE shipper="+result.shipperId()+"; "+result.kind());
                if(result.failure()!=null)report(result.failure());
            }
            if(!validRace(results)){
                AssertionError failure=new AssertionError("Race FAIL: need one SUCCESS and one EXPECTED_BUSINESS_CONFLICT");
                for(Outcome result:results)if(result.failure()!=null)failure.addSuppressed(result.failure());
                throw failure;
            }
            int winner=results.stream().filter(r->r.kind()==Kind.SUCCESS).findFirst().orElseThrow().shipperId();
            try(Connection c=jdbc.open();PreparedStatement p=c.prepareStatement("SELECT shipper_id FROM dbo.shippers WHERE vehicle_id=?")){
                p.setInt(1,vehicle);try(ResultSet r=p.executeQuery()){check(r.next()&&r.getInt(1)==winner&&!r.next(),"T24 final SQL owner");}
            }
            checks++;
            System.out.println("Race starts synchronized; does NOT prove simultaneous lock waiting or absence of deadlocks.");
        }
        void restore(Shipper original,Fixture f)throws Exception {
            Shipper current=shippers.getById(original.getId(),f.admin).orElseThrow();
            if(!Objects.equals(current.getVehicleId(),original.getVehicleId())){
                boolean ourVehicle=created.stream().anyMatch(v->Objects.equals(v.getId(),current.getVehicleId()));
                if(!ourVehicle)throw new AssertionError("Cleanup refuses unexpected owner link; manual inspection required");
                shippers.changeCurrentVehicle(original.getId(),original.getVehicleId(),current.getVehicleId(),f.admin);
            }
            check(Objects.equals(shippers.getById(original.getId(),f.admin).orElseThrow().getVehicleId(),original.getVehicleId()),"Cleanup link not restored");
        }
        void audit(Fixture f)throws Exception {
            Map<String,byte[]> after=snapshots();
            Throwable failures=null;
            for(String table:f.hashes.keySet()){
                boolean equal=Arrays.equals(f.hashes.get(table),after.get(table));checks++;
                System.out.println("AUDIT "+table+" SHA-256 unchanged="+equal);
                if(!equal)failures=append(failures,new AssertionError("Baseline changed: "+table));
            }
            List<Vehicle> now;
            try(Connection c=jdbc.open()){now=readAuditVehicles(c);}
            System.out.println("AUDIT inventory SQL: baseline_count="+f.originalVehicles.size()+"; after_count="+now.size()
                    +"; created_ids="+created.stream().map(Vehicle::getId).toList()
                    +"; after_ids="+now.stream().map(Vehicle::getId).toList());
            List<String> inventoryErrors=vehicleAuditIssues(f.originalVehicles,now,created,expectedCreated);
            checks++;
            for(String error:inventoryErrors)failures=append(failures,new AssertionError(error));
            try{requireServiceInventory(now,vehicles.list(f.admin));checks++;}
            catch(Exception | AssertionError e){failures=append(failures,e);}
            Set<Integer> originalIds=new HashSet<>();for(Vehicle v:f.originalVehicles)originalIds.add(v.getId());
            for(Vehicle v:now)if(!originalIds.contains(v.getId())){
                System.out.println("RETAINED vehicle_id="+v.getId()+"; plate="+v.getPlateNumber()+"; capacity="+v.getCapacityKg()+"; status="+v.getStatus());
            }
            if(failures!=null)throw new AssertionError("Audit FAIL; database retains unexpected changes",failures);
        }
    }
    /** Run this nested main for offline audit regression; never constructs Run or opens JDBC. */
    public static final class AuditOfflineSmoke {
        private static int assertions;
        private static void verify(boolean ok,String message){if(!ok)throw new AssertionError(message);assertions++;}
        private static Vehicle row(int id,String plate,VehicleType type,String capacity,VehicleStatus status){
            return com.courier.factory.VehicleFactory.create(id,plate,type,new BigDecimal(capacity),status);
        }
        private static Vehicle copy(Vehicle v){return row(v.getId(),v.getPlateNumber(),v.getType(),v.getCapacityKg().toPlainString(),v.getStatus());}
        public static void main(String[] args)throws Exception {
            List<Vehicle> baseline=new ArrayList<>();
            for(int id=1;id<=6;id++)baseline.add(row(id,"OLD-"+id,VehicleType.VAN,"50.00",VehicleStatus.ACTIVE));
            List<Vehicle> made=List.of(row(8,"TEST-B",VehicleType.MOTORBIKE,"50",VehicleStatus.ACTIVE),
                    row(9,"TEST-V",VehicleType.VAN,"50",VehicleStatus.ACTIVE),
                    row(10,"TEST-T",VehicleType.TRUCK,"50",VehicleStatus.ACTIVE));
            Map<Integer,Vehicle> expected=new HashMap<>();for(Vehicle v:made)expected.put(v.getId(),copy(v));
            expected.put(9,row(9,"TEST-V",VehicleType.VAN,"51.00",VehicleStatus.ACTIVE));
            List<Vehicle> after=new ArrayList<>();for(Vehicle v:baseline)after.add(copy(v));
            for(Vehicle v:made)after.add(copy(expected.get(v.getId())));
            verify(baseline.size()==6&&after.size()==9,"Fixture does not represent reported failure");
            verify(vehicleAuditIssues(baseline,after,made,expected).isEmpty(),"Existing created vehicles falsely missing");
            verify(vehicleAuditIssues(baseline,List.of(),made,expected).stream()
                    .filter(s->s.startsWith("Created vehicle disappeared:")).count()==3,
                    "Cannot reproduce old audit symptom from empty Service result");
            verify(vehicleAuditIssues(baseline,baseline,made,expected).stream()
                    .filter(s->s.startsWith("Created vehicle disappeared:")).count()==3,
                    "Using baseline instead of after snapshot must not pass");
            for(int missing:List.of(8,9,10)){
                List<Vehicle> missingRows=after.stream().filter(v->v.getId()!=missing).toList();
                List<String> errors=vehicleAuditIssues(baseline,missingRows,made,expected);
                verify(errors.size()==1&&errors.get(0).equals("Created vehicle disappeared: "+missing),"Real missing vehicle not detected");
            }
            verify(vehicleAuditIssues(baseline,after.stream().filter(v->v.getId()!=1).toList(),made,expected)
                    .contains("Original vehicle disappeared: 1"),"Lost original vehicle not detected");
            for(Vehicle changed:List.of(row(1,"ALTERED",VehicleType.VAN,"50",VehicleStatus.ACTIVE),
                    row(1,"OLD-1",VehicleType.TRUCK,"50",VehicleStatus.ACTIVE),
                    row(1,"OLD-1",VehicleType.VAN,"49",VehicleStatus.ACTIVE),
                    row(1,"OLD-1",VehicleType.VAN,"50",VehicleStatus.INACTIVE))){
                List<Vehicle> modified=new ArrayList<>(after);modified.set(0,changed);
                verify(vehicleAuditIssues(baseline,modified,made,expected).contains("Original vehicle changed: 1"),"Changed original vehicle not detected");
            }
            List<Vehicle> changedNew=new ArrayList<>(after);
            changedNew.set(7,row(9,"TEST-V",VehicleType.VAN,"99",VehicleStatus.ACTIVE));
            verify(vehicleAuditIssues(baseline,changedNew,made,expected).contains("Unexpected retained vehicle state: 9"),"Changed new vehicle not detected");
            List<Vehicle> extra=new ArrayList<>(after);extra.add(row(11,"UNKNOWN",VehicleType.VAN,"50",VehicleStatus.ACTIVE));
            verify(vehicleAuditIssues(baseline,extra,made,expected).contains("Unrecorded new vehicle: 11"),"Unknown new row ignored");
            List<Vehicle> duplicate=new ArrayList<>(after);duplicate.add(copy(after.get(6)));
            verify(vehicleAuditIssues(baseline,duplicate,made,expected).contains("Duplicate vehicle ID in after-test snapshot: 8"),"Duplicate ID hidden by map");
            Map<Integer,Vehicle> missingExpected=new HashMap<>(expected);missingExpected.remove(8);
            verify(vehicleAuditIssues(baseline,after,made,missingExpected).contains("Missing/inconsistent expected created state: 8"),"Missing expected state silently accepted");
            requireServiceInventory(after,after.stream().map(AuditOfflineSmoke::copy).toList());assertions++;
            try{requireServiceInventory(after,List.of());throw new AssertionError("Broken production list accepted");}
            catch(AssertionError e){verify(e.getMessage().startsWith("VehicleService.list() differs"),"Wrong production diagnostic");}
            Vehicle large=row(1000,"LARGE-ID",VehicleType.VAN,"1.0",VehicleStatus.ACTIVE);
            verify(vehicleAuditIssues(List.of(),List.of(copy(large)),List.of(large),Map.of(1000,copy(large))).isEmpty(),"Boxed ID identity comparison");
            verify(baseline.size()==6&&baseline.get(0).getPlateNumber().equals("OLD-1")
                    &&expected.get(9).getCapacityKg().compareTo(new BigDecimal("51"))==0,"Audit mutated inputs");
            // Exercise the exact reader used by preflight/audit; no production Service or real Connection.
            boolean[] closed={false,false,false};String[] observedSql={null};
            Connection fake=(Connection)Proxy.newProxyInstance(AuditOfflineSmoke.class.getClassLoader(),new Class<?>[]{Connection.class},(cp,cm,ca)->{
                if(cm.getName().equals("close")){closed[2]=true;return null;}
                if(!cm.getName().equals("prepareStatement"))throw new UnsupportedOperationException(cm.getName());
                observedSql[0]=((String)ca[0]).replaceAll("\\s+"," ").trim();
                return Proxy.newProxyInstance(AuditOfflineSmoke.class.getClassLoader(),new Class<?>[]{PreparedStatement.class},(pp,pm,pa)->{
                    if(pm.getName().equals("close")){closed[0]=true;return null;}
                    if(!pm.getName().equals("executeQuery"))throw new UnsupportedOperationException(pm.getName());
                    int[] index={-1};
                    return Proxy.newProxyInstance(AuditOfflineSmoke.class.getClassLoader(),new Class<?>[]{ResultSet.class},(rp,rm,ra)->{
                        if(rm.getName().equals("next"))return ++index[0]<after.size();
                        if(rm.getName().equals("close")){closed[1]=true;return null;}
                        Vehicle v=after.get(index[0]);
                        if(rm.getName().equals("getInt"))return v.getId();
                        if(rm.getName().equals("getBigDecimal"))return v.getCapacityKg();
                        if(rm.getName().equals("getString"))return switch((String)ra[0]){
                            case "plate_number" -> v.getPlateNumber();case "vehicle_type" -> v.getType().name();
                            case "status" -> v.getStatus().name();default -> throw new AssertionError("Unknown column");
                        };
                        throw new UnsupportedOperationException(rm.getName());
                    });
                });
            });
            List<Vehicle> read=readAuditVehicles(fake);
            verify(observedSql[0].equals("SELECT vehicle_id, plate_number, vehicle_type, capacity_kg, status FROM dbo.vehicles ORDER BY vehicle_id"),"Audit query filtered inventory");
            verify(read.size()==9&&vehicleAuditIssues(baseline,read,made,expected).isEmpty(),"Audit reader omitted new rows");
            verify(closed[0]&&closed[1]&&!closed[2],"Statement/ResultSet leak or caller Connection closed");
            System.out.println("C05 audit offline PASS: "+assertions+" assertions; in-memory snapshots/mock JDBC only.");
        }
    }
    public static void main(String[] args)throws Exception {
        Options options=Options.parse(args);
        Run run=new Run(options);
        Fixture fixture=null;Throwable failure=null;
        System.out.println("APPROVED server="+options.server+"; database="+options.database+"; suite="+options.suite);
        System.out.println("Exclusive test database required; new vehicles are retained, never deleted.");
        try{
            fixture=run.jdbc.bounded(run::preflight);
            Fixture selected=fixture;
            run.jdbc.await(run.jdbc.submit(()->{run.suite(selected);return null;}),180);
        }catch(Throwable e){failure=e;}
        finally {
            if(fixture!=null){
                Fixture selected=fixture;
                List<Callable<Void>> restorations=new ArrayList<>();
                for(Shipper original:List.of(fixture.free,fixture.linked)){
                    restorations.add(()->{run.restore(original,selected);return null;});
                }
                // Audit even after a body/cleanup failure, provided no JDBC writer remains uncertain.
                failure=run.jdbc.cleanup(failure,restorations,()->{run.audit(selected);return null;});
            }
            if(!run.jdbc.safe())failure=append(failure,new Blocked("JDBC lifetime uncertain: NO cleanup writes/audit; inspect database manually. Planned plate prefix C05-"+run.token));
            run.jdbc.close();
            for(Throwable control:run.jdbc.controlErrors())failure=append(failure,control);
            if(run.jdbc.uncertain())failure=append(failure,new Blocked("Run quarantined; database may retain changes. Manual inspection required."));
        }
        if(failure!=null){report(failure);throw new AssertionError("C05 JDBC FAIL/BLOCKED; no PASS claimed",failure);}
        System.out.println("C05 JDBC "+options.suite+" PASS: "+checks+" assertions; only selected scope, not T01-T32 acceptance.");
    }
}
