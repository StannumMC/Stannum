package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.compat.EmfEtfCacheCompat;
import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.mergedOwner;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

/**
 * ASM {@code postApply} patcher eliminating hot allocations in EMF, ETF, FTB Library, and Oculus/Mekalus:
 * <ol>
 *   <li>Caches {@code BlockEntity.emf$getTypeString()} ({@code Object.toString()} allocation storm).</li>
 *   <li>Replaces per-entity {@code EMFAnimationEntityContext$IterationContext} record allocations in
 *       {@code LivingEntityRenderer} with a reusable per-renderer {@link EmfEtfCacheCompat.SavedIteration}.</li>
 *   <li>Caches {@code ETFUtils2.res(String)} and {@code ETFUtils2.res(String, String)} immutable
 *       {@code ResourceLocation} creation and {@code ETFApi.getBlockEntityTypeToTranslationKey}.</li>
 *   <li>Eliminates {@code CallbackInfoReturnable<Boolean>} allocation storms on {@code ResourceLocation}
 *       validation ({@code m_135841_}, {@code m_135843_}, {@code m_135828_}, {@code m_135835_}):
 *       inlines verified HEAD guards (FTB Library {@code ignoreResourceLocationErrors}, Oculus/Mekalus
 *       {@code iris$blockDUMMY} and {@code iris$allowInvalidPaths}) in exact injection order, and
 *       eliminates ETF {@code MixinIdentifier.etf$illegalPathOverride}'s dead CIR on the
 *       {@code return true} fast path while keeping illegal-path overrides 100% intact.</li>
 *   <li>Caches {@code OuterWrappedRenderType.wrapExactlyOnce} wrapper + lambda allocations.</li>
 * </ol>
 */
public final class EmfEtfCachePatcher {
    public static final String EMF_MIXIN =
            "io.github.stannummc.stannum.mixin.emf.EmfTypeStringCacheMixin";
    public static final String ETF_MIXIN =
            "io.github.stannummc.stannum.mixin.etf.EtfAllocFixMixin";
    public static final String OUTER_WRAPPED_MIXIN =
            "io.github.stannummc.stannum.mixin.oculus.OuterWrappedRenderTypeCacheMixin";

    public static final String BLOCK_ENTITY = "net.minecraft.world.level.block.entity.BlockEntity";
    public static final String EMF_MIXIN_BLOCK_ENTITY = "traben.entity_model_features.mixin.MixinBlockEntity";
    public static final String EMF_ANIM_CONTEXT =
            "traben.entity_model_features.models.animation.EMFAnimationEntityContext";
    public static final String EMF_ITERATION_CONTEXT =
            "traben.entity_model_features.models.animation.EMFAnimationEntityContext$IterationContext";
    public static final String EMF_MANAGER = "traben.entity_model_features.EMFManager";
    public static final String EMF_ENTITY = "traben.entity_model_features.utils.EMFEntity";
    public static final String LIVING_ENTITY_RENDERER =
            "net.minecraft.client.renderer.entity.LivingEntityRenderer";
    public static final String EMF_MIXIN_LIVING_RENDERER =
            "traben.entity_model_features.mixin.rendering.MixinLivingEntityRenderer";

    public static final String ETF_UTILS2 = "traben.entity_texture_features.utils.ETFUtils2";
    public static final String ETF_API = "traben.entity_texture_features.ETFApi";
    public static final String ETF_MIXIN_IDENTIFIER = "traben.entity_texture_features.mixin.MixinIdentifier";
    public static final String ETF_MIXIN_IDENTIFIER_V7 = "traben.entity_texture_features.mixin.mixins.MixinIdentifier";
    private static final String ETF_PATH_HANDLER = "etf$illegalPathOverride";
    public static final String FTB_MIXIN_RESOURCE_LOCATION =
            "dev.ftb.mods.ftblibrary.core.mixin.common.ResourceLocationMixin";
    public static final String FTB_STRING_UTILS_INT = "dev/ftb/mods/ftblibrary/util/StringUtils";
    public static final String IRIS_MIXIN_RESOURCE_LOCATION =
            "net.irisshaders.iris.mixin.texture.MixinResourceLocation";
    public static final String RESOURCE_LOCATION = "net.minecraft.resources.ResourceLocation";
    public static final String OUTER_WRAPPED_RT = "net.irisshaders.iris.layer.OuterWrappedRenderType";

    private static final String BLOCK_ENTITY_INT = BLOCK_ENTITY.replace('.', '/');
    private static final String BLOCK_ENTITY_TYPE_INT = "net/minecraft/world/level/block/entity/BlockEntityType";
    private static final String BLOCK_ENTITY_TYPE_DESC = "L" + BLOCK_ENTITY_TYPE_INT + ";";
    private static final String EMF_ANIM_CONTEXT_INT = EMF_ANIM_CONTEXT.replace('.', '/');
    private static final String EMF_ITERATION_CONTEXT_INT = EMF_ITERATION_CONTEXT.replace('.', '/');
    private static final String EMF_ITERATION_CONTEXT_DESC = "L" + EMF_ITERATION_CONTEXT_INT + ";";
    private static final String EMF_MANAGER_INT = EMF_MANAGER.replace('.', '/');
    private static final String EMF_MANAGER_DESC = "L" + EMF_MANAGER_INT + ";";
    private static final String EMF_ENTITY_INT = EMF_ENTITY.replace('.', '/');
    private static final String EMF_ENTITY_DESC = "L" + EMF_ENTITY_INT + ";";
    private static final String LIVING_ENTITY_RENDERER_INT = LIVING_ENTITY_RENDERER.replace('.', '/');
    private static final String EMF_MIXIN_LIVING_RENDERER_INT = EMF_MIXIN_LIVING_RENDERER.replace('.', '/');
    private static final String FUNCTION_INT = "java/util/function/Function";
    private static final String FUNCTION_DESC = "L" + FUNCTION_INT + ";";
    private static final String BOOLEAN_DESC = "Ljava/lang/Boolean;";
    private static final String ITER_CTOR_DESC =
            "(J" + EMF_ENTITY_DESC + FUNCTION_DESC + BOOLEAN_DESC + "FFFFFFF)V";
    private static final String EMF_LIVING_HANDLER_DESC =
            "(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;I"
                    + "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V";

    private static final String ETF_UTILS2_INT = ETF_UTILS2.replace('.', '/');
    private static final String ETF_API_INT = ETF_API.replace('.', '/');
    private static final String RESOURCE_LOCATION_INT = RESOURCE_LOCATION.replace('.', '/');
    private static final String RESOURCE_LOCATION_DESC = "L" + RESOURCE_LOCATION_INT + ";";
    private static final String OUTER_WRAPPED_INT = OUTER_WRAPPED_RT.replace('.', '/');
    private static final String OUTER_WRAPPED_DESC = "L" + OUTER_WRAPPED_INT + ";";
    private static final String RENDER_TYPE_DESC = "Lnet/minecraft/client/renderer/RenderType;";
    private static final String RENDER_STATE_SHARD_DESC = "Lnet/minecraft/client/renderer/RenderStateShard;";
    private static final String WRAP_EXACTLY_ONCE_DESC =
            "(Ljava/lang/String;" + RENDER_TYPE_DESC + RENDER_STATE_SHARD_DESC + ")" + OUTER_WRAPPED_DESC;
    private static final String CIR_INT =
            "org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable";
    private static final String CI_INT =
            "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    private static final String STRING_CIR_HANDLER_DESC = "(Ljava/lang/String;L" + CIR_INT + ";)V";
    private static final String CHAR_CIR_HANDLER_DESC = "(CL" + CIR_INT + ";)V";
    private static final String COMPAT_INT = EmfEtfCacheCompat.class.getName().replace('.', '/');
    private static final String SAVED_ITER_INT = EmfEtfCacheCompat.SavedIteration.class.getName().replace('.', '/');
    private static final String SAVED_ITER_DESC = "L" + SAVED_ITER_INT + ";";

    private static final String CAPTURE_METHOD = "stannum$captureInto";
    private static final String RESTORE_METHOD = "stannum$restoreFrom";
    private static final String SAVED_ITER_FIELD = "stannum$savedIteration";

    /**
     * Guards the paired {@code EMFAnimationEntityContext} + {@code LivingEntityRenderer} patch
     * atomically when {@link #matchesEmf(BytecodeProbe)} runs during startup probing.
     */
    private static volatile boolean emfIterationBlockedByProbe;

