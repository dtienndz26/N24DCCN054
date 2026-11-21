package com.courier.model;
import com.courier.model.enums.VehicleStatus;
import java.math.BigDecimal;

public final class Truck extends Vehicle {
    @Override public com.courier.model.enums.VehicleType getType() {
        return com.courier.model.enums.VehicleType.TRUCK;
    }
    public Truck(int id,String plate,BigDecimal capacity,VehicleStatus status){
        super(id,plate,capacity,status);
    }

@Override public boolean supportsShipment(BigDecimal weight,String serviceCode){
    if(weight==null||weight.signum()<=0)
        return false;
    return weight.compareTo(getCapacityKg()) <= 0 && !"SAME_DAY".equals(serviceCode);
}
}
