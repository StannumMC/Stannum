package com.maydaymemory.mae.basic;

import org.joml.Quaternionfc;
import org.joml.Vector3fc;

public interface RotationView {
    Quaternionfc asQuaternion();
    Vector3fc asEulerAngle();
}
