package com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public class BoneState {
    public float x;
    public float y;
    public float z;
    public Quaternionf rotation;
    public Vector3f rotationInEuler;
    public float xScale;
    public float yScale;
    public float zScale;
    public boolean visible;
    public boolean illuminated;

    public BoneDefinition definition() { return null; }
    public String name() { return null; }
    public int index() { return 0; }
    public int parentIndex() { return -1; }
    public int[] children() { return null; }
    public void translateAndRotateAndScale(PoseStack poseStack) {}
    public Matrix4f getLocalTransform() { return null; }
    public Matrix4f getGlobalTransform(BoneTreeInstance instance) { return null; }
}