    private enum HeadGuard {
        FTB_IGNORE_ERRORS,
        IRIS_BLOCK_DUMMY,
        IRIS_ALLOW_UPPERCASE
    }

    private EmfEtfCachePatcher() {}

    public static void resetProbeStateForTesting() {
        emfIterationBlockedByProbe = false;
    }

    public static boolean matchesEmf(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        boolean beMatch = matchesEmfBlockEntity(probe);
        boolean iterMatch = matchesEmfIteration(probe);
        emfIterationBlockedByProbe = !iterMatch;
        return beMatch || iterMatch;
    }

    public static boolean matchesEmfBlockEntity(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return probe.hasClass(BLOCK_ENTITY)
                && probe.resolveMethod(EMF_MIXIN_BLOCK_ENTITY, "emf$getTypeString", "()Ljava/lang/String;",
                        EmfEtfCachePatcher::isOriginalEmfBlockEntityTypeString) != null;
    }

    public static boolean matchesEmfIteration(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        if (!probe.hasClass(LIVING_ENTITY_RENDERER)
                || !probe.hasMethod(EMF_MANAGER, "getInstance", "()" + EMF_MANAGER_DESC)
                || !probe.hasField(EMF_MANAGER, "entityRenderCount", "J")
                || !probe.hasField(EMF_ANIM_CONTEXT, "IEMFEntity", EMF_ENTITY_DESC)
                || !probe.hasField(EMF_ANIM_CONTEXT, "layerFactory", FUNCTION_DESC)
                || !probe.hasField(EMF_ANIM_CONTEXT, "lodFrameSkipping", BOOLEAN_DESC)
                || !probe.hasField(EMF_ANIM_CONTEXT, "shadowSize", "F")
                || !probe.hasField(EMF_ANIM_CONTEXT, "shadowOpacity", "F")
                || !probe.hasField(EMF_ANIM_CONTEXT, "leashX", "F")
                || !probe.hasField(EMF_ANIM_CONTEXT, "leashY", "F")
                || !probe.hasField(EMF_ANIM_CONTEXT, "leashZ", "F")
                || !probe.hasField(EMF_ANIM_CONTEXT, "shadowX", "F")
                || !probe.hasField(EMF_ANIM_CONTEXT, "shadowZ", "F")) {
            return false;
        }
        if (probe.resolveMethod(EMF_ANIM_CONTEXT, "getIterationContext", "()" + EMF_ITERATION_CONTEXT_DESC,
                EmfEtfCachePatcher::isOriginalGetIterationContext) == null
                || probe.resolveMethod(EMF_ANIM_CONTEXT, "setIterationContext", "(" + EMF_ITERATION_CONTEXT_DESC + ")V",
                EmfEtfCachePatcher::isOriginalSetIterationContext) == null) {
            return false;
        }
        MethodNode grab = probe.resolveMethod(EMF_MIXIN_LIVING_RENDERER, "emf$grabEntity", EMF_LIVING_HANDLER_DESC,
                m -> extractHeldIterationFieldFromGrab(m, EMF_MIXIN_LIVING_RENDERER_INT) != null);
        MethodNode loop = probe.resolveMethod(EMF_MIXIN_LIVING_RENDERER, "emf$eachFeatureLoop", EMF_LIVING_HANDLER_DESC,
                m -> extractHeldIterationFieldFromFeatureLoop(m, EMF_MIXIN_LIVING_RENDERER_INT) != null);
        if (grab == null || loop == null) {
            return false;
        }
        String grabField = extractHeldIterationFieldFromGrab(grab, EMF_MIXIN_LIVING_RENDERER_INT);
        String loopField = extractHeldIterationFieldFromFeatureLoop(loop, EMF_MIXIN_LIVING_RENDERER_INT);
        return grabField != null && grabField.equals(loopField);
    }

    public static boolean matchesEtf(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return matchesEtfRes(probe) || matchesEtfApi(probe) || matchesEtfResourceLocation(probe);
    }

    public static boolean matchesEtfRes(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return probe.resolveMethod(ETF_UTILS2, "res", "(Ljava/lang/String;)" + RESOURCE_LOCATION_DESC,
                        EmfEtfCachePatcher::isOriginalRes1) != null
                && probe.resolveMethod(ETF_UTILS2, "res", "(Ljava/lang/String;Ljava/lang/String;)" + RESOURCE_LOCATION_DESC,
                        EmfEtfCachePatcher::isOriginalRes2) != null;
    }

    public static boolean matchesEtfApi(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return probe.resolveMethod(ETF_API, "getBlockEntityTypeToTranslationKey",
                        "(" + BLOCK_ENTITY_TYPE_DESC + ")Ljava/lang/String;",
                        EmfEtfCachePatcher::isOriginalBeTranslationKey) != null;
    }

    public static boolean matchesEtfResourceLocation(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        if (!probe.hasMethod(RESOURCE_LOCATION, "m_135841_", "(Ljava/lang/String;)Z")
                || !probe.hasMethod(RESOURCE_LOCATION, "m_135828_", "(C)Z")) {
            return false;
        }
        // ETF 7 moved its mixins. Reject an ambiguous two-version classpath instead of
        // assuming which handler Mixin will weave; the exact no-side-effects guard stays intact.
        String owner = null;
        for (String candidate : List.of(ETF_MIXIN_IDENTIFIER, ETF_MIXIN_IDENTIFIER_V7)) {
            if (probe.hasClass(candidate)) {
                if (owner != null) return false;
                owner = candidate;
            }
        }
        return owner != null && probe.resolveMethod(owner, ETF_PATH_HANDLER, STRING_CIR_HANDLER_DESC,
                method -> ETF_PATH_HANDLER.equals(method.name) && isNoOpOnTrueReturnHandler(method)) != null;
    }

    public static boolean matchesOuterWrapped(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return probe.resolveMethod(OUTER_WRAPPED_RT, "wrapExactlyOnce", WRAP_EXACTLY_ONCE_DESC,
                EmfEtfCachePatcher::isOriginalWrapExactlyOnce) != null;
    }

    public static boolean patchPostApply(String targetClassName, ClassNode targetClass) {
        if (targetClass == null || targetClassName == null) {
            return false;
        }
        try {
            return switch (targetClassName) {
                case BLOCK_ENTITY -> patchBlockEntityEmfTypeString(targetClass);
                case EMF_ANIM_CONTEXT -> patchEmfAnimationContext(targetClass);
                case LIVING_ENTITY_RENDERER -> patchLivingEntityRendererEmf(targetClass);
                case ETF_UTILS2 -> patchEtfUtilsRes(targetClass);
                case ETF_API -> patchEtfApiTranslationKey(targetClass);
                case RESOURCE_LOCATION -> patchResourceLocationValidPath(targetClass);
                case OUTER_WRAPPED_RT -> patchOuterWrappedRenderType(targetClass);
                default -> false;
            };
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("emf_etf:EmfEtfCachePatcher", targetClassName, failure);
            return false;
        }
    }

