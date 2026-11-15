package com.courier.model;
import com.courier.model.enums.ShipperWorkStatus;

public class Shipper extends Employee {
    private String serviceArea; 
    private ShipperWorkStatus workStatus; 
    private int maxActiveShipments; 
    private Integer vehicleId;
    private int activeCount;

    public Shipper(int id,String name,String phone,String area,ShipperWorkStatus status,int max,Integer vehicleId, int activeCount){
        super(id,name,phone);
        this.serviceArea=area;
        this.workStatus=status;
        this.maxActiveShipments=max;
        this.vehicleId=vehicleId;
        this.activeCount = activeCount;
    }

    public String getServiceArea(){
        return serviceArea;
    } 

    public void setServiceArea(String v){
        serviceArea = v;
    } 

    public ShipperWorkStatus getWorkStatus(){
        return workStatus;
    } 

    public void setWorkStatus(ShipperWorkStatus v){
        workStatus = v;
    } 

    public int getMaxActiveShipments(){
        return maxActiveShipments;
    } 

    public void setMaxActiveShipments(int v){
        maxActiveShipments = v;
    } 

    public Integer getVehicleId(){
        return vehicleId;
    } 
    
    public void setVehicleId(Integer v){
        vehicleId = v;
    }

    public int getActiveCount() {
        return activeCount;
    }

    public void setActiveCount(int v) {
        activeCount = v;
    }

    public boolean isWorking() {
        return workStatus == ShipperWorkStatus.ACTIVE;
    }

    public int getRemainingSlots() {
        return Math.max(0, maxActiveShipments - activeCount);
    }

    public Integer getCurrentVehicleId() {
        return vehicleId;
    }
}
