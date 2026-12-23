package com.github.mcmodderanchor.simplebedrockmodel.v1.common.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.objects.ObjectList;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public class BedrockBone {
    public ObjectList<BedrockCube> cubes;
    public ObjectList<BedrockMesh> meshes;
    public BedrockBone parent;
    public int index;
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
    public boolean mirror;

    public void translateAndRotateAndScale(PoseStack poseStack) {}
    public boolean hasCubesInTree() { return false; }
    public boolean hasMeshesInTree() { return false; }
    public ObjectList<BedrockBone> getChildren() { return null; }
}
