package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import io.github.stannummc.stannum.engine.NativeKernelPatcher;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

/**
 * ASM {@code postApply} patcher for Target 1 (Rain & Base Particle CPU/Allocation hotspots):
 * <ol>
 *   <li>Hoists the frustum lookup from {@code CommonMixinLogic.shouldRenderParticle} across the render pass
 *       and keeps the original culling order.</li>
 *   <li>Rewrites {@code SubtleEffects} {@code Util.isBCWPPackLoaded} to use
 *       {@link SubtleEffectsFastCompat#isBCWPPackLoaded(String)} (zero {@code Stream}/{@code ImmutableSet},
 *       automatically invalidated whenever {@code PackRepository}'s selected pack list changes).</li>
 *   <li>Strips {@code CallbackInfo} allocations from HEAD fast-render injections on
 *       {@code SingleQuadParticle.m_5744_} (Flerovium {@code renderFast} and Embeddium {@code buildGeometryFast})
 *       via CFG-verified void-to-boolean handler conversion.</li>
 * </ol>
 *
 * <p>Kill-switch: {@code -Dstannum.subtleEffectsFast=false}.
 */
public final class SubtleEffectsPatcher {
    public static final String PROPERTY = "stannum.subtleEffectsFast";
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));

    public static final String COMMON_LOGIC = "einstein.subtle_effects.util.CommonMixinLogic";
    public static final String UTIL = "einstein.subtle_effects.util.Util";
    public static final String SINGLE_QUAD_PARTICLE = "net.minecraft.client.particle.SingleQuadParticle";
    public static final String PARTICLE_ENGINE = "net.minecraft.client.particle.ParticleEngine";
    public static final String FRUSTUM = "net.minecraft.client.renderer.culling.Frustum";

    private static final String COMMON_LOGIC_INTERNAL = COMMON_LOGIC.replace('.', '/');
    private static final String UTIL_INTERNAL = UTIL.replace('.', '/');
    private static final String SINGLE_QUAD_INTERNAL = SINGLE_QUAD_PARTICLE.replace('.', '/');
    private static final String PARTICLE_ENGINE_INTERNAL = PARTICLE_ENGINE.replace('.', '/');
    private static final String COMPAT_INTERNAL = "io/github/stannummc/stannum/compat/SubtleEffectsFastCompat";

    private static final String SHOULD_RENDER_BODY =
            "662525bb36bdeb7e5ccaa90bd1989c3d28f8105f9fbd5e639eb0ed2cecc8f1c5"; // Subtle Effects 1.7.1
    private static final String SHOULD_RENDER_DESC =
            "(Lnet/minecraft/client/particle/Particle;Lnet/minecraft/client/Camera;)Z";
    private static final String PE_RENDER_DESC =
            "(Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;"
                    + "Lnet/minecraft/client/renderer/LightTexture;"
                    + "Lnet/minecraft/client/Camera;F"
                    + "Lnet/minecraft/client/renderer/culling/Frustum;)V";
    private static final String SQP_RENDER_DESC =
            "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V";
    private static final String SQP_HANDLER_DESC =
            "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F"
                    + "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V";
    private static final String SQP_FAST_DESC =
            "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)Z";

    private static final String CI_INTERNAL = "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    private static final String FRUSTUM_GETTER_INTERNAL = "einstein/subtle_effects/util/FrustumGetter";
    private static final String PARTICLE_ACCESSOR_INTERNAL = "einstein/subtle_effects/util/ParticleAccessor";
    private static final String MOD_CONFIGS_INTERNAL = "einstein/subtle_effects/init/ModConfigs";
    private static final String GENERAL_CONFIG_INTERNAL = "einstein/subtle_effects/configs/ModGeneralConfigs";
    private static final String GENERAL_CONFIG_DESC = "L" + GENERAL_CONFIG_INTERNAL + ";";

    private static final String FLEROVIUM_SQP_MIXIN = "com.moepus.flerovium.mixins.Particle.SingleQuadParticleMixin";
    private static final String EMBEDDIUM_SQP_MIXIN =
            "me.jellysquid.mods.sodium.mixin.features.render.particle.BillboardParticleMixin";

    private static final List<Predicate<AbstractInsnNode>> CI_ALLOCATION = List.of(
            node -> node instanceof TypeInsnNode type && type.getOpcode() == NEW && CI_INTERNAL.equals(type.desc),
            opcode(DUP),
            node -> node instanceof LdcInsnNode ldc && ldc.cst instanceof String,
            opcode(ICONST_1),
            member(INVOKESPECIAL, CI_INTERNAL, "<init>", "(Ljava/lang/String;Z)V"));

    private static final int STATE_UNREACHED = 0;
    private static final int STATE_FALSE = 1;
    private static final int STATE_TRUE = 2;
    private static final int STATE_MIXED = 3;

    private SubtleEffectsPatcher() {}

    public static boolean matchesFrustumAccess(BytecodeProbe probe) {
        return probe.hasMethod(FRUSTUM, "m_113006_", "(DDDDDD)Z")
                && probe.hasMethod(FRUSTUM, "m_113029_", "(Lnet/minecraft/world/phys/AABB;)Z");
    }

    public static boolean matchesCommonMixinLogic(BytecodeProbe probe) {
        ClassNode target = probe.findClass(COMMON_LOGIC);
        return target != null
                && probe.hasClass(FRUSTUM_GETTER_INTERNAL.replace('/', '.'))
                && probe.hasClass(PARTICLE_ACCESSOR_INTERNAL.replace('/', '.'))
                && probe.hasField(MOD_CONFIGS_INTERNAL.replace('/', '.'), "GENERAL", GENERAL_CONFIG_DESC)
                && probe.hasField(GENERAL_CONFIG_INTERNAL.replace('/', '.'), "cullParticlesWithNoAlpha", "Z")
                && probe.hasField(GENERAL_CONFIG_INTERNAL.replace('/', '.'), "particleRenderDistance", "I")
                && probe.resolveMethod(COMMON_LOGIC, "shouldRenderParticle", SHOULD_RENDER_DESC,
                method -> matchesOriginalShouldRender(target, method)) != null;
    }

    public static boolean matchesUtil(BytecodeProbe probe) {
        return probe.hasField(UTIL, "BCWP_PACK_ID", "Ljava/util/function/Supplier;")
                && probe.resolveMethod(UTIL, "isBCWPPackLoaded", "()Z",
                SubtleEffectsPatcher::matchesOriginalIsBcwpLoaded) != null;
    }

    public static boolean matchesSingleQuadParticle(BytecodeProbe probe) {
        return probe.hasMethod(SINGLE_QUAD_PARTICLE, "m_5744_", SQP_RENDER_DESC)
                && (probe.hasMethod(FLEROVIUM_SQP_MIXIN, "renderFast", SQP_HANDLER_DESC)
                || probe.hasMethod(EMBEDDIUM_SQP_MIXIN, "buildGeometryFast", SQP_HANDLER_DESC));
    }

    public static boolean matchesParticlePass(BytecodeProbe probe) {
        return probe.hasMethod(PARTICLE_ENGINE, "render", PE_RENDER_DESC)
                && probe.hasField("net.minecraft.client.Minecraft", "f_91060_",
                "Lnet/minecraft/client/renderer/LevelRenderer;")
                && probe.hasMethod("net.minecraft.client.Minecraft", "m_91087_",
                "()Lnet/minecraft/client/Minecraft;")
                && matchesCommonMixinLogic(probe);
    }

    /**
     * Wraps {@code ParticleEngine.render(..., Frustum)} with a zero-allocation {@code try/finally}
     * pass-hoisting hook calling {@code SubtleEffectsFastCompat.beginParticleRenderPass} once at entry
     * and {@code endParticleRenderPass} on every exit (normal or exceptional), eliminating per-particle
     * {@code Minecraft.getInstance() -> LevelRenderer -> FrustumGetter -> getClass -> instanceof} lookups.
     */
    public static boolean patchParticleEnginePass(ClassNode target) {
        try {
            if (target == null || !PARTICLE_ENGINE_INTERNAL.equals(target.name) || !ENABLED) {
                return false;
            }
            MethodNode render = findMethod(target, "render", PE_RENDER_DESC);
            if (render == null || render.instructions == null || render.instructions.size() == 0) {
                return false;
            }
            // Idempotence check
            for (AbstractInsnNode insn : render.instructions) {
                if (insn instanceof MethodInsnNode mi
                        && COMPAT_INTERNAL.equals(mi.owner)
                        && "beginParticleRenderPass".equals(mi.name)) {
                    return false;
                }
            }

            // Compute a guaranteed-unused local slot above all existing locals.
            int nextLocal = Math.max(render.maxLocals, 7);
            for (AbstractInsnNode insn : render.instructions) {
                if (insn instanceof VarInsnNode v) {
                    int size = (v.getOpcode() == LLOAD || v.getOpcode() == DLOAD
                            || v.getOpcode() == LSTORE || v.getOpcode() == DSTORE) ? 2 : 1;
                    nextLocal = Math.max(nextLocal, v.var + size);
                } else if (insn instanceof IincInsnNode inc) {
                    nextLocal = Math.max(nextLocal, inc.var + 1);
                }
            }
            int enteredSlot = nextLocal;
            int exSlot = nextLocal + 1;

            LabelNode tryStart = new LabelNode();
            LabelNode tryEnd = new LabelNode();
            LabelNode catchHandler = new LabelNode();
            LabelNode nullFrustum = new LabelNode();
            LabelNode callBegin = new LabelNode();

            // HEAD prefix:
            //   Minecraft mc = Minecraft.m_91087_();
            //   LevelRenderer lr = mc != null ? mc.f_91060_ : null;
            //   Frustum f = lr != null ? ((FrustumGetter) lr).subtleEffects$getCullingFrustum() : null;
            //   boolean entered = SubtleEffectsFastCompat.beginParticleRenderPass(camera, f);
            InsnList head = new InsnList();
            head.add(new VarInsnNode(ALOAD, 4)); // Camera
            head.add(new MethodInsnNode(INVOKESTATIC, "net/minecraft/client/Minecraft", "m_91087_",
                    "()Lnet/minecraft/client/Minecraft;", false));
            head.add(new InsnNode(DUP));
            head.add(new JumpInsnNode(IFNULL, nullFrustum));
            head.add(new FieldInsnNode(GETFIELD, "net/minecraft/client/Minecraft", "f_91060_",
                    "Lnet/minecraft/client/renderer/LevelRenderer;"));
            head.add(new InsnNode(DUP));
            head.add(new JumpInsnNode(IFNULL, nullFrustum));
            head.add(new TypeInsnNode(CHECKCAST, FRUSTUM_GETTER_INTERNAL));
            head.add(new MethodInsnNode(INVOKEINTERFACE, FRUSTUM_GETTER_INTERNAL, "subtleEffects$getCullingFrustum",
                    "()Lnet/minecraft/client/renderer/culling/Frustum;", true));
            head.add(new JumpInsnNode(GOTO, callBegin));
            head.add(nullFrustum);
            head.add(new InsnNode(POP));
            head.add(new InsnNode(ACONST_NULL));
            head.add(callBegin);
            head.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INTERNAL, "beginParticleRenderPass",
                    "(Lnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/culling/Frustum;)Z", false));
            head.add(new VarInsnNode(ISTORE, enteredSlot));
            head.add(tryStart);

            // Insert endParticleRenderPass(entered) before every existing RETURN.
            List<AbstractInsnNode> returns = new ArrayList<>();
            for (AbstractInsnNode insn : render.instructions) {
                if (insn.getOpcode() == RETURN) {
                    returns.add(insn);
                }
            }
            if (returns.isEmpty()) {
                return false;
            }
            for (AbstractInsnNode ret : returns) {
                InsnList exitCall = new InsnList();
                exitCall.add(new VarInsnNode(ILOAD, enteredSlot));
                exitCall.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INTERNAL, "endParticleRenderPass",
                        "(Z)V", false));
                render.instructions.insertBefore(ret, exitCall);
            }

            render.instructions.insert(head);

            // Append outer finally handler at the very end (after inner CrashReport try/catch).
            InsnList tail = new InsnList();
            tail.add(tryEnd);
            tail.add(catchHandler);
            tail.add(new VarInsnNode(ASTORE, exSlot));
            tail.add(new VarInsnNode(ILOAD, enteredSlot));
            tail.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INTERNAL, "endParticleRenderPass", "(Z)V", false));
            tail.add(new VarInsnNode(ALOAD, exSlot));
            tail.add(new InsnNode(ATHROW));
            render.instructions.add(tail);

            if (render.tryCatchBlocks == null) {
                render.tryCatchBlocks = new ArrayList<>();
            }
            render.tryCatchBlocks.add(new TryCatchBlockNode(tryStart, tryEnd, catchHandler, null));
            stripFrames(render);
            render.maxLocals = Math.max(render.maxLocals, exSlot + 1);
            render.maxStack = Math.max(render.maxStack, 4);
            return true;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("SubtleEffectsPatcher", "ParticleEngine.render pass hoist", failure);
            return false;
        }
    }

    public static boolean patchCommonMixinLogic(ClassNode target) {
        try {
            if (target == null || !COMMON_LOGIC_INTERNAL.equals(target.name) || !ENABLED) {
                return false;
            }
            for (MethodNode method : target.methods) {
                if (!"shouldRenderParticle".equals(method.name) || !SHOULD_RENDER_DESC.equals(method.desc)) {
                    continue;
                }
                if (!matchesOriginalShouldRender(target, method)) {
                    return false;
                }
                rewriteShouldRenderParticle(method);
                return true;
            }
            return false;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("SubtleEffectsPatcher", "CommonMixinLogic.shouldRenderParticle", failure);
            return false;
        }
    }

    public static boolean patchUtil(ClassNode target) {
        try {
            if (target == null || !UTIL_INTERNAL.equals(target.name) || !ENABLED) {
                return false;
            }
            for (MethodNode method : target.methods) {
                if (!"isBCWPPackLoaded".equals(method.name) || !"()Z".equals(method.desc)) {
                    continue;
                }
                if (!matchesOriginalIsBcwpLoaded(method)) {
                    return false;
                }
                InsnList out = new InsnList();
                out.add(new FieldInsnNode(GETSTATIC, UTIL_INTERNAL, "BCWP_PACK_ID", "Ljava/util/function/Supplier;"));
                out.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/function/Supplier", "get",
                        "()Ljava/lang/Object;", true));
                out.add(new TypeInsnNode(CHECKCAST, "java/lang/String"));
                out.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INTERNAL, "isBCWPPackLoaded",
                        "(Ljava/lang/String;)Z", false));
                out.add(new InsnNode(IRETURN));

                method.instructions.clear();
                method.instructions.add(out);
                if (method.tryCatchBlocks != null) {
                    method.tryCatchBlocks.clear();
                }
                if (method.localVariables != null) {
                    method.localVariables.clear();
                }
                method.maxStack = 1;
                method.maxLocals = 0;
                return true;
            }
            return false;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("SubtleEffectsPatcher", "Util.isBCWPPackLoaded", failure);
            return false;
        }
    }

    /**
     * Strips {@code CallbackInfo} allocations from HEAD cancellable fast-render injections
     * on {@code SingleQuadParticle.m_5744_} (Flerovium {@code renderFast}, Embeddium {@code buildGeometryFast}).
     *
     * @return number of HEAD {@code CallbackInfo} allocations eliminated (0 if none matched).
     */
    public static int patchSingleQuadParticle(ClassNode target) {
        try {
            if (target == null || !SINGLE_QUAD_INTERNAL.equals(target.name) || !ENABLED) {
                return 0;
            }
            MethodNode render = findMethod(target, "m_5744_", SQP_RENDER_DESC);
            if (render == null) {
                return 0;
            }
            int patched = 0;
            while (patchOneSqpHeadCallback(target, render)) {
                patched++;
            }
            if (patched > 0) {
                stripFrames(render);
                if (render.localVariables != null) {
                    render.localVariables.clear();
                }
            }
            return patched;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("SubtleEffectsPatcher", "SingleQuadParticle.m_5744_", failure);
            return 0;
        }
    }

    private static boolean matchesOriginalShouldRender(ClassNode target, MethodNode method) {
        return (method.access & (ACC_STATIC | ACC_SYNCHRONIZED)) == ACC_STATIC
                && SHOULD_RENDER_DESC.equals(method.desc)
                && (method.tryCatchBlocks == null || method.tryCatchBlocks.isEmpty())
                && SHOULD_RENDER_BODY.equals(NativeKernelPatcher.shape(target, method));
    }

    private static void rewriteShouldRenderParticle(MethodNode method) {
        InsnList out = new InsnList();
        LabelNode checkDistance = new LabelNode();
        LabelNode checkAlpha = new LabelNode();
        LabelNode slowFrustum = new LabelNode();
        LabelNode returnTrue = new LabelNode();
        LabelNode returnFalse = new LabelNode();

        // Keep the upstream frustum rejection first so off-screen particles never read their config or position.
        out.add(new FieldInsnNode(GETSTATIC, COMPAT_INTERNAL, "passActive", "Z"));
        out.add(new JumpInsnNode(IFEQ, slowFrustum));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INTERNAL, "isParticleVisibleInPass",
                "(Lnet/minecraft/client/particle/Particle;)Z", false));
        out.add(new JumpInsnNode(IFNE, checkAlpha));
        out.add(new JumpInsnNode(GOTO, returnFalse));

        // Calls outside ParticleEngine.render keep the upstream frustum lookup.
        out.add(slowFrustum);
        out.add(new MethodInsnNode(INVOKESTATIC, "net/minecraft/client/Minecraft", "m_91087_",
                "()Lnet/minecraft/client/Minecraft;", false));
        out.add(new FieldInsnNode(GETFIELD, "net/minecraft/client/Minecraft", "f_91060_",
                "Lnet/minecraft/client/renderer/LevelRenderer;"));
        out.add(new TypeInsnNode(CHECKCAST, FRUSTUM_GETTER_INTERNAL));
        out.add(new MethodInsnNode(INVOKEINTERFACE, FRUSTUM_GETTER_INTERNAL, "subtleEffects$getCullingFrustum",
                "()Lnet/minecraft/client/renderer/culling/Frustum;", true));
        out.add(new VarInsnNode(ASTORE, 4));
        out.add(new VarInsnNode(ALOAD, 4));
        out.add(new JumpInsnNode(IFNULL, returnFalse));
        out.add(new VarInsnNode(ALOAD, 4));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INTERNAL, "isParticleVisible",
                "(Lnet/minecraft/client/renderer/culling/Frustum;Lnet/minecraft/client/particle/Particle;)Z", false));
        out.add(new JumpInsnNode(IFEQ, returnFalse));

        out.add(checkAlpha);
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new TypeInsnNode(CHECKCAST, PARTICLE_ACCESSOR_INTERNAL));
        out.add(new VarInsnNode(ASTORE, 2));

        out.add(new FieldInsnNode(GETSTATIC, MOD_CONFIGS_INTERNAL, "GENERAL", GENERAL_CONFIG_DESC));
        out.add(new FieldInsnNode(GETFIELD, GENERAL_CONFIG_INTERNAL, "cullParticlesWithNoAlpha", "Z"));
        out.add(new JumpInsnNode(IFEQ, checkDistance));
        out.add(new VarInsnNode(ALOAD, 2));
        out.add(new MethodInsnNode(INVOKEINTERFACE, PARTICLE_ACCESSOR_INTERNAL, "getAlpha", "()F", true));
        out.add(new InsnNode(FCONST_0));
        out.add(new InsnNode(FCMPL));
        out.add(new JumpInsnNode(IFEQ, returnFalse));

        // Forced particles skip the distance calculation.
        out.add(checkDistance);
        out.add(new VarInsnNode(ALOAD, 2));
        out.add(new MethodInsnNode(INVOKEINTERFACE, PARTICLE_ACCESSOR_INTERNAL, "subtleEffects$wasForced", "()Z", true));
        out.add(new JumpInsnNode(IFNE, returnTrue));
        out.add(new FieldInsnNode(GETSTATIC, MOD_CONFIGS_INTERNAL, "GENERAL", GENERAL_CONFIG_DESC));
        out.add(new FieldInsnNode(GETFIELD, GENERAL_CONFIG_INTERNAL, "particleRenderDistance", "I"));
        out.add(new IntInsnNode(BIPUSH, 16));
        out.add(new InsnNode(IMUL));
        out.add(new VarInsnNode(ISTORE, 3));
        out.add(new VarInsnNode(ALOAD, 1));
        out.add(new VarInsnNode(ALOAD, 2));
        out.add(new MethodInsnNode(INVOKEINTERFACE, PARTICLE_ACCESSOR_INTERNAL, "getX", "()D", true));
        out.add(new VarInsnNode(ALOAD, 2));
        out.add(new MethodInsnNode(INVOKEINTERFACE, PARTICLE_ACCESSOR_INTERNAL, "getY", "()D", true));
        out.add(new VarInsnNode(ALOAD, 2));
        out.add(new MethodInsnNode(INVOKEINTERFACE, PARTICLE_ACCESSOR_INTERNAL, "getZ", "()D", true));
        out.add(new VarInsnNode(ILOAD, 3));
        out.add(new VarInsnNode(ILOAD, 3));
        out.add(new InsnNode(IMUL));
        out.add(new InsnNode(I2D));
        out.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INTERNAL, "isWithinDistanceSq",
                "(Lnet/minecraft/client/Camera;DDDD)Z", false));
        out.add(new JumpInsnNode(IFEQ, returnFalse));
        out.add(returnTrue);
        out.add(new InsnNode(ICONST_1));
        out.add(new InsnNode(IRETURN));

        out.add(returnFalse);
        out.add(new InsnNode(ICONST_0));
        out.add(new InsnNode(IRETURN));

        method.instructions.clear();
        method.instructions.add(out);
        if (method.localVariables != null) {
            method.localVariables.clear();
        }
        method.maxStack = 9;
        method.maxLocals = 5;
    }

    private static boolean matchesOriginalIsBcwpLoaded(MethodNode method) {
        if ((method.access & ACC_STATIC) == 0 || !"()Z".equals(method.desc)) {
            return false;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();
        if (code.length != 7) {
            return false;
        }
        return body.matches(0, List.of(
                member(INVOKESTATIC, "net/minecraft/client/Minecraft", "m_91087_", "()Lnet/minecraft/client/Minecraft;"),
                member(INVOKEVIRTUAL, "net/minecraft/client/Minecraft", "m_91099_",
                        "()Lnet/minecraft/server/packs/repository/PackRepository;"),
                member(INVOKEVIRTUAL, "net/minecraft/server/packs/repository/PackRepository", "m_10523_",
                        "()Ljava/util/Collection;"),
                member(GETSTATIC, UTIL_INTERNAL, "BCWP_PACK_ID", "Ljava/util/function/Supplier;"),
                member(INVOKEINTERFACE, "java/util/function/Supplier", "get", "()Ljava/lang/Object;"),
                member(INVOKEINTERFACE, "java/util/Collection", "contains", "(Ljava/lang/Object;)Z"),
                opcode(IRETURN)));
    }

    private static boolean patchOneSqpHeadCallback(ClassNode owner, MethodNode render) {
        BytecodeInstructions body = BytecodeInstructions.of(render);
        AbstractInsnNode[] code = body.code();

        // Scan HEAD prefix of m_5744_ (skipping any previously converted fast-call prefixes: 7 insns each)
        int cursor = 0;
        while (cursor < code.length) {
            if (isConvertedSqpPrefix(body, owner.name, cursor)) {
                cursor += 7;
                continue;
            }
            if (code.length - cursor < 16 || !body.matches(cursor, CI_ALLOCATION)) {
                return false;
            }
            if (!(code[cursor + 5] instanceof VarInsnNode store)
                    || store.getOpcode() != ASTORE || store.var < 4) {
                return false;
            }
            int ciSlot = store.var;
            if (!variable(ALOAD, 0).test(code[cursor + 6])
                    || !variable(ALOAD, 1).test(code[cursor + 7])
                    || !variable(ALOAD, 2).test(code[cursor + 8])
                    || !variable(FLOAD, 3).test(code[cursor + 9])
                    || !variable(ALOAD, ciSlot).test(code[cursor + 10])
                    || !(code[cursor + 11] instanceof MethodInsnNode call)
                    || (call.getOpcode() != INVOKEVIRTUAL && call.getOpcode() != INVOKESPECIAL)
                    || !owner.name.equals(call.owner)
                    || !SQP_HANDLER_DESC.equals(call.desc)
                    || !variable(ALOAD, ciSlot).test(code[cursor + 12])
                    || !member(INVOKEVIRTUAL, CI_INTERNAL, "isCancelled", "()Z").test(code[cursor + 13])
                    || !(code[cursor + 14] instanceof JumpInsnNode branch) || branch.getOpcode() != IFEQ
                    || code[cursor + 15].getOpcode() != RETURN
                    || !Integer.valueOf(cursor + 16).equals(body.labels().get(branch.label))) {
                return false;
            }

            if (!isolatedLocal(render, body, cursor, cursor + 15, ciSlot)) {
                return false;
            }

            MethodNode handler = findMethod(owner, call.name, call.desc);
            if (handler == null || !isEligibleSqpHandler(owner, handler)) {
                // Skip past this unknown HEAD injection and continue checking any subsequent ones.
                cursor += 16;
                continue;
            }

            String fastName = handler.name + "$stannumNoCi";
            if (findMethod(owner, fastName, SQP_FAST_DESC) != null) {
                return false;
            }
            MethodNode fastHandler = buildZeroCiHandler(handler, fastName);
            if (fastHandler == null) {
                cursor += 16;
                continue;
            }
            owner.methods.add(fastHandler);

            InsnList replacement = new InsnList();
            replacement.add(new VarInsnNode(ALOAD, 0));
            replacement.add(new VarInsnNode(ALOAD, 1));
            replacement.add(new VarInsnNode(ALOAD, 2));
            replacement.add(new VarInsnNode(FLOAD, 3));
            replacement.add(new MethodInsnNode(INVOKESPECIAL, owner.name, fastName, SQP_FAST_DESC, false));
            replacement.add(new JumpInsnNode(IFEQ, branch.label));
            replacement.add(new InsnNode(RETURN));

            replaceRange(render, code[cursor], code[cursor + 15], replacement);
            return true;
        }
        return false;
    }

    private static boolean isConvertedSqpPrefix(BytecodeInstructions body, String owner, int start) {
        AbstractInsnNode[] code = body.code();
        if (code.length - start < 7) {
            return false;
        }
        return variable(ALOAD, 0).test(code[start])
                && variable(ALOAD, 1).test(code[start + 1])
                && variable(ALOAD, 2).test(code[start + 2])
                && variable(FLOAD, 3).test(code[start + 3])
                && code[start + 4] instanceof MethodInsnNode call
                && call.getOpcode() == INVOKESPECIAL
                && owner.equals(call.owner)
                && SQP_FAST_DESC.equals(call.desc)
                && code[start + 5] instanceof JumpInsnNode branch
                && branch.getOpcode() == IFEQ
                && code[start + 6].getOpcode() == RETURN
                && Integer.valueOf(start + 7).equals(body.labels().get(branch.label));
    }

    private static boolean isEligibleSqpHandler(ClassNode owner, MethodNode handler) {
        if ((handler.access & (ACC_STATIC | ACC_SYNCHRONIZED | ACC_ABSTRACT | ACC_NATIVE)) != 0) {
            return false;
        }
        String merged = BytecodeInstructions.mergedOwner(handler);
        if (merged != null) {
            return FLEROVIUM_SQP_MIXIN.equals(merged) || EMBEDDIUM_SQP_MIXIN.equals(merged);
        }
        return handler.name.endsWith("$renderFast") || handler.name.endsWith("$buildGeometryFast")
                || "renderFast".equals(handler.name) || "buildGeometryFast".equals(handler.name);
    }

    /**
     * Clones a cancellable void HEAD handler {@code (VertexConsumer, Camera, float, CallbackInfo)V}
     * into a private boolean-returning method {@code (VertexConsumer, Camera, float)Z} with ZERO
     * {@code CallbackInfo} usage, verifying via exact forward CFG dataflow that every {@code RETURN}
     * has a definite cancelled state (never mixed).
     */
    private static MethodNode buildZeroCiHandler(MethodNode original, String newName) {
        BytecodeInstructions body = BytecodeInstructions.of(original);
        AbstractInsnNode[] code = body.code();
        if (code.length == 0) {
            return null;
        }

        // Verify local slot 4 (CallbackInfo) is ONLY used in a single `ALOAD 4; INVOKEVIRTUAL CallbackInfo.cancel()V`.
        int cancelIndex = -1;
        for (int i = 0; i < code.length; i++) {
            AbstractInsnNode insn = code[i];
            if (insn instanceof VarInsnNode var && var.var == 4) {
                if (var.getOpcode() != ALOAD || i + 1 >= code.length
                        || !member(INVOKEVIRTUAL, CI_INTERNAL, "cancel", "()V").test(code[i + 1])
                        || cancelIndex >= 0) {
                    return null;
                }
                cancelIndex = i;
            } else if (insn instanceof IincInsnNode inc && inc.var == 4) {
                return null;
            }
        }
        if (cancelIndex < 0) {
            return null;
        }

        // Forward CFG dataflow to classify cancelled state at every instruction.
        int n = code.length;
        int[] states = new int[n];
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        states[0] = STATE_FALSE;
        queue.add(0);

        // Precompute try-catch handler entries for each instruction index.
        List<int[]> catchRanges = new ArrayList<>();
        if (original.tryCatchBlocks != null) {
            for (TryCatchBlockNode tc : original.tryCatchBlocks) {
                Integer s = body.labels().get(tc.start);
                Integer e = body.labels().get(tc.end);
                Integer h = body.labels().get(tc.handler);
                if (s == null || e == null || h == null) {
                    return null;
                }
                catchRanges.add(new int[]{s, e, h});
            }
        }

        while (!queue.isEmpty()) {
            int idx = queue.removeFirst();
            int inState = states[idx];
            int outState = (idx == cancelIndex + 1) ? STATE_TRUE : inState;
            AbstractInsnNode insn = code[idx];
            int op = insn.getOpcode();

            for (int[] tc : catchRanges) {
                if (idx >= tc[0] && idx < tc[1]) {
                    propagate(states, queue, tc[2], outState);
                }
            }

            if (op == RETURN || op == ATHROW) {
                continue;
            }
            if (insn instanceof JumpInsnNode jump) {
                Integer targetIdx = body.labels().get(jump.label);
                if (targetIdx == null) {
                    return null;
                }
                propagate(states, queue, targetIdx, outState);
                if (op != GOTO && idx + 1 < n) {
                    propagate(states, queue, idx + 1, outState);
                }
            } else if (insn instanceof TableSwitchInsnNode ts) {
                Integer dflt = body.labels().get(ts.dflt);
                if (dflt == null) return null;
                propagate(states, queue, dflt, outState);
                for (LabelNode l : ts.labels) {
                    Integer li = body.labels().get(l);
                    if (li == null) return null;
                    propagate(states, queue, li, outState);
                }
            } else if (insn instanceof LookupSwitchInsnNode ls) {
                Integer dflt = body.labels().get(ls.dflt);
                if (dflt == null) return null;
                propagate(states, queue, dflt, outState);
                for (LabelNode l : ls.labels) {
                    Integer li = body.labels().get(l);
                    if (li == null) return null;
                    propagate(states, queue, li, outState);
                }
            } else if (idx + 1 < n) {
                propagate(states, queue, idx + 1, outState);
            }
        }

        // Verify cancel site is reachable with definite FALSE state and every reachable RETURN is definite.
        if (states[cancelIndex] != STATE_FALSE) {
            return null;
        }
        for (int i = 0; i < n; i++) {
            if (code[i].getOpcode() == RETURN) {
                if (states[i] == STATE_MIXED) {
                    return null;
                }
            }
        }

        // Clone instructions into new private boolean method.
        MethodNode clone = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC, newName, SQP_FAST_DESC, null, null);
        original.accept(clone);
        clone.access = ACC_PRIVATE | ACC_SYNTHETIC;
        clone.name = newName;
        clone.desc = SQP_FAST_DESC;
        clone.signature = null;
        clone.visibleAnnotations = null;
        clone.invisibleAnnotations = null;
        clone.localVariables = null;
        stripFrames(clone);

        BytecodeInstructions clonedBody = BytecodeInstructions.of(clone);
        AbstractInsnNode[] clonedCode = clonedBody.code();
        if (clonedCode.length != n) {
            return null;
        }

        // Remove `ALOAD 4; INVOKEVIRTUAL CallbackInfo.cancel()V`
        clone.instructions.remove(clonedCode[cancelIndex]);
        clone.instructions.remove(clonedCode[cancelIndex + 1]);

        // Rewrite every RETURN to ICONST_0/ICONST_1 + IRETURN
        for (int i = 0; i < n; i++) {
            if (clonedCode[i].getOpcode() == RETURN) {
                int retVal = (states[i] == STATE_TRUE) ? ICONST_1 : ICONST_0;
                clone.instructions.insertBefore(clonedCode[i], new InsnNode(retVal));
                clone.instructions.set(clonedCode[i], new InsnNode(IRETURN));
            }
        }
        clone.maxStack = Math.max(original.maxStack, 2);
        clone.maxLocals = Math.max(original.maxLocals, 5);
        return clone;
    }

    private static void propagate(int[] states, ArrayDeque<Integer> queue, int targetIdx, int incoming) {
        if (targetIdx < 0 || targetIdx >= states.length) {
            return;
        }
        int prev = states[targetIdx];
        int next = prev | incoming;
        if (next != prev) {
            states[targetIdx] = next;
            queue.addLast(targetIdx);
        }
    }

    private static boolean isolatedLocal(MethodNode target, BytecodeInstructions body,
                                         int start, int end, int local) {
        AbstractInsnNode[] code = body.code();
        Predicate<LabelNode> entersInterior = label -> {
            Integer idx = body.labels().get(label);
            return idx != null && start < idx && idx <= end;
        };
        for (int i = 0; i < code.length; i++) {
            if (start <= i && i <= end) {
                continue;
            }
            AbstractInsnNode node = code[i];
            if (node instanceof VarInsnNode var && var.var == local
                    || node instanceof IincInsnNode inc && inc.var == local
                    || node instanceof JumpInsnNode jump && entersInterior.test(jump.label)
                    || node instanceof TableSwitchInsnNode table && (entersInterior.test(table.dflt)
                    || table.labels.stream().anyMatch(entersInterior))
                    || node instanceof LookupSwitchInsnNode lookup && (entersInterior.test(lookup.dflt)
                    || lookup.labels.stream().anyMatch(entersInterior))) {
                return false;
            }
        }
        return target.tryCatchBlocks == null || target.tryCatchBlocks.stream().noneMatch(tc ->
                entersInterior.test(tc.handler)
                        || body.labels().getOrDefault(tc.start, code.length) <= end
                        && body.labels().getOrDefault(tc.end, 0) > start);
    }

    private static void stripFrames(MethodNode method) {
        for (AbstractInsnNode node = method.instructions.getFirst(); node != null; ) {
            AbstractInsnNode next = node.getNext();
            if (node instanceof FrameNode) {
                method.instructions.remove(node);
            }
            node = next;
        }
    }

    private static void replaceRange(MethodNode method, AbstractInsnNode first, AbstractInsnNode last,
                                     InsnList replacement) {
        method.instructions.insertBefore(first, replacement);
        for (AbstractInsnNode node = first; ; ) {
            AbstractInsnNode next = node.getNext();
            if (node.getOpcode() >= 0 || node instanceof FrameNode) {
                method.instructions.remove(node);
            }
            if (node == last) {
                return;
            }
            node = next;
        }
    }

    private static MethodNode findMethod(ClassNode owner, String name, String desc) {
        if (owner.methods == null) {
            return null;
        }
        for (MethodNode method : owner.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }
}
