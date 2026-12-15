package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.stannummc.stannum.mixin.vanilla.TacZPoseStackAccess;

import java.util.ArrayList;

/**
 * Mod-agnostic render-thread {@link PoseStack.Pose} pool shared across Bedrock/Geo model renderers
 * (TacZ, SimpleBedrockModel v1/v2, Superb Warfare) without introducing cross-mod class dependencies.
 */
public final class PoseStackPool {
    private static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.poseStackPool", "true"));

    private static final ArrayList<PoseStack.Pose> POOL = new ArrayList<>(32);
    private static int cursor;
    private static PoseStack owner;

    private PoseStackPool() {}

    public static boolean tryPush(PoseStack poses) {
        if (!ENABLED || !RenderSystem.isOnRenderThread()
                || poses == null || poses.getClass() != PoseStack.class
                || (owner != null && owner != poses) || !(poses instanceof TacZPoseStackAccess access)) {
            return false;
        }
        var stack = access.stannum$poses();
        var parent = stack.peekLast();
        if (parent == null) {
            return false;
        }
        PoseStack.Pose borrowed;
        if (cursor == POOL.size()) {
            borrowed = new PoseStack().m_85850_();
            POOL.add(borrowed);
        } else {
            borrowed = POOL.get(cursor);
        }
        borrowed.m_252922_().set(parent.m_252922_());
        borrowed.m_252943_().set(parent.m_252943_());
        stack.addLast(borrowed);
        cursor++;
        owner = poses;
        return true;
    }

    public static void pop(PoseStack poses, boolean pushedFromPool) {
        if (!pushedFromPool || !release(poses)) {
            poses.m_85849_();
        }
    }

    public static void pop(PoseStack poses) {
        if (!release(poses)) {
            poses.m_85849_();
        }
    }

    private static boolean release(PoseStack poses) {
        if (owner != poses || cursor == 0 || poses.m_85850_() != POOL.get(cursor - 1)) {
            return false;
        }
        // This pose belongs to our pool. Embeddium's pop would also retain it in its own cache.
        ((TacZPoseStackAccess) poses).stannum$poses().removeLast();
        if (--cursor == 0) {
            owner = null;
        }
        return true;
    }

    public static void finishDraw() {
        if (owner != null || cursor != 0) {
            owner = null;
            cursor = 0;
            POOL.clear();
        }
    }
}
