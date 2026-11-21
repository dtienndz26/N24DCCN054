package com.courier.factory;

import java.math.BigDecimal;

import com.courier.model.Motorbike;
import com.courier.model.Truck;
import com.courier.model.Van;
import com.courier.model.Vehicle;
import com.courier.model.enums.VehicleStatus;
import com.courier.model.enums.VehicleType;

public final class VehicleFactory {
    private VehicleFactory(){}
    public static Vehicle create(int id,String plate,VehicleType type,BigDecimal capacity,VehicleStatus status){
        java.util.Objects.requireNonNull(type, "VehicleType is required");
        return switch(type){
            case MOTORBIKE->new Motorbike(id,plate,capacity,status);
            case VAN->new Van(id,plate,capacity,status);
            case TRUCK->new Truck(id,plate,capacity,status);
        };
    }
}
