package com.courier.model;
import java.time.LocalDateTime;

import com.courier.model.enums.AssignmentEndReason;
import com.courier.model.enums.AssignmentStatus;

public class Assignment { 
    private final int id, shipmentId, shipperId, vehicleId; 
    private final LocalDateTime assignedAt, endedAt; 
    private final AssignmentStatus status; 
    private final AssignmentEndReason endReason;

    public Assignment(int id,int shipmentId,int shipperId,int vehicleId,LocalDateTime assignedAt,LocalDateTime endedAt,AssignmentStatus status,AssignmentEndReason reason){
        this.id=id;
        this.shipmentId=shipmentId;
        this.shipperId=shipperId;
        this.vehicleId=vehicleId;
        this.assignedAt=assignedAt;
        this.endedAt=endedAt;
        this.status=status;
        this.endReason=reason;
    }

    public int getId(){
        return id;
    } 

    public int getShipmentId(){
        return shipmentId;
    } 

    public int getShipperId(){
        return shipperId;
    } 
    
    public int getVehicleId(){
        return vehicleId;
    } 
    
    public LocalDateTime getAssignedAt(){
        return assignedAt;
    } 
    
    public LocalDateTime getEndedAt(){
        return endedAt;
    } 
    
    public AssignmentStatus getStatus(){
        return status;
    } 
    
    public AssignmentEndReason getEndReason(){
        return endReason;
    } 
}