    public static boolean patchBlockEntityEmfTypeString(ClassNode target) {
        if (target == null || !BLOCK_ENTITY_INT.equals(target.name) || target.methods == null
                || !EmfEtfCacheCompat.isEmfTypeCacheEnabled()) {
            return false;
        }
        MethodNode method = findMethod(target, "emf$getTypeString", "()Ljava/lang/String;");
        if (method == null || !isOriginalEmfBlockEntityTypeString(method)) {
            return false;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();
        // Replace `invokevirtual Object.toString()Ljava/lang/String;` at index 2 with cached helper.
        method.instructions.set(code[2], new MethodInsnNode(
                INVOKESTATIC,
                COMPAT_INT,
                "cachedBlockEntityTypeString",
                "(Ljava/lang/Object;)Ljava/lang/String;",
                false));
        return true;
    }

    /**
     * Adds {@code stannum$captureInto(SavedIteration)} and {@code stannum$restoreFrom(SavedIteration)}
     * to {@code EMFAnimationEntityContext}, reading/writing the exact same 11 fields as upstream
     * {@code getIterationContext()} / {@code setIterationContext(IterationContext)} with zero heap allocation.
     */
    public static boolean patchEmfAnimationContext(ClassNode target) {
        if (target == null || !EMF_ANIM_CONTEXT_INT.equals(target.name) || target.methods == null
                || !EmfEtfCacheCompat.isEmfTypeCacheEnabled() || emfIterationBlockedByProbe) {
            return false;
        }
        String helperDesc = "(" + SAVED_ITER_DESC + ")V";
        if (findMethod(target, CAPTURE_METHOD, helperDesc) != null
                || findMethod(target, RESTORE_METHOD, helperDesc) != null) {
            return false;
        }
        MethodNode getMethod = findMethod(target, "getIterationContext", "()" + EMF_ITERATION_CONTEXT_DESC);
        MethodNode setMethod = findMethod(target, "setIterationContext", "(" + EMF_ITERATION_CONTEXT_DESC + ")V");
        if (getMethod == null || setMethod == null
                || !isOriginalGetIterationContext(getMethod)
                || !isOriginalSetIterationContext(setMethod)) {
            return false;
        }

        MethodNode capture = new MethodNode(ACC_PUBLIC | ACC_STATIC | ACC_SYNTHETIC,
                CAPTURE_METHOD, helperDesc, null, null);
        InsnList cap = capture.instructions;
        cap.add(new VarInsnNode(ALOAD, 0));
        cap.add(new MethodInsnNode(INVOKESTATIC, EMF_MANAGER_INT, "getInstance", "()" + EMF_MANAGER_DESC, false));
        cap.add(new FieldInsnNode(GETFIELD, EMF_MANAGER_INT, "entityRenderCount", "J"));
        cap.add(new FieldInsnNode(PUTFIELD, SAVED_ITER_INT, "entityRenderCount", "J"));
        emitCaptureField(cap, "IEMFEntity", EMF_ENTITY_DESC, "entity", "Ljava/lang/Object;");
        emitCaptureField(cap, "layerFactory", FUNCTION_DESC, "layerFactory", "Ljava/lang/Object;");
        emitCaptureField(cap, "lodFrameSkipping", BOOLEAN_DESC, "lodFrameSkipping", BOOLEAN_DESC);
        emitCaptureField(cap, "shadowSize", "F", "shadowSize", "F");
        emitCaptureField(cap, "shadowOpacity", "F", "shadowOpacity", "F");
        emitCaptureField(cap, "leashX", "F", "leashX", "F");
        emitCaptureField(cap, "leashY", "F", "leashY", "F");
        emitCaptureField(cap, "leashZ", "F", "leashZ", "F");
        emitCaptureField(cap, "shadowX", "F", "shadowX", "F");
        emitCaptureField(cap, "shadowZ", "F", "shadowZ", "F");
        cap.add(new InsnNode(RETURN));
        capture.maxStack = 3;
        capture.maxLocals = 1;

        MethodNode restore = new MethodNode(ACC_PUBLIC | ACC_STATIC | ACC_SYNTHETIC,
                RESTORE_METHOD, helperDesc, null, null);
        InsnList res = restore.instructions;
        res.add(new MethodInsnNode(INVOKESTATIC, EMF_MANAGER_INT, "getInstance", "()" + EMF_MANAGER_DESC, false));
        res.add(new VarInsnNode(ALOAD, 0));
        res.add(new FieldInsnNode(GETFIELD, SAVED_ITER_INT, "entityRenderCount", "J"));
        res.add(new FieldInsnNode(PUTFIELD, EMF_MANAGER_INT, "entityRenderCount", "J"));
        emitRestoreField(res, "entity", "Ljava/lang/Object;", EMF_ENTITY_INT, "IEMFEntity", EMF_ENTITY_DESC);
        emitRestoreField(res, "layerFactory", "Ljava/lang/Object;", FUNCTION_INT, "layerFactory", FUNCTION_DESC);
        emitRestoreField(res, "lodFrameSkipping", BOOLEAN_DESC, null, "lodFrameSkipping", BOOLEAN_DESC);
        emitRestoreField(res, "shadowSize", "F", null, "shadowSize", "F");
        emitRestoreField(res, "shadowOpacity", "F", null, "shadowOpacity", "F");
        emitRestoreField(res, "leashX", "F", null, "leashX", "F");
        emitRestoreField(res, "leashY", "F", null, "leashY", "F");
        emitRestoreField(res, "leashZ", "F", null, "leashZ", "F");
        emitRestoreField(res, "shadowX", "F", null, "shadowX", "F");
        emitRestoreField(res, "shadowZ", "F", null, "shadowZ", "F");
        res.add(new InsnNode(RETURN));
        restore.maxStack = 3;
        restore.maxLocals = 1;

        target.methods.add(capture);
        target.methods.add(restore);
        return true;
    }

    /**
     * Rewrites EMF's merged {@code emf$grabEntity} and {@code emf$eachFeatureLoop} on
     * {@code LivingEntityRenderer} to reuse a per-renderer {@link EmfEtfCacheCompat.SavedIteration}
     * instead of allocating a new {@code IterationContext} record on every rendered living entity.
     */
    public static boolean patchLivingEntityRendererEmf(ClassNode target) {
        if (target == null || !LIVING_ENTITY_RENDERER_INT.equals(target.name)
                || target.methods == null || target.fields == null
                || !EmfEtfCacheCompat.isEmfTypeCacheEnabled() || emfIterationBlockedByProbe) {
            return false;
        }
        if (hasField(target, SAVED_ITER_FIELD, SAVED_ITER_DESC)) {
            return false;
        }

        MethodNode grabMethod = null;
        MethodNode loopMethod = null;
        String heldFieldName = null;
        for (MethodNode m : target.methods) {
            if ((m.access & ACC_STATIC) != 0 || !EMF_LIVING_HANDLER_DESC.equals(m.desc)
                    || !EMF_MIXIN_LIVING_RENDERER.equals(mergedOwner(m))) {
                continue;
            }
            String fromGrab = extractHeldIterationFieldFromGrab(m, LIVING_ENTITY_RENDERER_INT);
            if (fromGrab != null) {
                if (grabMethod != null) {
                    return false;
                }
                grabMethod = m;
                if (heldFieldName == null) {
                    heldFieldName = fromGrab;
                } else if (!heldFieldName.equals(fromGrab)) {
                    return false;
                }
                continue;
            }
            String fromLoop = extractHeldIterationFieldFromFeatureLoop(m, LIVING_ENTITY_RENDERER_INT);
            if (fromLoop != null) {
                if (loopMethod != null) {
                    return false;
                }
                loopMethod = m;
                if (heldFieldName == null) {
                    heldFieldName = fromLoop;
                } else if (!heldFieldName.equals(fromLoop)) {
                    return false;
                }
            }
        }
        if (grabMethod == null || loopMethod == null || heldFieldName == null) {
            return false;
        }
        // Verify no other method (except <init>) reads or writes emf$heldIteration.
        for (MethodNode m : target.methods) {
            if (m == grabMethod || m == loopMethod || "<init>".equals(m.name)) {
                continue;
            }
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof FieldInsnNode fi
                        && LIVING_ENTITY_RENDERER_INT.equals(fi.owner)
                        && heldFieldName.equals(fi.name)
                        && EMF_ITERATION_CONTEXT_DESC.equals(fi.desc)) {
                    return false;
                }
            }
        }

        target.fields.add(new FieldNode(
                ACC_PRIVATE | ACC_TRANSIENT | ACC_SYNTHETIC,
                SAVED_ITER_FIELD,
                SAVED_ITER_DESC,
                null,
                null));

        String helperDesc = "(" + SAVED_ITER_DESC + ")V";

        // Rewrite grabMethod:
        // SavedIteration s = this.stannum$savedIteration;
        // if (s == null) { s = new SavedIteration(); this.stannum$savedIteration = s; }
        // EMFAnimationEntityContext.stannum$captureInto(s);
        InsnList grabOut = grabMethod.instructions;
        grabOut.clear();
        if (grabMethod.localVariables != null) {
            grabMethod.localVariables.clear();
        }
        LabelNode captureLabel = new LabelNode();
        grabOut.add(new VarInsnNode(ALOAD, 0));
        grabOut.add(new FieldInsnNode(GETFIELD, LIVING_ENTITY_RENDERER_INT, SAVED_ITER_FIELD, SAVED_ITER_DESC));
        grabOut.add(new VarInsnNode(ASTORE, 8));
        grabOut.add(new VarInsnNode(ALOAD, 8));
        grabOut.add(new JumpInsnNode(IFNONNULL, captureLabel));
        grabOut.add(new TypeInsnNode(NEW, SAVED_ITER_INT));
        grabOut.add(new InsnNode(DUP));
        grabOut.add(new MethodInsnNode(INVOKESPECIAL, SAVED_ITER_INT, "<init>", "()V", false));
        grabOut.add(new VarInsnNode(ASTORE, 8));
        grabOut.add(new VarInsnNode(ALOAD, 0));
        grabOut.add(new VarInsnNode(ALOAD, 8));
        grabOut.add(new FieldInsnNode(PUTFIELD, LIVING_ENTITY_RENDERER_INT, SAVED_ITER_FIELD, SAVED_ITER_DESC));
        grabOut.add(captureLabel);
        grabOut.add(new FrameNode(F_APPEND, 1, new Object[]{SAVED_ITER_INT}, 0, null));
        grabOut.add(new VarInsnNode(ALOAD, 8));
        grabOut.add(new MethodInsnNode(INVOKESTATIC, EMF_ANIM_CONTEXT_INT, CAPTURE_METHOD, helperDesc, false));
        grabOut.add(new InsnNode(RETURN));
        grabMethod.maxStack = Math.max(grabMethod.maxStack, 2);
        grabMethod.maxLocals = Math.max(grabMethod.maxLocals, 9);

