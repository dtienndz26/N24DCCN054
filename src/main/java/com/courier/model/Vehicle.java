package com.courier.model;
import java.math.BigDecimal;

import com.courier.model.enums.VehicleStatus;
import com.courier.model.enums.VehicleType;

public abstract class Vehicle {
    private final int id;
    private String plateNumber;
    private BigDecimal capacityKg;
    private VehicleStatus status;

    protected Vehicle(int id,String plate,BigDecimal capacity,VehicleStatus status){
        this.id=id;
        this.plateNumber=plate;
        this.capacityKg=capacity;
        this.status=status;
    }

    public abstract boolean supportsShipment(BigDecimal weightKg,String serviceCode);
    public abstract VehicleType getType();

    public int getId(){
        return id;
    }

    public String getPlateNumber(){
        return plateNumber;
    }

    public void setPlateNumber(String v){
        plateNumber=v;
    }

    public BigDecimal getCapacityKg(){
        return capacityKg;
    }

    public void setCapacityKg(BigDecimal v){
        capacityKg=v;
    }

    public VehicleStatus getStatus(){
        return status;
    }

    public void setStatus(VehicleStatus v){
        status=v;
    }
}
