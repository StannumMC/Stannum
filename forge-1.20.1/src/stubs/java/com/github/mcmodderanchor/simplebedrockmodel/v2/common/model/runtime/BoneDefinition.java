package com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public interface BoneDefinition {
    String name();
    int index();
    int parentIndex();
    int[] children();
    float pivotX();
    float pivotY();
    float pivotZ();
    float bindX();
    float bindY();
    float bindZ();
    Quaternionf bindRotation();
    Vector3f bindEulerRotation();
    Matrix4f bindLocalTransform();
    Matrix3f bindLocalNormalTransform();
    Matrix4f foldedParentTransform();
    Matrix3f foldedParentNormalTransform();
    boolean rotateAroundPivot();
}
