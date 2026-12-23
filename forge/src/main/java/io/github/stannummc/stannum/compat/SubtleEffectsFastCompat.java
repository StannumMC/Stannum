package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.extensions.IForgeBlockEntity;

import java.util.Collection;

/**
 * Ultra-tiny, 100% C2-inlinable runtime fast paths for:
 * <ol>
 *   <li>SubtleEffects particle frustum culling ({@code CommonMixinLogic.shouldRenderParticle})</li>
 *   <li>Entity frustum culling without {@code AABB.inflate(0.5)} allocation ({@code EntityRenderer.m_5523_})</li>
 *   <li>Zero-allocation cached resource-pack presence queries ({@code Util.isBCWPPackLoaded})</li>
 * </ol>
 *
 * <p>Round 2 redesign: zero reflection, zero {@code RenderSystem.isOnRenderThread()}, zero {@code volatile}
 * reads, zero per-particle matrix checks, zero {@code try/catch}. Every hot frustum method is strictly
 * under {@code 80} bytecodes and delegates directly to {@link FastFrustumPlanes} stored on {@link Frustum}.
 *
 * <p>Controlled by {@code -Dstannum.subtleEffectsFast=false}.
 */
public final class SubtleEffectsFastCompat {
    public static final String PROPERTY = "stannum.subtleEffectsFast";
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));

    // Zero-alloc resource pack cache for SubtleEffects Util.isBCWPPackLoaded().
    // PackRepository mutators (reload/setSelected/addPack/removePack) always assign a new List instance
    // to PackRepository.f_10499_ (returned directly by m_10524_()), so identity + size guarantees automatic
    // invalidation on every resource pack reload or toggle without scanning via Stream.
    private static volatile PackRepository cachedRepo;
    private static volatile Collection<Pack> cachedSelectedPacks;
    private static volatile int cachedSelectedSize = -1;
    private static volatile String cachedBcwpId;
    private static volatile boolean cachedBcwpLoaded;

    // Render-thread-only hoisted per-pass state for ParticleEngine.render(..., Frustum).
    // Guarded ONCE at pass entry by RenderSystem.isOnRenderThread(), cleared in finally, zero ThreadLocal / allocs.
    private static int passDepth;
    public static boolean passActive;
    private static Camera passCamera;
    private static double passCamX;
    private static double passCamY;
    private static double passCamZ;
    private static Frustum passFrustum;
    private static FastFrustumPlanes passFastPlanes;

    private SubtleEffectsFastCompat() {}

    /**
     * Hoists the active SubtleEffects culling {@link Frustum}, {@link FastFrustumPlanes}, and
     * {@link Camera} position ONCE at entry to {@code ParticleEngine.render(..., Frustum)}.
     * Re-entrant safe: nested passes fall back to uncached per-particle lookup.
     */
    public static boolean beginParticleRenderPass(Camera camera, Frustum frustum) {
        if (!RenderSystem.isOnRenderThread()) {
            return false;
        }
        return beginParticleRenderPassUnchecked(camera, frustum);
    }

    /**
     * Core pass-entry helper (also callable directly from headless offline tests without GLFW init).
     */
    public static boolean beginParticleRenderPassUnchecked(Camera camera, Frustum frustum) {
        int depth = passDepth + 1;
        passDepth = depth;
        if (depth == 1) {
            Vec3 pos = camera != null ? camera.m_90583_() : null;
            if (pos != null) {
                passCamera = camera;
                passCamX = pos.f_82479_;
                passCamY = pos.f_82480_;
                passCamZ = pos.f_82481_;
            } else {
                passCamera = null;
            }
            passFrustum = frustum;
            passFastPlanes = (frustum != null && frustum.getClass() == Frustum.class
                    && frustum instanceof FastFrustumPlanes fast) ? fast : null;
            passActive = true;
        } else {
            // Nested ParticleEngine.render: disable hoisted fast path so inner/outer passes stay exact.
            passActive = false;
            passCamera = null;
            passFrustum = null;
            passFastPlanes = null;
        }
        return true;
    }

    /**
     * Clears hoisted per-pass references in {@code ParticleEngine.render}'s {@code finally} handler.
     */
    public static void endParticleRenderPass(boolean entered) {
        if (!entered) {
            return;
        }
        if (--passDepth <= 0) {
            passDepth = 0;
            passActive = false;
            passCamera = null;
            passFrustum = null;
            passFastPlanes = null;
        }
    }

    /**
     * Ultra-tiny (<50B) distance² check using hoisted {@code passCamX/Y/Z} inside {@code ParticleEngine.render},
     * falling back cleanly to {@code camera.m_90583_()} if called outside the active render pass.
     */
    public static boolean isWithinDistanceSq(Camera camera, double px, double py, double pz, double maxDistSq) {
        double dx;
        double dy;
        double dz;
        if (passCamera == camera) {
            dx = passCamX - px;
            dy = passCamY - py;
            dz = passCamZ - pz;
        } else {
            Vec3 pos = camera.m_90583_();
            dx = pos.f_82479_ - px;
            dy = pos.f_82480_ - py;
            dz = pos.f_82481_ - pz;
        }
        return dx * dx + dy * dy + dz * dz < maxDistSq;
    }

    /**
     * Ultra-tiny (<45B) in-pass particle frustum check bypassing {@code Minecraft.getInstance()},
     * {@code LevelRenderer}, {@code FrustumGetter}, {@code getClass()}, and {@code instanceof FastFrustumPlanes}.
     */
    public static boolean isParticleVisibleInPass(Particle particle) {
        FastFrustumPlanes fast = passFastPlanes;
        if (fast != null) {
            AABB aabb = particle.m_107277_();
            if (aabb == null) {
                return false;
            }
            if (fast.stannum$testAabbFast(aabb)) {
                return true;
            }
            return aabb.f_82288_ == Double.NEGATIVE_INFINITY && isInfiniteExtent(aabb);
        }
        Frustum frustum = passFrustum;
        return frustum != null && isParticleVisible(frustum, particle);
    }

    /**
     * Ultra-tiny (<55B) particle frustum check without {@code AABB.equals(INFINITE_EXTENT_AABB)}'s
     * six {@code Double.compare} calls in the usual finite case.
     */
    public static boolean isParticleVisible(Frustum frustum, Particle particle) {
        if (frustum == null || particle == null) {
            return false;
        }
        AABB aabb = particle.m_107277_();
        return aabb != null && isAabbVisible(frustum, aabb);
    }

    /**
     * Ultra-tiny (<65B) exact AABB visibility check matching {@link Frustum#m_113029_(AABB)}.
     * Custom {@link Frustum} subclasses (e.g. Iris/Oculus shadow frustums) always delegate to
     * {@link Frustum#m_113029_(AABB)}.
     */
    public static boolean isAabbVisible(Frustum frustum, AABB aabb) {
        if (frustum.getClass() == Frustum.class && frustum instanceof FastFrustumPlanes fast) {
            if (fast.stannum$testAabbFast(aabb)) {
                return true;
            }
            return aabb.f_82288_ == Double.NEGATIVE_INFINITY && isInfiniteExtent(aabb);
        }
        return frustum.m_113029_(aabb);
    }

    private static boolean isInfiniteExtent(AABB aabb) {
        return aabb.f_82289_ == Double.NEGATIVE_INFINITY
                && aabb.f_82290_ == Double.NEGATIVE_INFINITY
                && aabb.f_82291_ == Double.POSITIVE_INFINITY
                && aabb.f_82292_ == Double.POSITIVE_INFINITY
                && aabb.f_82293_ == Double.POSITIVE_INFINITY;
    }

    /**
     * Direct scalar 6-double frustum check with zero {@code AABB} allocation.
     */
    public static boolean isBoxVisibleScalar(Frustum frustum,
                                             double minX, double minY, double minZ,
                                             double maxX, double maxY, double maxZ) {
        if (frustum.getClass() == Frustum.class && frustum instanceof FastFrustumPlanes fast) {
            return fast.stannum$testBoxFast(minX, minY, minZ, maxX, maxY, maxZ);
        }
        return frustum.m_113029_(new AABB(minX, minY, minZ, maxX, maxY, maxZ));
    }

    /**
     * Zero-allocation replacement for {@code EntityRenderer.m_5523_} lines 52–57:
     * {@code AABB aabb = entity.getBoundingBoxForCulling().inflate(0.5); if (aabb.hasNaN() || aabb.getSize() == 0.0) aabb = new AABB(x-2..); return frustum.isVisible(aabb);}.
     */
    public static boolean isEntityVisible(Entity entity, Frustum frustum) {
        AABB raw = entity.m_6921_();
        double minX = raw.f_82288_ - 0.5D;
        double minY = raw.f_82289_ - 0.5D;
        double minZ = raw.f_82290_ - 0.5D;
        double maxX = raw.f_82291_ + 0.5D;
        double maxY = raw.f_82292_ + 0.5D;
        double maxZ = raw.f_82293_ + 0.5D;
        if (Double.isNaN(minX) || Double.isNaN(minY) || Double.isNaN(minZ)
                || Double.isNaN(maxX) || Double.isNaN(maxY) || Double.isNaN(maxZ)
                || ((maxX - minX) + (maxY - minY) + (maxZ - minZ)) / 3.0D == 0.0D) {
            double ex = entity.m_20185_();
            double ey = entity.m_20186_();
            double ez = entity.m_20189_();
            minX = ex - 2.0D; minY = ey - 2.0D; minZ = ez - 2.0D;
            maxX = ex + 2.0D; maxY = ey + 2.0D; maxZ = ez + 2.0D;
        } else if (minX == Double.NEGATIVE_INFINITY
                && minY == Double.NEGATIVE_INFINITY
                && minZ == Double.NEGATIVE_INFINITY
                && maxX == Double.POSITIVE_INFINITY
                && maxY == Double.POSITIVE_INFINITY
                && maxZ == Double.POSITIVE_INFINITY) {
            return frustum.getClass() == Frustum.class
                    || frustum.m_113029_(IForgeBlockEntity.INFINITE_EXTENT_AABB);
        }
        return isBoxVisibleScalar(frustum, minX, minY, minZ, maxX, maxY, maxZ);
    }

    /**
     * Zero-allocation cached equivalent of
     * {@code Minecraft.getInstance().getResourcePackRepository().getSelectedIds().contains(bcwpPackId)}.
     */
    public static boolean isBCWPPackLoaded(String bcwpPackId) {
        if (bcwpPackId == null) {
            return false;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc == null) {
            return false;
        }
        return isPackSelected(mc.m_91099_(), bcwpPackId);
    }

    /**
     * Testable core for {@link #isBCWPPackLoaded(String)} operating directly on a {@link PackRepository}.
     */
    public static boolean isPackSelected(PackRepository repo, String packId) {
        if (repo == null || packId == null) {
            return false;
        }
        Collection<Pack> selected = repo.m_10524_();
        if (selected == null) {
            return false;
        }
        int size = selected.size();
        if (repo == cachedRepo
                && selected == cachedSelectedPacks
                && size == cachedSelectedSize
                && packId.equals(cachedBcwpId)) {
            return cachedBcwpLoaded;
        }
        boolean found = false;
        for (Pack pack : selected) {
            if (pack != null && packId.equals(pack.m_10446_())) {
                found = true;
                break;
            }
        }
        cachedRepo = repo;
        cachedSelectedPacks = selected;
        cachedSelectedSize = size;
        cachedBcwpId = packId;
        cachedBcwpLoaded = found;
        return found;
    }

    /** Explicitly clears the cached pack state (e.g., on resource reload hooks or tests). */
    public static void invalidatePackCache() {
        cachedRepo = null;
        cachedSelectedPacks = null;
        cachedSelectedSize = -1;
        cachedBcwpId = null;
        cachedBcwpLoaded = false;
    }
}
