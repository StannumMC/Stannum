package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.worldgen.SkyColorVectors;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.util.CubicSampler;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;

/**
 * Post-apply ASM patcher and zero-{@link Vec3} IEEE-754 bit-exact fog color sampler for
 * {@code net.minecraft.client.renderer.FogRenderer}.
 *
 * <p>Replaces ONLY the capturing {@code INVOKEDYNAMIC m_130041_} lambda in {@code FogRenderer.m_109018_}
 * ({@code setupColor}) in-place with {@link #borrowFetcher(ClientLevel, BiomeManager, float)}, leaving
 * {@code INVOKESTATIC CubicSampler.m_130038_} 100% attached in {@code InsnList} so MixinExtras
 * {@code @WrapOperation} {@code LateApplyExtension} (e.g. Embeddium++ {@code skyblueband.FogRendererMixin})
 * and any other mod's {@code @Redirect}/{@code @WrapOperation} apply without conflict.
 *
 * <p>{@code CubicSamplerMixin} dispatches {@link #trySampleFromFetcher(Vec3, CubicSampler.Vec3Fetcher)} at
 * {@code CubicSampler.m_130038_} HEAD, eliminating all 432 per-frame intermediate {@link Vec3} allocations
 * on unmodified vanilla {@code OverworldEffects}, {@code NetherEffects}, and {@code EndEffects}, while
 * automatically detecting any Mixin on {@code DimensionSpecialEffects.m_5927_} (e.g. Embeddium++ True Darkness)
 * or custom modded dimensions and delegating cleanly.
 */
public final class FogColorSamplePatcher {
    public static final String PROPERTY = "stannum.fogColorVectors";

    public static final String TARGET_CLASS_NAME = "net.minecraft.client.renderer.FogRenderer";
    private static final String FOG_RENDERER = "net/minecraft/client/renderer/FogRenderer";
    private static final String SELF_INTERNAL = "io/github/stannummc/stannum/compat/FogColorSamplePatcher";
    private static final String SKY_VECTORS = "io/github/stannummc/stannum/worldgen/SkyColorVectors";

    private static final String CLIENT_LEVEL = "net/minecraft/client/multiplayer/ClientLevel";
    private static final String BIOME_MANAGER = "net/minecraft/world/level/biome/BiomeManager";
    private static final String HOLDER = "net/minecraft/core/Holder";
    private static final String BIOME = "net/minecraft/world/level/biome/Biome";
    private static final String VEC3 = "net/minecraft/world/phys/Vec3";
    private static final String DIM_EFFECTS = "net/minecraft/client/renderer/DimensionSpecialEffects";
    private static final String CUBIC_SAMPLER = "net/minecraft/util/CubicSampler";
    private static final String VEC3_FETCHER = CUBIC_SAMPLER + "$Vec3Fetcher";

    private static final String SETUP_COLOR_DESC =
            "(Lnet/minecraft/client/Camera;FL" + CLIENT_LEVEL + ";IF)V";
    private static final String FOG_LAMBDA_DESC =
            "(L" + CLIENT_LEVEL + ";L" + BIOME_MANAGER + ";FIII)L" + VEC3 + ";";
    private static final String INDY_FETCHER_DESC =
            "(L" + CLIENT_LEVEL + ";L" + BIOME_MANAGER + ";F)L" + VEC3_FETCHER + ";";

    private static final double END_FOG_SCALE = (double) 0.15F;

