package com.courier.service;

import com.courier.dao.*;
import com.courier.model.Vehicle;
import com.courier.model.enums.*;
import java.math.BigDecimal;
import java.util.*;

public class VehicleService {
    private final VehicleDAO dao = new VehicleDAO();

    public List<Vehicle> list() {
        return ServiceSupport.read(dao::findAll);
    }

    public int create(
            String plate,
            VehicleType type,
            BigDecimal capacity
    ) {
        validate(plate, capacity);
        return ServiceSupport.tx(c ->
                dao.insert(
                        c,
                        plate.trim(),
                        type,
                        capacity,
                        VehicleStatus.ACTIVE
                )
        );
    }

    public void update(Vehicle v, VehicleType type) {
        validate(
                v.getPlateNumber(),
                v.getCapacityKg()
        );
        ServiceSupport.tx(c -> {
            Vehicle old = dao.lockById(c, v.getId());
            if (old == null) {
                throw new IllegalArgumentException(
                        "Không tìm thấy xe."
                );
            }

            if (dao.hasActiveAssignments(c, v.getId())
                    && (old.getCapacityKg().compareTo(
                            v.getCapacityKg()) != 0
                    || !old.getClass().equals(v.getClass()))) {
                throw new IllegalArgumentException(
                        "Không đổi loại xe/sức chứa "
                        + "khi còn assignment ACTIVE."
                );
            }

            if (v.getStatus() != VehicleStatus.ACTIVE
                    && dao.hasActiveAssignments(c, v.getId())) {
                throw new IllegalArgumentException(
                        "Không thể bảo trì/ngừng xe "
                        + "khi còn assignment ACTIVE."
                );
            }

            dao.update(c, v, type);
            return null;
        });
    }

    public void deleteUnused(int id) {
        ServiceSupport.tx(c -> {
            dao.deleteUnused(c, id);
            return null;
        });
    }

    private static void validate(String p, BigDecimal c) {
        if (p == null || p.isBlank() || p.length() > 20) {
            throw new IllegalArgumentException(
                    "Biển số bắt buộc, tối đa 20 ký tự."
            );
        }
        if (c == null || c.signum() <= 0) {
            throw new IllegalArgumentException(
                    "Tải trọng phải lớn hơn 0."
            );
        }
    }
}
