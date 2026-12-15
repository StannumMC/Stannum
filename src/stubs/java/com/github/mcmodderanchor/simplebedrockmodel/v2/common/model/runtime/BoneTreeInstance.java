package com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime;

import com.maydaymemory.mae.basic.Pose;
import org.joml.Matrix4f;

public abstract class BoneTreeInstance {
    public BoneState getBone(String name) { return null; }
    public BoneState getBone(int index) { return null; }
    public int boneCount() { return 0; }
    public Matrix4f getGlobalTransform(int index) { return null; }
    public void applyPose(Pose pose) {}
}
