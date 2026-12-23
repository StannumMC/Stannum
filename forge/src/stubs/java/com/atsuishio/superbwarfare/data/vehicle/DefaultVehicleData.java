package com.atsuishio.superbwarfare.data.vehicle;

import com.atsuishio.superbwarfare.data.vehicle.subdata.SeatInfo;
import java.util.List;

public class DefaultVehicleData {
    public boolean isDefaultData = true;

    public List<SeatInfo> seats() {
        return List.of();
    }
}
