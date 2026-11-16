package com.courier.service;

import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Test-only JDBC lifetime guard. A forced cancellation permanently quarantines this run. */
final class JdbcSmokeSupport implements AutoCloseable {
    static final int LOCK_MS=3000, QUERY_SECONDS=5, NETWORK_MS=8000, OP_SECONDS=30;
    @FunctionalInterface interface Opener { Connection open() throws SQLException; }
    enum Kind { SUCCESS, EXPECTED_BUSINESS_CONFLICT, UNEXPECTED_FAILURE }
    record Outcome(int shipperId, Kind kind, Throwable failure) { }
    static final class Blocked extends Exception { Blocked(String message){super(message);} }
    private final String database, server;
    private final Opener opener;
    private final ExecutorService workers=Executors.newCachedThreadPool(daemon("c05-test"));
    private final ExecutorService controls=Executors.newCachedThreadPool(daemon("c05-jdbc-control"));
    private final Set<Connection> connections=ConcurrentHashMap.newKeySet();
    private final Set<Statement> statements=ConcurrentHashMap.newKeySet();
    private final AtomicInteger active=new AtomicInteger(), opening=new AtomicInteger();
    private final AtomicBoolean uncertain=new AtomicBoolean();
    private final List<Throwable> controlErrors=new CopyOnWriteArrayList<>();

    JdbcSmokeSupport(String database,String server,Opener opener){this.database=database;this.server=server;this.opener=opener;}
    private static ThreadFactory daemon(String name){return r->{Thread t=new Thread(r,name);t.setDaemon(true);return t;};}
    static void validateTarget(String database,String server,String environment) {
        if(database==null||!database.startsWith("CourierManagement_C05_Test_")||!database.equals(environment)
                ||server==null||server.isBlank())
            throw new IllegalArgumentException("Can approved database/server va COURIER_DB_DATABASE trung khop.");
    }
    static void verifyIdentity(String expectedDb,String expectedServer,String actualDb,String actualServer)throws SQLException {
        if(!expectedDb.equals(actualDb)||!expectedServer.equalsIgnoreCase(actualServer))
            throw new SQLException("Sai approved database hoac SQL Server instance; dung truoc DML.","HY000");
    }
    boolean safe(){return !uncertain.get()&&active.get()==0&&opening.get()==0&&connections.isEmpty()&&statements.isEmpty();}
    boolean uncertain(){return uncertain.get();}
    List<Throwable> controlErrors(){return List.copyOf(controlErrors);}

    Connection open()throws SQLException {
        if(uncertain.get())throw new SQLException("Run quarantined; kiem tra database thu cong.","HY000");
        opening.incrementAndGet();
        Connection raw=null;
        try {
            raw=opener.open();connections.add(raw);
            if(uncertain.get())throw new SQLException("Run quarantined while opening JDBC.","HY000");
            raw.setNetworkTimeout(controls,NETWORK_MS);
            Connection c=wrap(raw);
            try {
                try(PreparedStatement p=c.prepareStatement("SELECT DB_NAME(), CONVERT(NVARCHAR(128), SERVERPROPERTY('ServerName'))");
                    ResultSet r=p.executeQuery()) {
                    if(!r.next())throw new SQLException("Khong doc duoc database/server.","HY000");
                    verifyIdentity(database,server,r.getString(1),r.getString(2));
                }
                try(Statement p=c.createStatement()){p.execute("SET LOCK_TIMEOUT "+LOCK_MS);}
                return c;
            } catch(Throwable e) {
                try{c.close();}catch(Throwable close){e.addSuppressed(close);}
                if(e instanceof SQLException sql)throw sql;
                if(e instanceof RuntimeException runtime)throw runtime;
                if(e instanceof Error error)throw error;
                throw new SQLException(e);
            }
        } catch(SQLException | RuntimeException | Error e) {
            if(raw!=null&&connections.contains(raw)){
                try{raw.close();connections.remove(raw);}catch(Throwable close){uncertain.set(true);e.addSuppressed(close);}
            }
            throw e;
        } finally {opening.decrementAndGet();}
    }

