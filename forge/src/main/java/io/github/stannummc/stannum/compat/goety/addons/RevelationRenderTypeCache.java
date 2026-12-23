package io.github.stannummc.stannum.compat.goety.addons;

import com.mega.revelationfix.client.citadel.GRRenderTypes;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import z1gned.goetyrevelation.client.event.NetherStarShaders;
import z1gned.goetyrevelation.client.shader.core.NetherStarShaderInstance;
import z1gned.goetyrevelation.client.util.NetherStarTextures;

import java.lang.ref.WeakReference;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * RenderType memoization, per-tick Curios halo lookup cache, and non-fallthrough cosmic shader
 * uniform uploader shared across {@code GoetyRevelation} ({@code 2.3.1} - {@code 2.3.6}) and
 * {@code RevelationFix} ({@code 4.0} - {@code 4.9}).
 */
public final class RevelationRenderTypeCache {
    private static final ConcurrentHashMap<ResourceLocation, RenderType> VANILLA_ENERGY_SWIRL_UNIT =
            new ConcurrentHashMap<>(8);
    private static final ConcurrentHashMap<ResourceLocation, RenderType> GR_ENERGY_SWIRL_UNIT =
            new ConcurrentHashMap<>(8);
    private static final Function<ResourceLocation, RenderType> VANILLA_SWIRL_FACTORY =
            loc -> RenderType.m_110436_(loc, 1.0F, 1.0F);
    private static final Function<ResourceLocation, RenderType> GR_SWIRL_FACTORY =
            loc -> GRRenderTypes.m_110436_(loc, 1.0F, 1.0F);

    private static final int HALO_TABLE_SIZE = 32;
    private static final int HALO_TABLE_MASK = HALO_TABLE_SIZE - 1;
    private static final int FLAG_HAS_HALO_COMPUTED = 1;
    private static final int FLAG_HAS_HALO_VALUE = 2;
    private static final int FLAG_BROKEN_HALO_COMPUTED = 4;
    private static final int FLAG_BROKEN_HALO_VALUE = 8;

    private static final ThreadLocal<HaloSlot[]> HALO_TICK_CACHE = ThreadLocal.withInitial(() -> {
        HaloSlot[] slots = new HaloSlot[HALO_TABLE_SIZE];
        for (int i = 0; i < HALO_TABLE_SIZE; i++) {
            slots[i] = new HaloSlot();
        }
        return slots;
    });

    private static final ThreadLocal<float[]> COSMIC_UV_SCRATCH = ThreadLocal.withInitial(() -> new float[4]);

    private RevelationRenderTypeCache() {
    }

    public static RenderType vanillaEnergySwirl(ResourceLocation texture, float u, float v) {
        if (texture != null && u == 1.0F && v == 1.0F) {
            return VANILLA_ENERGY_SWIRL_UNIT.computeIfAbsent(texture, VANILLA_SWIRL_FACTORY);
        }
        return RenderType.m_110436_(texture, u, v);
    }

    public static RenderType grEnergySwirl(ResourceLocation texture, float u, float v) {
        if (texture != null && u == 1.0F && v == 1.0F) {
            return GR_ENERGY_SWIRL_UNIT.computeIfAbsent(texture, GR_SWIRL_FACTORY);
        }
        return GRRenderTypes.m_110436_(texture, u, v);
    }

    public static boolean getCachedHasHalo(LivingEntity entity, Predicate<LivingEntity> fallback) {
        if (entity == null) {
            return false;
        }
        HaloSlot slot = findOrPrepareSlot(entity);
        if ((slot.flags & FLAG_HAS_HALO_COMPUTED) != 0) {
            return (slot.flags & FLAG_HAS_HALO_VALUE) != 0;
        }
        boolean result = fallback.test(entity);
        slot.flags |= FLAG_HAS_HALO_COMPUTED | (result ? FLAG_HAS_HALO_VALUE : 0);
        return result;
    }

    public static boolean getCachedHasBrokenHalo(LivingEntity entity, Predicate<LivingEntity> fallback) {
        if (entity == null) {
            return false;
        }
        HaloSlot slot = findOrPrepareSlot(entity);
        if ((slot.flags & FLAG_BROKEN_HALO_COMPUTED) != 0) {
            return (slot.flags & FLAG_BROKEN_HALO_VALUE) != 0;
        }
        boolean result = fallback.test(entity);
        slot.flags |= FLAG_BROKEN_HALO_COMPUTED | (result ? FLAG_BROKEN_HALO_VALUE : 0);
        return result;
    }

    private static HaloSlot findOrPrepareSlot(LivingEntity entity) {
        HaloSlot[] table = HALO_TICK_CACHE.get();
        int idx = mix32(System.identityHashCode(entity)) & HALO_TABLE_MASK;
        HaloSlot slot = table[idx];
        WeakReference<LivingEntity> ref = slot.entityRef;
        LivingEntity cached = ref != null ? ref.get() : null;
        int tick = entity.f_19797_;
        if (cached != entity || slot.tickCount != tick) {
            if (cached != entity) {
                slot.entityRef = new WeakReference<>(entity);
            }
            slot.tickCount = tick;
            slot.flags = 0;
        }
        return slot;
    }

    private static int mix32(int h) {
        h ^= (h >>> 16);
        h *= 0x85ebca6b;
        h ^= (h >>> 13);
        return h;
    }

    /**
     * Uploads the 10 cosmic sprite samplers and UV vec4 uniforms without switch fallthrough
     * (10 uniform uploads instead of 55, 0 {@code float[4]} allocations, and 1 model-view sync).
     */
    public static void uploadCosmicIconsFast(NetherStarShaderInstance shader) {
        float[] uvs = COSMIC_UV_SCRATCH.get();
        RenderSystem.applyModelViewMatrix();
        for (int i = 0; i < 10; i++) {
            shader.setSampler(i, NetherStarTextures.rl(i));
            int base = i << 2;
            uvs[0] = NetherStarShaders.COSMIC_UVS[base];
            uvs[1] = NetherStarShaders.COSMIC_UVS[base + 1];
            uvs[2] = NetherStarShaders.COSMIC_UVS[base + 2];
            uvs[3] = NetherStarShaders.COSMIC_UVS[base + 3];
            Uniform uniform = getCosmicUniform(i);
            if (uniform != null) {
                uniform.m_5941_(uvs);
            }
        }
    }

    private static Uniform getCosmicUniform(int index) {
        return switch (index) {
            case 0 -> NetherStarShaders.cosmicUVs;
            case 1 -> NetherStarShaders.cosmicUVs1;
            case 2 -> NetherStarShaders.cosmicUVs2;
            case 3 -> NetherStarShaders.cosmicUVs3;
            case 4 -> NetherStarShaders.cosmicUVs4;
            case 5 -> NetherStarShaders.cosmicUVs5;
            case 6 -> NetherStarShaders.cosmicUVs6;
            case 7 -> NetherStarShaders.cosmicUVs7;
            case 8 -> NetherStarShaders.cosmicUVs8;
            case 9 -> NetherStarShaders.cosmicUVs9;
            default -> null;
        };
    }

    public static void clearAll() {
        VANILLA_ENERGY_SWIRL_UNIT.clear();
        GR_ENERGY_SWIRL_UNIT.clear();
        HaloSlot[] table = HALO_TICK_CACHE.get();
        for (HaloSlot slot : table) {
            slot.entityRef = null;
            slot.tickCount = Integer.MIN_VALUE;
            slot.flags = 0;
        }
    }

    private static final class HaloSlot {
        WeakReference<LivingEntity> entityRef;
        int tickCount = Integer.MIN_VALUE;
        int flags;
    }
}