    private static final boolean ENABLED = Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));
    private static volatile boolean disabled;

    private static final ThreadLocal<FogColorFetcher> LOCAL_FETCHER = ThreadLocal.withInitial(FogColorFetcher::new);

    private enum EffectsMode {
        OVERWORLD_SCALAR,
        NETHER_SCALAR,
        END_SCALAR,
        CUSTOM
    }

    /**
     * Thread-local reusable {@link CubicSampler.Vec3Fetcher} holding only {@link WeakReference}s
     * so disconnected worlds are never retained, and avoiding direct {@code ClientLevel} field/verifier
     * coupling so {@link #trySampleFromFetcher} stays safe on dedicated servers.
     */
    static final class FogColorFetcher implements CubicSampler.Vec3Fetcher {
        private WeakReference<Object> levelRef = new WeakReference<>(null);
        private WeakReference<BiomeManager> managerRef = new WeakReference<>(null);
        private float brightness;

        FogColorFetcher bind(Object level, BiomeManager manager, float brightness) {
            if (levelRef.get() != level) {
                levelRef = new WeakReference<>(level);
            }
            if (managerRef.get() != manager) {
                managerRef = new WeakReference<>(manager);
            }
            this.brightness = brightness;
            return this;
        }

        Object getLevelRaw() {
            return levelRef.get();
        }

        BiomeManager getManager() {
            return managerRef.get();
        }

        float getBrightness() {
            return brightness;
        }

        @Override
        public Vec3 m_130041_(int x, int y, int z) {
            return ClientRuntime.fetchSingle(this, x, y, z);
        }
    }

    /** Client-only runtime helpers isolated so dedicated servers never load {@code net.minecraft.client.*}. */
    private static final class ClientRuntime {
        private static final ClassValue<EffectsMode> EFFECTS_MODE = new ClassValue<>() {
            @Override
            protected EffectsMode computeValue(Class<?> type) {
                return classifyEffects(type);
            }
        };

        private ClientRuntime() {}

        static Vec3 sampleFromFetcher(Vec3 pos, FogColorFetcher fog) {
            Object rawLevel = fog.getLevelRaw();
            BiomeManager manager = fog.getManager();
            if (!(rawLevel instanceof ClientLevel level) || manager == null) {
                return null;
            }
            return sampleFogColor(pos, level, manager, fog.getBrightness());
        }

        static Vec3 fetchSingle(FogColorFetcher fog, int x, int y, int z) {
            ClientLevel level = (ClientLevel) fog.getLevelRaw();
            BiomeManager manager = fog.getManager();
            int rgb = manager.m_204210_(x, y, z).m_203334_().m_47539_();
            Vec3 base = disabled ? Vec3.m_82501_(rgb) : SkyColorVectors.fromRgb(rgb);
            return level.m_104583_().m_5927_(base, fog.getBrightness());
        }

        static Vec3 sampleFogColor(Vec3 pos, ClientLevel level, BiomeManager biomeManager, float brightness) {
            if (!ENABLED || disabled || pos == null || level == null || biomeManager == null) {
                return fallbackSample(pos, level, biomeManager, brightness);
            }
            try {
                DimensionSpecialEffects effects = level.m_104583_();
                if (effects == null) {
                    return fallbackSample(pos, level, biomeManager, brightness);
                }
                EffectsMode mode = EFFECTS_MODE.get(effects.getClass());
                return sampleWithMode(pos, biomeManager, effects, brightness, mode);
            } catch (Throwable failure) {
                disabled = true;
                OptimizationWarnings.fallback("FogColorSamplePatcher", "FogRenderer.setupColor", failure);
                return fallbackSample(pos, level, biomeManager, brightness);
            }
        }

        private static Vec3 sampleWithMode(Vec3 pos, BiomeManager biomeManager, DimensionSpecialEffects effects,
                                           float brightness, EffectsMode mode) {
            double posX = pos.m_7096_();
            double posY = pos.m_7098_();
            double posZ = pos.m_7094_();
            int baseX = Mth.m_14107_(posX);
            int baseY = Mth.m_14107_(posY);
            int baseZ = Mth.m_14107_(posZ);
            double fracX = posX - (double) baseX;
            double fracY = posY - (double) baseY;
            double fracZ = posZ - (double) baseZ;

            double wx0 = Mth.m_14139_(fracX, 1.0D, 0.0D);
            double wx1 = Mth.m_14139_(fracX, 4.0D, 1.0D);
            double wx2 = Mth.m_14139_(fracX, 6.0D, 4.0D);
            double wx3 = Mth.m_14139_(fracX, 4.0D, 6.0D);
            double wx4 = Mth.m_14139_(fracX, 1.0D, 4.0D);
            double wx5 = Mth.m_14139_(fracX, 0.0D, 1.0D);

            double wy0 = Mth.m_14139_(fracY, 1.0D, 0.0D);
            double wy1 = Mth.m_14139_(fracY, 4.0D, 1.0D);
            double wy2 = Mth.m_14139_(fracY, 6.0D, 4.0D);
            double wy3 = Mth.m_14139_(fracY, 4.0D, 6.0D);
            double wy4 = Mth.m_14139_(fracY, 1.0D, 4.0D);
            double wy5 = Mth.m_14139_(fracY, 0.0D, 1.0D);

            double wz0 = Mth.m_14139_(fracZ, 1.0D, 0.0D);
            double wz1 = Mth.m_14139_(fracZ, 4.0D, 1.0D);
            double wz2 = Mth.m_14139_(fracZ, 6.0D, 4.0D);
            double wz3 = Mth.m_14139_(fracZ, 4.0D, 6.0D);
            double wz4 = Mth.m_14139_(fracZ, 1.0D, 4.0D);
            double wz5 = Mth.m_14139_(fracZ, 0.0D, 1.0D);

            double mx = 1.0D;
            double my = 1.0D;
            double mz = 1.0D;
            if (mode == EffectsMode.OVERWORLD_SCALAR) {
                mx = (double) (brightness * 0.94F + 0.06F);
                my = mx;
                mz = (double) (brightness * 0.91F + 0.09F);
            } else if (mode == EffectsMode.END_SCALAR) {
                mx = END_FOG_SCALE;
                my = END_FOG_SCALE;
                mz = END_FOG_SCALE;
            }

            double totalWeight = 0.0D;
            double accX = 0.0D;
            double accY = 0.0D;
            double accZ = 0.0D;

            for (int ix = 0; ix < 6; ix++) {
                double wx = select(ix, wx0, wx1, wx2, wx3, wx4, wx5);
                int sampleX = baseX - 2 + ix;
                for (int iy = 0; iy < 6; iy++) {
                    double wxwy = wx * select(iy, wy0, wy1, wy2, wy3, wy4, wy5);
                    int sampleY = baseY - 2 + iy;
                    for (int iz = 0; iz < 6; iz++) {
                        double weight = wxwy * select(iz, wz0, wz1, wz2, wz3, wz4, wz5);
                        int sampleZ = baseZ - 2 + iz;
                        totalWeight += weight;
                        int rgb = biomeManager.m_204210_(sampleX, sampleY, sampleZ).m_203334_().m_47539_();
                        if (mode == EffectsMode.CUSTOM) {
                            Vec3 sample = effects.m_5927_(SkyColorVectors.fromRgb(rgb), brightness);
                            accX += sample.f_82479_ * weight;
                            accY += sample.f_82480_ * weight;
                            accZ += sample.f_82481_ * weight;
                        } else if (mode == EffectsMode.NETHER_SCALAR) {
                            double r = (double) (rgb >> 16 & 255) / 255.0D;
                            double g = (double) (rgb >> 8 & 255) / 255.0D;
                            double b = (double) (rgb & 255) / 255.0D;
                            accX += r * weight;
                            accY += g * weight;
                            accZ += b * weight;
                        } else {
                            // Preserve exact IEEE-754 evaluation order: (channel * scale) * weight
                            double r = (double) (rgb >> 16 & 255) / 255.0D;
                            double g = (double) (rgb >> 8 & 255) / 255.0D;
                            double b = (double) (rgb & 255) / 255.0D;
                            accX += (r * mx) * weight;
                            accY += (g * my) * weight;
                            accZ += (b * mz) * weight;
                        }
                    }
                }
            }

            double inv = 1.0D / totalWeight;
            return new Vec3(accX * inv, accY * inv, accZ * inv);
        }

        private static Vec3 fallbackSample(Vec3 pos, ClientLevel level, BiomeManager manager, float brightness) {
            return CubicSampler.m_130038_(pos, (x, y, z) ->
                    level.m_104583_().m_5927_(Vec3.m_82501_(manager.m_204210_(x, y, z).m_203334_().m_47539_()), brightness));
        }

        private static EffectsMode classifyEffects(Class<?> type) {
            if (type == DimensionSpecialEffects.OverworldEffects.class) {
                return hasNoInjectedFogColorMixin(type) ? EffectsMode.OVERWORLD_SCALAR : EffectsMode.CUSTOM;
            }
            if (type == DimensionSpecialEffects.NetherEffects.class) {
                return hasNoInjectedFogColorMixin(type) ? EffectsMode.NETHER_SCALAR : EffectsMode.CUSTOM;
            }
            if (type == DimensionSpecialEffects.EndEffects.class) {
                return hasNoInjectedFogColorMixin(type) ? EffectsMode.END_SCALAR : EffectsMode.CUSTOM;
            }
            return EffectsMode.CUSTOM;
        }
    }

    private FogColorSamplePatcher() {}

    public static boolean isEnabled() {
        return Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));
    }

    /**
     * Patches {@code FogRenderer} in {@code postApply}: replaces ONLY {@code INVOKEDYNAMIC m_130041_}
     * in-place with {@link #borrowFetcher(ClientLevel, BiomeManager, float)} so {@code CubicSampler.m_130038_}
     * stays attached for MixinExtras {@code LateApplyExtension}, and upgrades {@code m_109029_} as fallback.
     */
    public static boolean patch(ClassNode target) {
        if (!isEnabled() || target == null || !FOG_RENDERER.equals(target.name) || target.methods == null) {
            return false;
        }
        try {
            MethodNode lambda = findVerifiedFogLambda(target);
            if (lambda == null) {
                return false;
            }
            boolean patched = patchSetupColor(target);
            // Also upgrade FogRenderer.m_109029_ itself to reuse SkyColorVectors.fromRgb as a safe fallback.
            boolean patchedLambda = patchFogLambdaRgbVector(lambda);
            return patched || patchedLambda;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("FogColorSamplePatcher", TARGET_CLASS_NAME, failure);
            return false;
        }
    }

    private static MethodNode findVerifiedFogLambda(ClassNode target) {
        for (MethodNode method : target.methods) {
            if (!"m_109029_".equals(method.name)
                    || !FOG_LAMBDA_DESC.equals(method.desc)
                    || (method.access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC))
                            != (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC)
                    || (method.tryCatchBlocks != null && !method.tryCatchBlocks.isEmpty())) {
                continue;
            }
            BytecodeInstructions body = BytecodeInstructions.of(method);
            if (body.code().length != 14) {
                return null;
            }
            boolean matches = body.matches(0, List.of(
                    local(Opcodes.ALOAD, 0),
                    member(Opcodes.INVOKEVIRTUAL, CLIENT_LEVEL, "m_104583_", "()L" + DIM_EFFECTS + ";"),
                    local(Opcodes.ALOAD, 1),
                    local(Opcodes.ILOAD, 3),
                    local(Opcodes.ILOAD, 4),
                    local(Opcodes.ILOAD, 5),
                    member(Opcodes.INVOKEVIRTUAL, BIOME_MANAGER, "m_204210_", "(III)L" + HOLDER + ";"),
                    member(Opcodes.INVOKEINTERFACE, HOLDER, "m_203334_", "()Ljava/lang/Object;"),
                    n -> n instanceof TypeInsnNode t && t.getOpcode() == Opcodes.CHECKCAST && BIOME.equals(t.desc),
                    member(Opcodes.INVOKEVIRTUAL, BIOME, "m_47539_", "()I"),
                    member(Opcodes.INVOKESTATIC, VEC3, "m_82501_", "(I)L" + VEC3 + ";")
                            .or(member(Opcodes.INVOKESTATIC, SKY_VECTORS, "fromRgb", "(I)L" + VEC3 + ";")),
                    local(Opcodes.FLOAD, 2),
                    member(Opcodes.INVOKEVIRTUAL, DIM_EFFECTS, "m_5927_", "(L" + VEC3 + ";F)L" + VEC3 + ";"),
                    opcode(Opcodes.ARETURN)));
            return matches ? method : null;
        }
        return null;
    }

    private static boolean patchFogLambdaRgbVector(MethodNode lambda) {
        BytecodeInstructions body = BytecodeInstructions.of(lambda);
        if (body.code().length == 14 && body.code()[10] instanceof MethodInsnNode rgbCall
                && VEC3.equals(rgbCall.owner) && "m_82501_".equals(rgbCall.name)) {
            rgbCall.owner = SKY_VECTORS;
            rgbCall.name = "fromRgb";
            return true;
        }
        return false;
    }

    private static boolean patchSetupColor(ClassNode target) {
        MethodNode setupColor = null;
        for (MethodNode method : target.methods) {
            if ("m_109018_".equals(method.name)
                    && SETUP_COLOR_DESC.equals(method.desc)
                    && (method.access & Opcodes.ACC_STATIC) != 0) {
                setupColor = method;
                break;
            }
        }
        if (setupColor == null || setupColor.instructions == null) {
            return false;
        }
        BytecodeInstructions body = BytecodeInstructions.of(setupColor);
        AbstractInsnNode[] code = body.code();
        int indyIndex = -1;
        for (int i = 0; i < code.length; i++) {
            if (isFogFetcherIndy(code[i])) {
                if (indyIndex >= 0) {
                    return false; // ambiguous
                }
                indyIndex = i;
            }
        }
        if (indyIndex < 0) {
            return false;
        }
        // NEVER remove or detach CubicSampler.m_130038_: MixinExtras @WrapOperation caches a direct
        // AbstractInsnNode reference to it and rewrites it in LateApplyExtension AFTER postApply().
        // Replacing ONLY the INVOKEDYNAMIC in-place preserves identical stack semantics and keeps
        // all surrounding instructions, labels, and LocalVariableTable entries 100% intact.
        setupColor.instructions.set(code[indyIndex], new MethodInsnNode(
                Opcodes.INVOKESTATIC, SELF_INTERNAL, "borrowFetcher", INDY_FETCHER_DESC, false));
        return true;
    }

    private static boolean isFogFetcherIndy(AbstractInsnNode node) {
        if (!(node instanceof InvokeDynamicInsnNode indy)
                || !"m_130041_".equals(indy.name)
                || !INDY_FETCHER_DESC.equals(indy.desc)
                || indy.bsmArgs == null) {
            return false;
        }
        for (Object arg : indy.bsmArgs) {
            if (arg instanceof Handle handle
                    && FOG_RENDERER.equals(handle.getOwner())
                    && "m_109029_".equals(handle.getName())
                    && FOG_LAMBDA_DESC.equals(handle.getDesc())) {
                return true;
            }
        }
        return false;
    }

    /** Borrows a zero-allocation thread-local {@link CubicSampler.Vec3Fetcher} for {@code FogRenderer.m_109018_}. */
    public static CubicSampler.Vec3Fetcher borrowFetcher(ClientLevel level, BiomeManager manager, float brightness) {
        return LOCAL_FETCHER.get().bind(level, manager, brightness);
    }

    /**
     * Dispatched at {@code CubicSamplerMixin} HEAD for both unwrapped vanilla and MixinExtras-wrapped
     * {@code FogRenderer.m_109018_} callers. Returns {@code null} for all non-fog fetchers or when disabled.
     */
    public static Vec3 trySampleFromFetcher(Vec3 pos, CubicSampler.Vec3Fetcher fetcher) {
        if (!ENABLED || disabled || !(fetcher instanceof FogColorFetcher fog)) {
            return null;
        }
        return ClientRuntime.sampleFromFetcher(pos, fog);
    }

    /**
     * IEEE-754 bit-exact Gaussian fog color sampler eliminating all 432 per-frame intermediate
     * {@link Vec3} allocations on unmodified vanilla dimensions (and 216/432 on custom/modded dimensions).
     */
    public static Vec3 sampleFogColor(Vec3 pos, ClientLevel level, BiomeManager biomeManager, float brightness) {
        return ClientRuntime.sampleFogColor(pos, level, biomeManager, brightness);
    }

    static boolean hasNoInjectedFogColorMixin(Class<?> effectsClass) {
        try {
            for (Method method : effectsClass.getDeclaredMethods()) {
                String name = method.getName();
                if (name.indexOf('$') < 0) {
                    continue;
                }
                if (name.contains("m_5927_")
                        || name.contains("BrightnessDependentFogColor")
                        || name.contains("brightFogColor")
                        || name.contains("FogColor")
                        || method.getReturnType() == Vec3.class) {
                    return false;
                }
                for (Class<?> param : method.getParameterTypes()) {
                    if (param == CallbackInfoReturnable.class || param == Vec3.class) {
                        return false;
                    }
                }
            }
            return true;
        } catch (Throwable failure) {
            return false;
        }
    }

    private static double select(int index, double w0, double w1, double w2, double w3, double w4, double w5) {
        return switch (index) {
            case 0 -> w0;
            case 1 -> w1;
            case 2 -> w2;
            case 3 -> w3;
            case 4 -> w4;
            default -> w5;
        };
    }

    private static Predicate<AbstractInsnNode> local(int opcode, int slot) {
        return node -> node instanceof VarInsnNode v && v.getOpcode() == opcode && v.var == slot;
    }

    static void resetForTest() {
        disabled = false;
    }

    static boolean isDisabledForTest() {
        return disabled;
    }
}