    private Connection wrap(Connection raw) {
        return (Connection)Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{Connection.class},(proxy,m,a)->{
            if(uncertain.get()&&Set.of("prepareStatement","prepareCall","createStatement","commit").contains(m.getName()))
                throw new SQLException("Run quarantined; no new SQL/commit allowed.","HY000");
            if(m.getName().equals("unwrap"))throw new SQLException("Unwrap khong duoc phep trong smoke.");
            try {
                Object value=m.invoke(raw,a);
                if(m.getName().equals("close"))connections.remove(raw);
                if(value instanceof Statement statement){
                    try{statement.setQueryTimeout(QUERY_SECONDS);}
                    catch(Throwable e){try{statement.close();}catch(Throwable close){e.addSuppressed(close);}throw e;}
                    statements.add(statement);
                    Class<?> type=statement instanceof CallableStatement?CallableStatement.class:
                            statement instanceof PreparedStatement?PreparedStatement.class:Statement.class;
                    return Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{type},(sp,sm,sa)->{
                        if(uncertain.get()&&sm.getName().startsWith("execute"))throw new SQLException("Run quarantined.","HY000");
                        if(sm.getName().equals("getConnection"))return proxy;
                        if(sm.getName().equals("unwrap"))throw new SQLException("Unwrap khong duoc phep trong smoke.");
                        try {
                            Object result=sm.invoke(statement,sa);
                            if(sm.getName().equals("close"))statements.remove(statement);
                            return result;
                        } catch(InvocationTargetException e){throw e.getCause();}
                    });
                }
                return value;
            } catch(InvocationTargetException e){
                if(m.getName().equals("close")||m.getName().equals("rollback"))uncertain.set(true);
                throw e.getCause();
            }
        });
    }

    <T> Future<T> submit(Callable<T> action) {
        return workers.submit(()->{
            active.incrementAndGet();
            try{return action.call();}finally{active.decrementAndGet();}
        });
    }
    <T> T await(Future<T> future,int seconds)throws Exception {
        try{return future.get(seconds,TimeUnit.SECONDS);}
        catch(TimeoutException | InterruptedException e){
            quarantine();
            if(e instanceof InterruptedException)Thread.currentThread().interrupt();
            throw e;
        } catch(ExecutionException e){
            Throwable cause=e.getCause();
            if(hasConnectionFailure(cause))quarantine();
            if(cause instanceof Exception ex)throw ex;
            if(cause instanceof Error error)throw error;
            throw new RuntimeException(cause);
        }
    }
    <T> T bounded(Callable<T> action)throws Exception {return await(submit(action),OP_SECONDS);}
    Throwable cleanup(Throwable original,List<Callable<Void>> restore,Callable<Void> audit){
        Throwable failure=original;
        for(Callable<Void> action:restore){
            if(!safe())break;
            try{bounded(action);}catch(Throwable e){failure=append(failure,e);}
        }
        if(safe())try{bounded(audit);}catch(Throwable e){failure=append(failure,e);}
        return failure;
    }
    private static boolean hasConnectionFailure(Throwable error){
        Set<Throwable> seen=Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<Throwable> pending=new ArrayDeque<>();pending.add(error);
        while(!pending.isEmpty()){
            Throwable e=pending.remove();if(!seen.add(e))continue;
            if(e instanceof SQLException sql){
                if(sql.getSQLState()!=null&&sql.getSQLState().startsWith("08"))return true;
                if(sql.getNextException()!=null)pending.add(sql.getNextException());
            }
            if(e.getCause()!=null)pending.add(e.getCause());
            pending.addAll(Arrays.asList(e.getSuppressed()));
        }
        return false;
    }
    private void quarantine(){
        uncertain.set(true); // Even a successful abort is not proof that a commit did not happen.
        for(Statement s:statements)try{controls.submit(()->{try{s.cancel();}catch(Throwable e){controlErrors.add(e);}});}catch(RejectedExecutionException e){controlErrors.add(e);}
        for(Connection c:connections)try{controls.submit(()->{try{c.abort(controls);}catch(Throwable e){controlErrors.add(e);}});}catch(RejectedExecutionException e){controlErrors.add(e);}
    }
    static Outcome classify(int shipper,Throwable error){
        if(error==null)return new Outcome(shipper,Kind.SUCCESS,null);
        if(error instanceof ShipperService.ShipperException business
                &&business.getCode().equals(ShipperService.VEHICLE_UNAVAILABLE)){
            boolean uniqueOnly=true;
            Set<Throwable> seen=Collections.newSetFromMap(new IdentityHashMap<>());
            Deque<Throwable> pending=new ArrayDeque<>();pending.add(error);
            while(!pending.isEmpty()){
                Throwable t=pending.remove();if(!seen.add(t))continue;
                if(t instanceof SQLException sql){
                    if((sql.getErrorCode()!=2601&&sql.getErrorCode()!=2627)
                            ||sql.getSQLState()==null||!sql.getSQLState().startsWith("23"))uniqueOnly=false;
                    if(sql.getNextException()!=null)pending.add(sql.getNextException());
                }else if(t!=error)uniqueOnly=false;
                if(t.getCause()!=null)pending.add(t.getCause());
                pending.addAll(Arrays.asList(t.getSuppressed()));
            }
            if(uniqueOnly)return new Outcome(shipper,Kind.EXPECTED_BUSINESS_CONFLICT,error);
        }
        return new Outcome(shipper,Kind.UNEXPECTED_FAILURE,error);
    }
    static boolean validRace(List<Outcome> outcomes){
        return outcomes.size()==2&&outcomes.stream().filter(r->r.kind()==Kind.SUCCESS).count()==1
                &&outcomes.stream().filter(r->r.kind()==Kind.EXPECTED_BUSINESS_CONFLICT).count()==1;
    }
    static Throwable append(Throwable original,Throwable additional){
        if(original==null)return additional;
        if(original!=additional)original.addSuppressed(additional);
        return original;
    }
    static void report(Throwable error){report(error,Collections.newSetFromMap(new IdentityHashMap<>()));}
    private static void report(Throwable error,Set<Throwable> seen){
        if(error==null||!seen.add(error))return;
        System.err.println(error.getClass().getName()+": "+error.getMessage());
        if(error instanceof SQLException sql){
            System.err.println("SQLState="+sql.getSQLState()+"; errorCode="+sql.getErrorCode());
            report(sql.getNextException(),seen);
        }
        report(error.getCause(),seen);
        for(Throwable extra:error.getSuppressed())report(extra,seen);
    }

    /** Stable PK order, metadata, row boundaries and length-prefixed UTF-8 values; NULL is -1. */
    static byte[] fingerprint(Connection c,String table,String primaryKey)throws Exception {
        Map<String,String> allowed=Map.of("assignments","assignment_id","shipments","shipment_id",
                "tracking_logs","tracking_id","shippers","shipper_id");
        if(!Objects.equals(allowed.get(table),primaryKey))throw new IllegalArgumentException("Unknown table/key");
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        try(DataOutputStream out=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),digest));
            PreparedStatement p=c.prepareStatement("SELECT * FROM dbo."+table+" ORDER BY "+primaryKey);
            ResultSet r=p.executeQuery()) {
            ResultSetMetaData metadata=r.getMetaData();int columns=metadata.getColumnCount();
            out.writeInt(columns);
            for(int i=1;i<=columns;i++){value(out,metadata.getColumnName(i));out.writeInt(metadata.getColumnType(i));}
            long count=0;
            while(r.next()){
                out.writeInt(columns);count++;
                for(int i=1;i<=columns;i++)value(out,r.getString(i));
            }
            out.writeInt(-2);out.writeLong(count);
        }
        return digest.digest();
    }
    static void value(DataOutputStream out,String value)throws IOException {
        if(value==null){out.writeInt(-1);return;}
        byte[] bytes=value.getBytes(StandardCharsets.UTF_8);out.writeInt(bytes.length);out.write(bytes);
    }
    @Override public void close(){
        if(!safe())quarantine();
        workers.shutdown();
        try{if(!workers.awaitTermination(3,TimeUnit.SECONDS)){quarantine();workers.shutdownNow();}}
        catch(InterruptedException e){quarantine();workers.shutdownNow();Thread.currentThread().interrupt();}
        controls.shutdown();
        try{if(!controls.awaitTermination(2,TimeUnit.SECONDS)){
            controlErrors.add(new Blocked("Cancel/abort controls did not terminate; manual inspection required."));
            controls.shutdownNow();
        }}catch(InterruptedException e){controlErrors.add(e);controls.shutdownNow();Thread.currentThread().interrupt();}
    }
}
