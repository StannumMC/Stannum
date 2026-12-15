package com.atsuishio.superbwarfare.tools;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.Optional;

public class OBB {
    public enum Part {
        EMPTY, WHEEL_LEFT, WHEEL_RIGHT, TURRET, MAIN_ENGINE, SUB_ENGINE, BODY, INTERACTIVE, COLLISION
    }

    public static final Companion Companion = new Companion();
    public static final ThreadLocal<Vector3d[]> AXES_A = new ThreadLocal<>();
    public static final ThreadLocal<Vector3d[]> AXES_B = new ThreadLocal<>();

    public Vector3d center;
    public Part part;

    public OBB(Vector3d center, Vector3d extents, Quaterniond rotation, Part part) {}

    public Vector3d extents() { return null; }
    public Quaterniond rotation() { return null; }
    public void getAxesInto(Vector3d[] out) {}
    public Vector3d[] getAxes() { return null; }
    public int getEmbeddingFace(Vec3 vec3) { return 0; }
    public double getEmbeddingDepth(Vec3 vec3) { return 0.0; }
    public Optional<Vector3d> clip(Vector3d pFrom, Vector3d pTo) { return Optional.empty(); }
    public boolean contains(Vec3 vec3) { return false; }

    public static boolean isColliding(OBB obb, AABB aabb) { return false; }
    public static AABB getWorldAABB(OBB obb) { return null; }
    public static Vec3 rayIntersect(OBB obb, Vec3 start, Vec3 end) { return null; }

    public static final class Companion {
        public boolean isColliding(OBB obb, AABB aabb) { return false; }
        public Vec3 rayIntersect(OBB obb, Vec3 start, Vec3 end) { return null; }
    }
}
