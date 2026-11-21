package com.courier.model;
import com.courier.model.enums.VehicleStatus;
import java.math.BigDecimal;

public final class Motorbike extends Vehicle {
    @Override public com.courier.model.enums.VehicleType getType() {
        return com.courier.model.enums.VehicleType.MOTORBIKE;
    }
    public Motorbike(int id,String plate,BigDecimal capacity,VehicleStatus status){
        super(id,plate,capacity,status);
    }

@Override public boolean supportsShipment(BigDecimal weight,String serviceCode){
    if(weight==null||weight.signum()<=0)
        return false;
    return weight.compareTo(new BigDecimal("20")) <= 0 && weight.compareTo(getCapacityKg()) <= 0;
}
}