        // Rewrite loopMethod:
        // SavedIteration s = this.stannum$savedIteration;
        // if (s != null && EMFManager.getInstance().entityRenderCount != s.entityRenderCount) {
        //     EMFAnimationEntityContext.stannum$restoreFrom(s);
        // }
        InsnList loopOut = loopMethod.instructions;
        loopOut.clear();
        if (loopMethod.localVariables != null) {
            loopMethod.localVariables.clear();
        }
        LabelNode doneLabel = new LabelNode();
        loopOut.add(new VarInsnNode(ALOAD, 0));
        loopOut.add(new FieldInsnNode(GETFIELD, LIVING_ENTITY_RENDERER_INT, SAVED_ITER_FIELD, SAVED_ITER_DESC));
        loopOut.add(new VarInsnNode(ASTORE, 8));
        loopOut.add(new VarInsnNode(ALOAD, 8));
        loopOut.add(new JumpInsnNode(IFNULL, doneLabel));
        loopOut.add(new MethodInsnNode(INVOKESTATIC, EMF_MANAGER_INT, "getInstance", "()" + EMF_MANAGER_DESC, false));
        loopOut.add(new FieldInsnNode(GETFIELD, EMF_MANAGER_INT, "entityRenderCount", "J"));
        loopOut.add(new VarInsnNode(ALOAD, 8));
        loopOut.add(new FieldInsnNode(GETFIELD, SAVED_ITER_INT, "entityRenderCount", "J"));
        loopOut.add(new InsnNode(LCMP));
        loopOut.add(new JumpInsnNode(IFEQ, doneLabel));
        loopOut.add(new VarInsnNode(ALOAD, 8));
        loopOut.add(new MethodInsnNode(INVOKESTATIC, EMF_ANIM_CONTEXT_INT, RESTORE_METHOD, helperDesc, false));
        loopOut.add(doneLabel);
        loopOut.add(new FrameNode(F_APPEND, 1, new Object[]{SAVED_ITER_INT}, 0, null));
        loopOut.add(new InsnNode(RETURN));
        loopMethod.maxStack = Math.max(loopMethod.maxStack, 4);
        loopMethod.maxLocals = Math.max(loopMethod.maxLocals, 9);
        return true;
    }

    public static boolean patchEtfUtilsRes(ClassNode target) {
        if (target == null || !ETF_UTILS2_INT.equals(target.name) || target.methods == null
                || !EmfEtfCacheCompat.isEtfAllocFixEnabled()) {
            return false;
        }
        boolean patched = false;
        MethodNode res1 = findMethod(target, "res", "(Ljava/lang/String;)" + RESOURCE_LOCATION_DESC);
        if (res1 != null && isOriginalRes1(res1)) {
            InsnList out = res1.instructions;
            out.clear();
            if (res1.localVariables != null) {
                res1.localVariables.clear();
            }
            out.add(new VarInsnNode(ALOAD, 0));
            out.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INT, "cachedRes",
                    "(Ljava/lang/String;)" + RESOURCE_LOCATION_DESC, false));
            out.add(new InsnNode(ARETURN));
            res1.maxStack = 1;
            res1.maxLocals = 1;
            patched = true;
        }
        MethodNode res2 = findMethod(target, "res", "(Ljava/lang/String;Ljava/lang/String;)" + RESOURCE_LOCATION_DESC);
        if (res2 != null && isOriginalRes2(res2)) {
            InsnList out = res2.instructions;
            out.clear();
            if (res2.localVariables != null) {
                res2.localVariables.clear();
            }
            out.add(new VarInsnNode(ALOAD, 0));
            out.add(new VarInsnNode(ALOAD, 1));
            out.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INT, "cachedRes",
                    "(Ljava/lang/String;Ljava/lang/String;)" + RESOURCE_LOCATION_DESC, false));
            out.add(new InsnNode(ARETURN));
            res2.maxStack = 2;
            res2.maxLocals = 2;
            patched = true;
        }
        return patched;
    }

    public static boolean patchEtfApiTranslationKey(ClassNode target) {
        if (target == null || !ETF_API_INT.equals(target.name) || target.methods == null
                || !EmfEtfCacheCompat.isEtfAllocFixEnabled()) {
            return false;
        }
        MethodNode method = findMethod(target, "getBlockEntityTypeToTranslationKey",
                "(" + BLOCK_ENTITY_TYPE_DESC + ")Ljava/lang/String;");
        if (method == null || !isOriginalBeTranslationKey(method)) {
            return false;
        }
        InsnList out = method.instructions;
        out.clear();
        if (method.localVariables != null) {
            method.localVariables.clear();
        }
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INT, "cachedBlockEntityTranslationKey",
                "(" + BLOCK_ENTITY_TYPE_DESC + ")Ljava/lang/String;", false));
        out.add(new InsnNode(ARETURN));
        method.maxStack = 1;
        method.maxLocals = 1;
        return true;
    }

    /**
     * Eliminates {@code CallbackInfoReturnable<Boolean>} allocation storms across all four
     * {@code ResourceLocation} validation methods ({@code m_135841_} {@code isValidPath},
     * {@code m_135843_} {@code isValidNamespace}, {@code m_135828_} {@code validPathChar},
     * {@code m_135835_} {@code validNamespaceChar}):
     * <ul>
     *   <li>Inlines verified HEAD guards from FTB Library ({@code StringUtils.ignoreResourceLocationErrors})
     *       and Oculus/Mekalus ({@code iris$blockDUMMY}, {@code iris$allowInvalidPaths}) in exact observed
     *       injection order.</li>
     *   <li>Eliminates ETF {@code MixinIdentifier.etf$illegalPathOverride}'s dead CIR on the
     *       {@code return true} fast path of {@code m_135841_} while leaving {@code return false}
     *       100% intact for illegal-path overrides.</li>
     * </ul>
     * Any unrecognized third-party handler causes that region to be skipped safely without modifying it.
     */
    public static boolean patchResourceLocationValidPath(ClassNode target) {
        if (target == null || !RESOURCE_LOCATION_INT.equals(target.name) || target.methods == null
                || !EmfEtfCacheCompat.isEtfAllocFixEnabled()) {
            return false;
        }
        boolean patched = false;
        patched |= patchResourceLocationStringMethod(target, "m_135841_", true);
        patched |= patchResourceLocationStringMethod(target, "m_135843_", false);
        patched |= patchResourceLocationCharMethod(target, "m_135828_");
        patched |= patchResourceLocationCharMethod(target, "m_135835_");
        return patched;
    }

    private static boolean patchResourceLocationStringMethod(
            ClassNode target, String methodName, boolean stripEtfTrueTail) {
        MethodNode method = findMethod(target, methodName, "(Ljava/lang/String;)Z");
        if (method == null || (method.access & ACC_STATIC) == 0 || !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        boolean patched = false;

        // 1) Strip ETF's dead CIR on the `return true` tail of isValidPath (m_135841_) first,
        //    so indices before `trueStart` remain untouched for step 2.
        if (stripEtfTrueTail) {
            patched |= stripEtfTrueReturnTail(target, method);
        }

        // 2) Inline verified HEAD CIR guards (FTB Library / Oculus iris$blockDUMMY) in exact order.
        BytecodeInstructions body = BytecodeInstructions.of(method);
        int loopHeaderIdx = findStringLoopHeader(body);
        if (loopHeaderIdx > 0) {
            List<HeadGuard> guards = analyzeHeadGuards(target, body, loopHeaderIdx, true);
            if (guards != null && !guards.isEmpty()) {
                replaceHeadPrefix(method, body.code()[loopHeaderIdx], guards);
                patched = true;
            }
        }
        return patched;
    }

    private static boolean patchResourceLocationCharMethod(ClassNode target, String methodName) {
        MethodNode method = findMethod(target, methodName, "(C)Z");
        if (method == null || (method.access & ACC_STATIC) == 0 || !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        int vanillaStart = findVanillaCharCheckHeader(body);
        if (vanillaStart <= 0) {
            return false;
        }
        List<HeadGuard> guards = analyzeHeadGuards(target, body, vanillaStart, false);
        if (guards == null || guards.isEmpty()) {
            return false;
        }
        replaceHeadPrefix(method, body.code()[vanillaStart], guards);
        return true;
    }

    private static boolean stripEtfTrueReturnTail(ClassNode target, MethodNode isValidPath) {
        // Locate the unique merged ETF MixinIdentifier handler and prove it is a no-op when returnValue == true.
        MethodNode etfHandler = null;
        for (MethodNode m : target.methods) {
            // ETF 7 also merges allowPathAndLog with the same descriptor as its injector.
            if ((m.access & ACC_STATIC) != 0 && STRING_CIR_HANDLER_DESC.equals(m.desc)
                    && m.name.endsWith("$" + ETF_PATH_HANDLER)
                    && (ETF_MIXIN_IDENTIFIER.equals(mergedOwner(m))
                        || ETF_MIXIN_IDENTIFIER_V7.equals(mergedOwner(m)))) {
                if (etfHandler != null || !isNoOpOnTrueReturnHandler(m)) {
                    return false;
                }
                etfHandler = m;
            }
        }
        if (etfHandler == null) {
            return false;
        }

        BytecodeInstructions body = BytecodeInstructions.of(isValidPath);
        AbstractInsnNode[] code = body.code();
        int loopHeaderIdx = findStringLoopHeader(body);
        if (loopHeaderIdx < 0 || loopHeaderIdx + 5 >= code.length) {
            return false;
        }
        if (!(code[loopHeaderIdx + 5] instanceof JumpInsnNode loopExit)) {
            return false;
        }
        Integer trueStartObj = body.labels().get(loopExit.label);
        if (trueStartObj == null) {
            return false;
        }
        int trueStart = trueStartObj;
        // Must start with ICONST_1 and actually contain Mixin's injected CIR tail (more than 2 insns).
        if (trueStart <= loopHeaderIdx + 10 || trueStart + 2 >= code.length
                || code[trueStart].getOpcode() != ICONST_1
                || code[code.length - 1].getOpcode() != IRETURN) {
            return false;
        }

        // Verify no jump in [0, trueStart) enters (trueStart, code.length), and verify the tail
        // ONLY allocates CallbackInfoReturnable and invokes our single verified ETF handler.
        for (int i = 0; i < trueStart; i++) {
            if (code[i] instanceof JumpInsnNode jump) {
                Integer dst = body.labels().get(jump.label);
                if (dst != null && dst > trueStart) {
                    return false;
                }
            }
        }
        int cirNewCount = 0;
        int etfCallCount = 0;
        for (int i = trueStart; i < code.length; i++) {
            AbstractInsnNode insn = code[i];
            int op = insn.getOpcode();
            if (op == PUTFIELD || op == PUTSTATIC || op == INVOKEDYNAMIC || op == ATHROW) {
                return false;
            }
            if (insn instanceof TypeInsnNode type && op == NEW) {
                if (!CIR_INT.equals(type.desc)) {
                    return false;
                }
                cirNewCount++;
            } else if (insn instanceof MethodInsnNode call) {
                if (op == INVOKESTATIC && RESOURCE_LOCATION_INT.equals(call.owner)
                        && etfHandler.name.equals(call.name) && STRING_CIR_HANDLER_DESC.equals(call.desc)) {
                    etfCallCount++;
                } else if (!isAllowedCirReturnCall(call)) {
                    // Another mod's handler or unexpected call -> abort safely!
                    return false;
                }
            } else if (insn instanceof JumpInsnNode jump) {
                Integer dst = body.labels().get(jump.label);
                if (dst == null || dst < trueStart) {
                    return false;
                }
            }
        }
        if (cirNewCount != 1 || etfCallCount != 1) {
            return false;
        }

        AbstractInsnNode anchor = code[trueStart];
        InsnList replacement = new InsnList();
        replacement.add(new InsnNode(ICONST_1));
        replacement.add(new InsnNode(IRETURN));
        isValidPath.instructions.insertBefore(anchor, replacement);
        AbstractInsnNode cursor = anchor;
        while (cursor != null) {
            AbstractInsnNode next = cursor.getNext();
            isValidPath.instructions.remove(cursor);
            cursor = next;
        }
        stripFrames(isValidPath);
        if (isValidPath.localVariables != null) {
            isValidPath.localVariables.clear();
        }
        return true;
    }

    private static int findStringLoopHeader(BytecodeInstructions body) {
        AbstractInsnNode[] code = body.code();
        for (int i = 0; i + 5 < code.length; i++) {
            if (code[i].getOpcode() == ICONST_0
                    && code[i + 1] instanceof VarInsnNode store
                    && store.getOpcode() == ISTORE
                    && store.var >= 1
                    && body.matches(i + 2, List.of(
                    variable(ILOAD, store.var),
                    variable(ALOAD, 0),
                    member(INVOKEVIRTUAL, "java/lang/String", "length", "()I"),
                    opcode(IF_ICMPGE)))) {
                return i;
            }
        }
        return -1;
    }

    private static int findVanillaCharCheckHeader(BytecodeInstructions body) {
        AbstractInsnNode[] code = body.code();
        for (int i = 0; i + 11 < code.length; i++) {
            if (body.matches(i, List.of(variable(ILOAD, 0), bipush(95), opcode(IF_ICMPEQ)))
                    && body.matches(i + 3, List.of(variable(ILOAD, 0), bipush(45), opcode(IF_ICMPEQ)))
                    && body.matches(i + 6, List.of(variable(ILOAD, 0), bipush(97), opcode(IF_ICMPLT)))
                    && body.matches(i + 9, List.of(variable(ILOAD, 0), bipush(122), opcode(IF_ICMPLE)))) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Strictly verifies that {@code [0, vanillaStart)} consists solely of Mixin HEAD
     * {@code CallbackInfoReturnable} wrappers invoking known pure guards, returning those guards
     * in exact execution order, or {@code null} if anything unexpected is present.
     */
    private static List<HeadGuard> analyzeHeadGuards(
            ClassNode target, BytecodeInstructions body, int vanillaStart, boolean isString) {
        AbstractInsnNode[] code = body.code();
        // Ensure nothing in the vanilla body jumps back into the prefix.
        for (int i = vanillaStart; i < code.length; i++) {
            AbstractInsnNode insn = code[i];
            if (insn instanceof JumpInsnNode jump) {
                Integer dst = body.labels().get(jump.label);
                if (dst != null && dst < vanillaStart) {
                    return null;
                }
            } else if (insn instanceof TableSwitchInsnNode || insn instanceof LookupSwitchInsnNode) {
                return null;
            }
        }

        String expectedHandlerDesc = isString ? STRING_CIR_HANDLER_DESC : CHAR_CIR_HANDLER_DESC;
        List<HeadGuard> guards = new ArrayList<>(2);
        int cirNewCount = 0;
        for (int i = 0; i < vanillaStart; i++) {
            AbstractInsnNode insn = code[i];
            int op = insn.getOpcode();
            if (op == PUTFIELD || op == PUTSTATIC || op == GETFIELD || op == GETSTATIC
                    || op == INVOKEDYNAMIC || op == ATHROW
                    || insn instanceof TableSwitchInsnNode || insn instanceof LookupSwitchInsnNode) {
                return null;
            }
            if (insn instanceof TypeInsnNode type) {
                if (op != NEW || !CIR_INT.equals(type.desc)) {
                    return null;
                }
                cirNewCount++;
            } else if (insn instanceof MethodInsnNode call) {
                if (op == INVOKESTATIC && RESOURCE_LOCATION_INT.equals(call.owner)
                        && expectedHandlerDesc.equals(call.desc)) {
                    MethodNode handler = findMethod(target, call.name, call.desc);
                    HeadGuard guard = classifyHeadGuard(handler, expectedHandlerDesc, isString);
                    if (guard == null) {
                        return null;
                    }
                    guards.add(guard);
                } else if (!isAllowedCirHeadCall(call)) {
                    return null;
                }
            } else if (insn instanceof JumpInsnNode jump) {
                Integer dst = body.labels().get(jump.label);
                if (dst == null || dst <= i || dst > vanillaStart) {
                    return null;
                }
            }
        }
        if (cirNewCount == 0 || cirNewCount != guards.size()) {
            return null;
        }
        return guards;
    }

    private static HeadGuard classifyHeadGuard(MethodNode handler, String expectedDesc, boolean isString) {
        if (handler == null || (handler.access & ACC_STATIC) == 0 || !expectedDesc.equals(handler.desc)
                || !handler.tryCatchBlocks.isEmpty()) {
            return null;
        }
        String owner = mergedOwner(handler);
        if (FTB_MIXIN_RESOURCE_LOCATION.equals(owner) && isOriginalFtbIgnoreErrors(handler)) {
            return HeadGuard.FTB_IGNORE_ERRORS;
        }
        if (IRIS_MIXIN_RESOURCE_LOCATION.equals(owner)) {
            if (isString && isOriginalIrisBlockDummy(handler)) {
                return HeadGuard.IRIS_BLOCK_DUMMY;
            }
            if (!isString && isOriginalIrisAllowUppercase(handler)) {
                return HeadGuard.IRIS_ALLOW_UPPERCASE;
            }
        }
        return null;
    }

    private static void replaceHeadPrefix(MethodNode method, AbstractInsnNode vanillaAnchor, List<HeadGuard> guards) {
        InsnList replacement = new InsnList();
        for (HeadGuard guard : guards) {
            LabelNode next = new LabelNode();
            switch (guard) {
                case FTB_IGNORE_ERRORS -> {
                    replacement.add(new FieldInsnNode(
                            GETSTATIC, FTB_STRING_UTILS_INT, "ignoreResourceLocationErrors", "Z"));
                    replacement.add(new JumpInsnNode(IFEQ, next));
                    replacement.add(new InsnNode(ICONST_1));
                    replacement.add(new InsnNode(IRETURN));
                    replacement.add(next);
                }
                case IRIS_BLOCK_DUMMY -> {
                    replacement.add(new VarInsnNode(ALOAD, 0));
                    replacement.add(new LdcInsnNode("DUMMY"));
                    replacement.add(new MethodInsnNode(
                            INVOKEVIRTUAL, "java/lang/String", "equals", "(Ljava/lang/Object;)Z", false));
                    replacement.add(new JumpInsnNode(IFEQ, next));
                    replacement.add(new InsnNode(ICONST_0));
                    replacement.add(new InsnNode(IRETURN));
                    replacement.add(next);
                }
                case IRIS_ALLOW_UPPERCASE -> {
                    replacement.add(new VarInsnNode(ILOAD, 0));
                    replacement.add(new IntInsnNode(BIPUSH, 'A'));
                    replacement.add(new JumpInsnNode(IF_ICMPLT, next));
                    replacement.add(new VarInsnNode(ILOAD, 0));
                    replacement.add(new IntInsnNode(BIPUSH, 'Z'));
                    replacement.add(new JumpInsnNode(IF_ICMPGT, next));
                    replacement.add(new InsnNode(ICONST_1));
                    replacement.add(new InsnNode(IRETURN));
                    replacement.add(next);
                }
            }
        }

        // Remove all nodes preceding vanillaAnchor (all verified prefix CIR instructions, dead labels, frames).
        AbstractInsnNode cursor = method.instructions.getFirst();
        while (cursor != null && cursor != vanillaAnchor) {
            AbstractInsnNode next = cursor.getNext();
            method.instructions.remove(cursor);
            cursor = next;
        }
        method.instructions.insertBefore(vanillaAnchor, replacement);
        stripFrames(method);
        if (method.localVariables != null) {
            method.localVariables.clear();
        }
        method.maxStack = Math.max(method.maxStack, 2);
    }

    public static boolean patchOuterWrappedRenderType(ClassNode target) {
        if (target == null || !OUTER_WRAPPED_INT.equals(target.name) || target.methods == null
                || !EmfEtfCacheCompat.isEtfAllocFixEnabled()) {
            return false;
        }
        MethodNode method = findMethod(target, "wrapExactlyOnce", WRAP_EXACTLY_ONCE_DESC);
        if (method == null || !isOriginalWrapExactlyOnce(method)) {
            return false;
        }
        InsnList out = method.instructions;
        out.clear();
        if (method.localVariables != null) {
            method.localVariables.clear();
        }
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new VarInsnNode(ALOAD, 1));
        out.add(new VarInsnNode(ALOAD, 2));
        out.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INT, "wrapOuterCached",
                "(Ljava/lang/String;" + RENDER_TYPE_DESC + RENDER_STATE_SHARD_DESC + ")Ljava/lang/Object;", false));
        out.add(new TypeInsnNode(CHECKCAST, OUTER_WRAPPED_INT));
        out.add(new InsnNode(ARETURN));
        method.maxStack = 3;
        method.maxLocals = 3;
        return true;
    }

    private static void emitCaptureField(
            InsnList out, String srcName, String srcDesc, String dstName, String dstDesc) {
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new FieldInsnNode(GETSTATIC, EMF_ANIM_CONTEXT_INT, srcName, srcDesc));
        out.add(new FieldInsnNode(PUTFIELD, SAVED_ITER_INT, dstName, dstDesc));
    }

    private static void emitRestoreField(
            InsnList out, String srcName, String srcDesc, String castInt, String dstName, String dstDesc) {
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new FieldInsnNode(GETFIELD, SAVED_ITER_INT, srcName, srcDesc));
        if (castInt != null) {
            out.add(new TypeInsnNode(CHECKCAST, castInt));
        }
        out.add(new FieldInsnNode(PUTSTATIC, EMF_ANIM_CONTEXT_INT, dstName, dstDesc));
    }

    private static boolean isOriginalEmfBlockEntityTypeString(MethodNode method) {
        if (!"emf$getTypeString".equals(method.name) || !"()Ljava/lang/String;".equals(method.desc)
                || !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();
        if (code.length != 4) {
            return false;
        }
        for (String owner : new String[]{BLOCK_ENTITY_INT, EMF_MIXIN_BLOCK_ENTITY.replace('.', '/')}) {
            if (body.matches(0, List.of(
                    variable(ALOAD, 0),
                    member(INVOKEVIRTUAL, owner, "m_58903_", "()" + BLOCK_ENTITY_TYPE_DESC),
                    member(INVOKEVIRTUAL, "java/lang/Object", "toString", "()Ljava/lang/String;"),
                    opcode(ARETURN)))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOriginalGetIterationContext(MethodNode method) {
        if (!"getIterationContext".equals(method.name)
                || !("()" + EMF_ITERATION_CONTEXT_DESC).equals(method.desc)
                || (method.access & ACC_STATIC) == 0
                || !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        return body.code().length == 16
                && body.matches(0, List.of(
                node -> node instanceof TypeInsnNode t && t.getOpcode() == NEW
                        && EMF_ITERATION_CONTEXT_INT.equals(t.desc),
                opcode(DUP),
                member(INVOKESTATIC, EMF_MANAGER_INT, "getInstance", "()" + EMF_MANAGER_DESC),
                member(GETFIELD, EMF_MANAGER_INT, "entityRenderCount", "J"),
                member(GETSTATIC, EMF_ANIM_CONTEXT_INT, "IEMFEntity", EMF_ENTITY_DESC),
                member(GETSTATIC, EMF_ANIM_CONTEXT_INT, "layerFactory", FUNCTION_DESC),
                member(GETSTATIC, EMF_ANIM_CONTEXT_INT, "lodFrameSkipping", BOOLEAN_DESC),
                member(GETSTATIC, EMF_ANIM_CONTEXT_INT, "shadowSize", "F"),
                member(GETSTATIC, EMF_ANIM_CONTEXT_INT, "shadowOpacity", "F"),
                member(GETSTATIC, EMF_ANIM_CONTEXT_INT, "leashX", "F"),
                member(GETSTATIC, EMF_ANIM_CONTEXT_INT, "leashY", "F"),
                member(GETSTATIC, EMF_ANIM_CONTEXT_INT, "leashZ", "F"),
                member(GETSTATIC, EMF_ANIM_CONTEXT_INT, "shadowX", "F"),
                member(GETSTATIC, EMF_ANIM_CONTEXT_INT, "shadowZ", "F"),
                member(INVOKESPECIAL, EMF_ITERATION_CONTEXT_INT, "<init>", ITER_CTOR_DESC),
                opcode(ARETURN)));
    }

    private static boolean isOriginalSetIterationContext(MethodNode method) {
        if (!"setIterationContext".equals(method.name)
                || !("(" + EMF_ITERATION_CONTEXT_DESC + ")V").equals(method.desc)
                || (method.access & ACC_STATIC) == 0
                || !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        return body.code().length == 35
                && body.matches(0, List.of(
                member(INVOKESTATIC, EMF_MANAGER_INT, "getInstance", "()" + EMF_MANAGER_DESC),
                variable(ALOAD, 0),
                member(GETFIELD, EMF_ITERATION_CONTEXT_INT, "entityRenderCount", "J"),
                member(PUTFIELD, EMF_MANAGER_INT, "entityRenderCount", "J"),
                variable(ALOAD, 0),
                member(GETFIELD, EMF_ITERATION_CONTEXT_INT, "IEMFEntity", EMF_ENTITY_DESC),
                member(PUTSTATIC, EMF_ANIM_CONTEXT_INT, "IEMFEntity", EMF_ENTITY_DESC),
                variable(ALOAD, 0),
                member(GETFIELD, EMF_ITERATION_CONTEXT_INT, "layerFactory", FUNCTION_DESC),
                member(PUTSTATIC, EMF_ANIM_CONTEXT_INT, "layerFactory", FUNCTION_DESC),
                variable(ALOAD, 0),
                member(GETFIELD, EMF_ITERATION_CONTEXT_INT, "lodFrameSkipping", BOOLEAN_DESC),
                member(PUTSTATIC, EMF_ANIM_CONTEXT_INT, "lodFrameSkipping", BOOLEAN_DESC),
                variable(ALOAD, 0),
                member(GETFIELD, EMF_ITERATION_CONTEXT_INT, "shadowSize", "F"),
                member(PUTSTATIC, EMF_ANIM_CONTEXT_INT, "shadowSize", "F"),
                variable(ALOAD, 0),
                member(GETFIELD, EMF_ITERATION_CONTEXT_INT, "shadowOpacity", "F"),
                member(PUTSTATIC, EMF_ANIM_CONTEXT_INT, "shadowOpacity", "F"),
                variable(ALOAD, 0),
                member(GETFIELD, EMF_ITERATION_CONTEXT_INT, "leashX", "F"),
                member(PUTSTATIC, EMF_ANIM_CONTEXT_INT, "leashX", "F"),
                variable(ALOAD, 0),
                member(GETFIELD, EMF_ITERATION_CONTEXT_INT, "leashY", "F"),
                member(PUTSTATIC, EMF_ANIM_CONTEXT_INT, "leashY", "F"),
                variable(ALOAD, 0),
                member(GETFIELD, EMF_ITERATION_CONTEXT_INT, "leashZ", "F"),
                member(PUTSTATIC, EMF_ANIM_CONTEXT_INT, "leashZ", "F"),
                variable(ALOAD, 0),
                member(GETFIELD, EMF_ITERATION_CONTEXT_INT, "shadowX", "F"),
                member(PUTSTATIC, EMF_ANIM_CONTEXT_INT, "shadowX", "F"),
                variable(ALOAD, 0),
                member(GETFIELD, EMF_ITERATION_CONTEXT_INT, "shadowZ", "F"),
                member(PUTSTATIC, EMF_ANIM_CONTEXT_INT, "shadowZ", "F"),
                opcode(RETURN)));
    }

    private static String extractHeldIterationFieldFromGrab(MethodNode method, String ownerInt) {
        if (!EMF_LIVING_HANDLER_DESC.equals(method.desc) || !method.tryCatchBlocks.isEmpty()) {
            return null;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();
        if (code.length != 4
                || !body.matches(0, List.of(
                variable(ALOAD, 0),
                member(INVOKESTATIC, EMF_ANIM_CONTEXT_INT, "getIterationContext", "()" + EMF_ITERATION_CONTEXT_DESC)))
                || !(code[2] instanceof FieldInsnNode put)
                || put.getOpcode() != PUTFIELD
                || !ownerInt.equals(put.owner)
                || !EMF_ITERATION_CONTEXT_DESC.equals(put.desc)
                || code[3].getOpcode() != RETURN) {
            return null;
        }
        return put.name;
    }

    private static String extractHeldIterationFieldFromFeatureLoop(MethodNode method, String ownerInt) {
        if (!EMF_LIVING_HANDLER_DESC.equals(method.desc) || !method.tryCatchBlocks.isEmpty()) {
            return null;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();
        if (code.length != 11
                || !body.matches(0, List.of(
                member(INVOKESTATIC, EMF_MANAGER_INT, "getInstance", "()" + EMF_MANAGER_DESC),
                member(GETFIELD, EMF_MANAGER_INT, "entityRenderCount", "J"),
                variable(ALOAD, 0)))
                || !(code[3] instanceof FieldInsnNode get1)
                || get1.getOpcode() != GETFIELD
                || !ownerInt.equals(get1.owner)
                || !EMF_ITERATION_CONTEXT_DESC.equals(get1.desc)
                || !body.matches(4, List.of(
                member(INVOKEVIRTUAL, EMF_ITERATION_CONTEXT_INT, "entityRenderCount", "()J"),
                opcode(LCMP),
                opcode(IFEQ)))
                || !body.jumpsTo(6, 10)
                || !body.matches(7, List.of(variable(ALOAD, 0)))
                || !(code[8] instanceof FieldInsnNode get2)
                || get2.getOpcode() != GETFIELD
                || !ownerInt.equals(get2.owner)
                || !get1.name.equals(get2.name)
                || !EMF_ITERATION_CONTEXT_DESC.equals(get2.desc)
                || !body.matches(9, List.of(
                member(INVOKESTATIC, EMF_ANIM_CONTEXT_INT, "setIterationContext",
                        "(" + EMF_ITERATION_CONTEXT_DESC + ")V")))
                || code[10].getOpcode() != RETURN) {
            return null;
        }
        return get1.name;
    }

    private static boolean isOriginalFtbIgnoreErrors(MethodNode method) {
        BytecodeInstructions body = BytecodeInstructions.of(method);
        return body.code().length == 7
                && body.matches(0, List.of(
                member(GETSTATIC, FTB_STRING_UTILS_INT, "ignoreResourceLocationErrors", "Z"),
                opcode(IFEQ)))
                && body.jumpsTo(1, 6)
                && body.matches(2, List.of(
                variable(ALOAD, 1),
                opcode(ICONST_1),
                member(INVOKESTATIC, "java/lang/Boolean", "valueOf", "(Z)Ljava/lang/Boolean;"),
                member(INVOKEVIRTUAL, CIR_INT, "setReturnValue", "(Ljava/lang/Object;)V")))
                && body.code()[6].getOpcode() == RETURN;
    }

    private static boolean isOriginalIrisBlockDummy(MethodNode method) {
        BytecodeInstructions body = BytecodeInstructions.of(method);
        return body.code().length == 9
                && body.matches(0, List.of(
                variable(ALOAD, 0),
                node -> node instanceof LdcInsnNode ldc && "DUMMY".equals(ldc.cst),
                member(INVOKEVIRTUAL, "java/lang/String", "equals", "(Ljava/lang/Object;)Z"),
                opcode(IFEQ)))
                && body.jumpsTo(3, 8)
                && body.matches(4, List.of(
                variable(ALOAD, 1),
                opcode(ICONST_0),
                member(INVOKESTATIC, "java/lang/Boolean", "valueOf", "(Z)Ljava/lang/Boolean;"),
                member(INVOKEVIRTUAL, CIR_INT, "setReturnValue", "(Ljava/lang/Object;)V")))
                && body.code()[8].getOpcode() == RETURN;
    }

    private static boolean isOriginalIrisAllowUppercase(MethodNode method) {
        BytecodeInstructions body = BytecodeInstructions.of(method);
        return body.code().length == 11
                && body.matches(0, List.of(
                variable(ILOAD, 0),
                bipush('A'),
                opcode(IF_ICMPLT)))
                && body.jumpsTo(2, 10)
                && body.matches(3, List.of(
                variable(ILOAD, 0),
                bipush('Z'),
                opcode(IF_ICMPGT)))
                && body.jumpsTo(5, 10)
                && body.matches(6, List.of(
                variable(ALOAD, 1),
                opcode(ICONST_1),
                member(INVOKESTATIC, "java/lang/Boolean", "valueOf", "(Z)Ljava/lang/Boolean;"),
                member(INVOKEVIRTUAL, CIR_INT, "setReturnValue", "(Ljava/lang/Object;)V")))
                && body.code()[10].getOpcode() == RETURN;
    }

    private static boolean isOriginalRes1(MethodNode method) {
        if (!"res".equals(method.name) || !("(Ljava/lang/String;)" + RESOURCE_LOCATION_DESC).equals(method.desc)
                || !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        return body.code().length == 5
                && body.matches(0, List.of(
                node -> node instanceof TypeInsnNode t && t.getOpcode() == NEW && RESOURCE_LOCATION_INT.equals(t.desc),
                opcode(DUP),
                variable(ALOAD, 0),
                member(INVOKESPECIAL, RESOURCE_LOCATION_INT, "<init>", "(Ljava/lang/String;)V"),
                opcode(ARETURN)));
    }

    private static boolean isOriginalRes2(MethodNode method) {
        if (!"res".equals(method.name)
                || !("(Ljava/lang/String;Ljava/lang/String;)" + RESOURCE_LOCATION_DESC).equals(method.desc)
                || !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        return body.code().length == 6
                && body.matches(0, List.of(
                node -> node instanceof TypeInsnNode t && t.getOpcode() == NEW && RESOURCE_LOCATION_INT.equals(t.desc),
                opcode(DUP),
                variable(ALOAD, 0),
                variable(ALOAD, 1),
                member(INVOKESPECIAL, RESOURCE_LOCATION_INT, "<init>", "(Ljava/lang/String;Ljava/lang/String;)V"),
                opcode(ARETURN)));
    }

    private static boolean isOriginalBeTranslationKey(MethodNode method) {
        if (!"getBlockEntityTypeToTranslationKey".equals(method.name)
                || !("(" + BLOCK_ENTITY_TYPE_DESC + ")Ljava/lang/String;").equals(method.desc)
                || !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        return body.code().length == 13
                && body.matches(0, List.of(
                variable(ALOAD, 0),
                member(INVOKESTATIC, BLOCK_ENTITY_TYPE_INT, "m_58954_",
                        "(" + BLOCK_ENTITY_TYPE_DESC + ")" + RESOURCE_LOCATION_DESC),
                variable(ASTORE, 1),
                variable(ALOAD, 1),
                opcode(IFNONNULL)))
                && body.jumpsTo(4, 7)
                && body.matches(5, List.of(opcode(ACONST_NULL), opcode(ARETURN)))
                && body.matches(7, List.of(
                variable(ALOAD, 1),
                member(INVOKEVIRTUAL, RESOURCE_LOCATION_INT, "m_135827_", "()Ljava/lang/String;"),
                variable(ALOAD, 1),
                member(INVOKEVIRTUAL, RESOURCE_LOCATION_INT, "m_135815_", "()Ljava/lang/String;"),
                node -> node instanceof InvokeDynamicInsnNode indy
                        && "java/lang/invoke/StringConcatFactory".equals(indy.bsm.getOwner())
                        && "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;".equals(indy.desc)
                        && indy.bsmArgs != null && indy.bsmArgs.length == 1
                        && "block.\u0001.\u0001".equals(indy.bsmArgs[0]),
                opcode(ARETURN)));
    }

    /**
     * Verifies that ETF's {@code etf$illegalPathOverride(String, CallbackInfoReturnable)} strictly
     * checks {@code !cir.getReturnValue()} before any side effects and jumps directly to {@code RETURN}
     * when the return value is {@code true}.
     */
    private static boolean isNoOpOnTrueReturnHandler(MethodNode method) {
        if (!STRING_CIR_HANDLER_DESC.equals(method.desc) || !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();
        if (code.length < 15 || code[code.length - 1].getOpcode() != RETURN) {
            return false;
        }
        int returnIdx = code.length - 1;
        for (int i = 0; i + 4 < code.length; i++) {
            AbstractInsnNode insn = code[i];
            int op = insn.getOpcode();
            if (op == PUTFIELD || op == PUTSTATIC) {
                return false;
            }
            if (body.matches(i, List.of(
                    variable(ALOAD, 1),
                    member(INVOKEVIRTUAL, CIR_INT, "getReturnValue", "()Ljava/lang/Object;"),
                    node -> node instanceof TypeInsnNode t && t.getOpcode() == CHECKCAST
                            && "java/lang/Boolean".equals(t.desc),
                    member(INVOKEVIRTUAL, "java/lang/Boolean", "booleanValue", "()Z"),
                    opcode(IFNE)))
                    && body.jumpsTo(i + 4, returnIdx)) {
                for (int j = 0; j < i; j++) {
                    if (code[j] instanceof MethodInsnNode call) {
                        boolean allowed = ("traben/entity_texture_features/ETF".equals(call.owner)
                                && "config".equals(call.name))
                                || ("traben/tconfig/TConfigHandler".equals(call.owner)
                                && "getConfig".equals(call.name));
                        if (!allowed) {
                            return false;
                        }
                    }
                }
                return true;
            }
        }
        return false;
    }

    private static boolean isOriginalWrapExactlyOnce(MethodNode method) {
        if (!"wrapExactlyOnce".equals(method.name) || !WRAP_EXACTLY_ONCE_DESC.equals(method.desc)
                || !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        return body.code().length == 14
                && body.matches(0, List.of(
                variable(ALOAD, 1),
                node -> node instanceof TypeInsnNode t && t.getOpcode() == INSTANCEOF && OUTER_WRAPPED_INT.equals(t.desc),
                opcode(IFEQ)))
                && body.jumpsTo(2, 7)
                && body.matches(3, List.of(
                variable(ALOAD, 1),
                node -> node instanceof TypeInsnNode t && t.getOpcode() == CHECKCAST && OUTER_WRAPPED_INT.equals(t.desc),
                member(INVOKEVIRTUAL, OUTER_WRAPPED_INT, "unwrap", "()" + RENDER_TYPE_DESC),
                variable(ASTORE, 1)))
                && body.matches(7, List.of(
                node -> node instanceof TypeInsnNode t && t.getOpcode() == NEW && OUTER_WRAPPED_INT.equals(t.desc),
                opcode(DUP),
                variable(ALOAD, 0),
                variable(ALOAD, 1),
                variable(ALOAD, 2),
                member(INVOKESPECIAL, OUTER_WRAPPED_INT, "<init>",
                        "(Ljava/lang/String;" + RENDER_TYPE_DESC + RENDER_STATE_SHARD_DESC + ")V"),
                opcode(ARETURN)));
    }

    private static boolean isAllowedCirHeadCall(MethodInsnNode call) {
        if (call.getOpcode() == INVOKESPECIAL && CIR_INT.equals(call.owner)
                && "<init>".equals(call.name) && "(Ljava/lang/String;Z)V".equals(call.desc)) {
            return true;
        }
        return isAllowedCirStateCall(call);
    }

    private static boolean isAllowedCirReturnCall(MethodInsnNode call) {
        if (call.getOpcode() == INVOKESPECIAL && CIR_INT.equals(call.owner)
                && "<init>".equals(call.name) && "(Ljava/lang/String;ZZ)V".equals(call.desc)) {
            return true;
        }
        return isAllowedCirStateCall(call);
    }

    private static boolean isAllowedCirStateCall(MethodInsnNode call) {
        if (call.getOpcode() == INVOKEVIRTUAL && (CIR_INT.equals(call.owner) || CI_INT.equals(call.owner))
                && "isCancelled".equals(call.name) && "()Z".equals(call.desc)) {
            return true;
        }
        return call.getOpcode() == INVOKEVIRTUAL && CIR_INT.equals(call.owner)
                && "getReturnValueZ".equals(call.name) && "()Z".equals(call.desc);
    }

    private static java.util.function.Predicate<AbstractInsnNode> bipush(int operand) {
        return node -> node instanceof IntInsnNode i && i.getOpcode() == BIPUSH && i.operand == operand;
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

    private static boolean hasField(ClassNode node, String name, String desc) {
        if (node.fields == null) {
            return false;
        }
        for (FieldNode f : node.fields) {
            if (name.equals(f.name) && desc.equals(f.desc)) {
                return true;
            }
        }
        return false;
    }

    private static MethodNode findMethod(ClassNode node, String name, String desc) {
        if (node.methods == null) {
            return null;
        }
        for (MethodNode method : node.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }
}
