package com.courier.service;

import java.io.*;
import java.lang.reflect.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import static com.courier.service.JdbcSmokeSupport.*;

/** Tests only mocks and in-memory data; never opens a SQL Server connection. */
public final class JdbcSmokeSupportSmoke {
    private static int checks;
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);checks++;}
    @FunctionalInterface interface Action {void run()throws Exception;}
    private static void rejects(Action action)throws Exception {
        try{action.run();throw new AssertionError("Expected rejected target");}
        catch(IllegalArgumentException | SQLException expected){checks++;}
    }
    private static Throwable business(Throwable cause)throws Exception {
        Method method=ShipperService.class.getDeclaredMethod("error",String.class,String.class,String.class);
        method.setAccessible(true);
        Throwable e=(Throwable)method.invoke(null,"VEHICLE_UNAVAILABLE","vehicleId","Fixture conflict");
        if(cause!=null)e.initCause(cause);return e;
    }
    private static byte[] encoded(String... values)throws Exception {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(bytes)){for(String value:values)JdbcSmokeSupport.value(out,value);}
        return bytes.toByteArray();
    }
    public static void main(String[] args)throws Exception {
        String db="CourierManagement_C05_Test_OFFLINE";
        validateTarget(db,"fixture-server",db);checks++;
        rejects(()->validateTarget("CourierManagement_C04_Test_01","fixture-server","CourierManagement_C04_Test_01"));
        rejects(()->validateTarget(db,"fixture-server","CourierManagement_Stage3Dev"));
        rejects(()->validateTarget(db,"",db));
        verifyIdentity(db,"fixture-server",db,"FIXTURE-SERVER");checks++;
        rejects(()->verifyIdentity(db,"fixture-server","CourierManagement_Stage3Dev","fixture-server"));
        rejects(()->verifyIdentity(db,"fixture-server",db,"different-server"));
        Outcome success=classify(1,null),conflict=classify(2,business(null));
        check(success.kind()==Kind.SUCCESS&&conflict.kind()==Kind.EXPECTED_BUSINESS_CONFLICT,"Classifications");
        check(validRace(List.of(success,conflict)),"Valid race rejected");
        check(!validRace(List.of(success,success)),"Two winners accepted");
        check(!validRace(List.of(conflict,conflict)),"No winner accepted");
        for(SQLException sql:List.of(new SQLException("Lost connection","08S01",0),
                new SQLException("Deadlock","40001",1205),new SQLException("Lock timeout","HYT00",1222),
                new SQLTimeoutException("Query timeout","HYT00",0),new SQLException("Unique but broken connection","08S01",2627))){
            Outcome unexpected=classify(2,sql);
            check(unexpected.kind()==Kind.UNEXPECTED_FAILURE&&unexpected.failure()==sql,"Technical error lost");
            check(!validRace(List.of(success,unexpected)),"False race PASS");
            check(classify(2,business(sql)).kind()==Kind.UNEXPECTED_FAILURE,"Wrapped technical error accepted");
        }
        for(int code:List.of(2601,2627)){
            SQLException sql=new SQLException("UNIQUE","23000",code);Throwable wrapped=business(sql);
            Outcome mapped=classify(2,wrapped);
            check(mapped.kind()==Kind.EXPECTED_BUSINESS_CONFLICT&&mapped.failure().getCause()==sql,"UNIQUE cause not retained");
        }
        Throwable unknown=business(new IllegalStateException("Unknown failure"));
        check(classify(2,unknown).kind()==Kind.UNEXPECTED_FAILURE,"Unknown cause accepted");
        Throwable suppressed=business(new SQLException("UNIQUE","23000",2627));
        suppressed.addSuppressed(new SQLException("Rollback failed","08001",0));
        check(classify(2,suppressed).kind()==Kind.UNEXPECTED_FAILURE,"Suppressed technical error accepted");
        Throwable original=new SQLException("Original","40001",1205),extra=new IOException("Cleanup");
        check(append(original,extra)==original&&original.getSuppressed()[0]==extra,"Cleanup replaced original error");
        check(!Arrays.equals(encoded((String)null),encoded("null")),"NULL encoding ambiguous");
        check(!Arrays.equals(encoded((String)null),encoded("")),"NULL equals empty");
        check(!Arrays.equals(encoded("a","bc"),encoded("ab","c")),"Column boundaries ambiguous");
        check(Arrays.equals(encoded("Người nhận"),encoded("Người nhận")),"UTF-8 unstable");

        Fake fake=new Fake(db,"fixture-server");
        try(JdbcSmokeSupport guard=new JdbcSmokeSupport(db,"fixture-server",fake::open)){
            try(Connection c=guard.open()){
                check(fake.networkTimeout==NETWORK_MS,"Network timeout missing");
                try(PreparedStatement p=c.prepareStatement("SELECT value FROM fixture")){
                    check(fake.lastQueryTimeout==QUERY_SECONDS,"PreparedStatement timeout missing");
                }
                try(CallableStatement p=c.prepareCall("fixture")){
                    check(fake.lastQueryTimeout==QUERY_SECONDS,"CallableStatement timeout missing");
                }
                check(fake.lockSet,"Lock timeout missing");
                byte[] first=fingerprint(c,"tracking_logs","tracking_id");
                byte[] again=fingerprint(c,"tracking_logs","tracking_id");
                check(Arrays.equals(first,again),"Fingerprint unstable");
                fake.nullValue=false;
                check(!Arrays.equals(first,fingerprint(c,"tracking_logs","tracking_id")),"Fingerprint NULL ambiguous");
                rejects(()->fingerprint(c,"tracking_logs; DROP TABLE x","tracking_id"));
            }
            check(guard.safe()&&fake.closed,"Normal connection lifetime not closed");
            check(guard.bounded(()->7)==7,"Bounded task failed");
            boolean[] actions={false,false};
            IOException primary=new IOException("Original test failure");
            Throwable combined=guard.cleanup(primary,List.of(
                    ()->{throw new IOException("First restore failed");},
                    ()->{actions[0]=true;return null;}),
                    ()->{actions[1]=true;throw new SQLException("Audit mismatch","HY000");});
            check(combined==primary&&combined.getSuppressed().length==2,"Cleanup lost original/suppressed errors");
            check(actions[0]&&actions[1],"Cleanup did not continue or skipped audit after failure");
        }
        Fake wrong=new Fake(db,"wrong-server");
        try(JdbcSmokeSupport guard=new JdbcSmokeSupport(db,"fixture-server",wrong::open)){
            rejects(guard::open);
            check(wrong.closed&&!wrong.lockSet,"Wrong instance reached setup/SQL");
        }
        try(JdbcSmokeSupport guard=new JdbcSmokeSupport(db,"fixture-server",fake::open)){
            AssertionError originalFailure=new AssertionError("Race failed");
            SQLException network=new SQLException("Lost socket","08S01",0);
            originalFailure.addSuppressed(network);
            try{guard.bounded(()->{throw originalFailure;});throw new AssertionError("Missing worker failure");}
            catch(AssertionError e){check(e==originalFailure,"Worker failure replaced");}
            check(guard.uncertain()&&!guard.safe(),"Suppressed connection error permits cleanup");
        }
        Fake cancel=new Fake(db,"fixture-server");
        JdbcSmokeSupport guarded=new JdbcSmokeSupport(db,"fixture-server",cancel::open);
        Connection c=guarded.open();
        PreparedStatement p=c.prepareStatement("SELECT pending FROM fixture");
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        Future<Integer> pending=guarded.submit(()->{entered.countDown();release.await(5,TimeUnit.SECONDS);return 1;});
        check(entered.await(2,TimeUnit.SECONDS),"Mock task did not start");
        try{guarded.await(pending,0);throw new AssertionError("Expected Future timeout");}
        catch(TimeoutException expected){checks++;}
        check(guarded.uncertain()&&!guarded.safe(),"Timeout permits cleanup");
        boolean[] unsafeWrites={false};
        guarded.cleanup(new TimeoutException("test"),List.of(()->{unsafeWrites[0]=true;return null;}),
                ()->{unsafeWrites[0]=true;return null;});
        check(!unsafeWrites[0],"Cleanup/audit ran while writer state unknown");
        check(cancel.cancelled.await(2,TimeUnit.SECONDS)&&cancel.aborted.await(2,TimeUnit.SECONDS),"Cancel/abort not requested");
        rejects(guarded::open);
        try{p.executeQuery();throw new AssertionError("Quarantined statement executed");}catch(SQLException expected){checks++;}
        release.countDown();pending.get(2,TimeUnit.SECONDS);
        p.close();c.close();
        check(!guarded.safe(),"Finished/closed Future incorrectly clears quarantine");
        guarded.close();
        System.out.println("C05 JDBC guard offline PASS: "+checks+" assertions; mock JDBC only, no SQL Server.");
    }

    private static final class Fake {
        final String database,server;
        boolean closed,lockSet,nullValue=true;int networkTimeout,lastQueryTimeout;
        final CountDownLatch cancelled=new CountDownLatch(1),aborted=new CountDownLatch(1);
        Fake(String database,String server){this.database=database;this.server=server;}
        Connection open(){
            return (Connection)Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{Connection.class},(proxy,m,a)->{
                return switch(m.getName()){
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy==a[0];
                    case "setNetworkTimeout" -> {networkTimeout=(Integer)a[1];yield null;}
                    case "prepareStatement" -> statement(PreparedStatement.class,(String)a[0]);
                    case "prepareCall" -> statement(CallableStatement.class,(String)a[0]);
                    case "createStatement" -> statement(Statement.class,"");
                    case "close" -> {closed=true;yield null;}
                    case "abort" -> {aborted.countDown();closed=true;yield null;}
                    case "isClosed" -> closed;
                    default -> throw new UnsupportedOperationException(m.getName());
                };
            });
        }
        Object statement(Class<?> type,String sql){
            return Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{type},(proxy,m,a)->{
                return switch(m.getName()){
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy==a[0];
                    case "setQueryTimeout" -> {lastQueryTimeout=(Integer)a[0];yield null;}
                    case "execute" -> {if(!a[0].equals("SET LOCK_TIMEOUT "+LOCK_MS))throw new AssertionError("Unexpected setup SQL");lockSet=true;yield false;}
                    case "executeQuery" -> result(sql);
                    case "close" -> null;
                    case "cancel" -> {cancelled.countDown();yield null;}
                    default -> throw new UnsupportedOperationException(m.getName());
                };
            });
        }
        Object result(String sql){
            boolean identity=sql.startsWith("SELECT DB_NAME()");
            if(!identity&&!sql.endsWith("ORDER BY tracking_id"))throw new AssertionError("PK ordering missing");
            int[] at={0};
            return Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{ResultSet.class},(proxy,m,a)->{
                return switch(m.getName()){
                    case "next" -> ++at[0]==1;
                    case "getString" -> identity?((Integer)a[0]==1?database:server):((Integer)a[0]==1?"1":(nullValue?null:"null"));
                    case "getMetaData" -> Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{ResultSetMetaData.class},(mp,mm,ma)->switch(mm.getName()){
                        case "getColumnCount" -> 2;case "getColumnName" -> (Integer)ma[0]==1?"tracking_id":"note";
                        case "getColumnType" -> (Integer)ma[0]==1?Types.INTEGER:Types.NVARCHAR;
                        default -> throw new UnsupportedOperationException(mm.getName());
                    });
                    case "close" -> null;
                    default -> throw new UnsupportedOperationException(m.getName());
                };
            });
        }
    }
}
