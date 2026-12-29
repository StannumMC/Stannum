package io.github.stannummc.stannum.compat;

import com.mojang.math.Axis;
import org.joml.Matrix3f;

import java.util.LinkedList;
import java.util.List;

/** Captured by a single sequential map operation on the vehicle's private collision descriptors. */
public final class AircraftRotation {
    private Matrix3f matrix;
    private float yaw, pitch, roll;

    private static final ClassValue<Boolean> STANDARD = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            switch (type.getName()) {
                case "immersive_aircraft.entity.BiplaneEntity", "immersive_aircraft.entity.GyrodyneEntity",
                        "immersive_aircraft.entity.BambooHopperEntity" -> {}
                default -> { return false; }
            }
            try {
                for (; type != null; type = type.getSuperclass()) {
                    if (type.getName().equals("immersive_aircraft.entity.VehicleEntity")) return true;
                    for (var method : type.getDeclaredMethods()) {
                        switch (method.getName()) {
                            case "getAdditionalShapes", "getOffsetBoundingBox", "getVehicleNormalTransformQuantized",
                                    "transformVectorQuantized", "transformVector", "getRoll", "m_146908_", "m_146909_",
                                    "m_20185_", "m_20186_", "m_20189_" -> { return false; }
                        }
                    }
                }
            } catch (SecurityException | LinkageError unavailable) {
                return false;
            }
            return false;
        }
    };

    public static boolean supports(List<?> descriptors, Object vehicle) {
        return descriptors != null && descriptors.getClass() == LinkedList.class && descriptors.size() > 1
                && STANDARD.get(vehicle.getClass());
    }

    // Re-read the three quantized angles for every box. A changed pose invalidates the matrix immediately.
    public Matrix3f matrix(float y, float p, float r) {
        if (matrix == null || yaw != y || pitch != p || roll != r) {
            Matrix3f next = new Matrix3f();
            next.rotate(Axis.f_252436_.m_252977_(-y));
            next.rotate(Axis.f_252529_.m_252977_(p));
            next.rotate(Axis.f_252403_.m_252977_(r));
            yaw = y;
            pitch = p;
            roll = r;
            matrix = next;
        }
        return matrix;
    }
}
