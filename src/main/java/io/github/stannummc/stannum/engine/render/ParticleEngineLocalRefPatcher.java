package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.ext.Extensions;
import org.spongepowered.asm.mixin.transformer.ext.IExtension;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;

import java.util.ArrayList;
import java.util.List;

import static org.objectweb.asm.Opcodes.*;

/**
 * ASM patcher eliminating MixinExtras read-only {@code LocalRefImpl} wrapper allocations and synthetic
 * {@code $mixinextras$bridge} calls inside {@code ParticleEngine.render} (notably Flerovium's
 * {@code @Redirect FastFrustumCheck(..., @Local Particle)} at line 429, which otherwise allocates
 * {@code 196–289 MiB} of {@code LocalRefImpl} objects + {@code 6.9%} Render SELF CPU per run).
 *
 * <p>Live MixinExtras 0.5.x lifecycle note: {@code LocalSugarApplicator} inserts {@code NEW LocalRefImpl}
 * and {@code ALOAD refSlot} during {@code apply()}, but defers {@code init(Object)} and {@code dispose()}
 * to {@code SugarPostProcessingExtension.postApply(ITargetClassContext)}, which runs <em>after</em>
 * {@code IMixinConfigPlugin.postApply()}. Furthermore, {@code Target.insertBefore(node, initList)} places
 * {@code init(Object)} <em>between</em> {@code ALOAD refSlot} and {@code INVOKESPECIAL bridge} (Pattern A),
 * whereas older MixinExtras versions place {@code init(Object)} before {@code ALOAD refSlot} (Pattern B).
 *
 * <p>This patcher handles BOTH Pattern A and Pattern B, and registers a standard Mixin {@link IExtension}
 * via public {@link IMixinTransformer#getExtensions()} whose {@link IExtension#export} runs strictly after
 * all {@code IExtension.postApply} passes (including {@code SugarPostProcessingExtension}) and strictly
 * before {@code MixinTransformer.writeClass(ClassNode)}.
 *
 * <p>Kill-switch: {@code -Dstannum.particleEngineZeroLocalRef=false}.
 */
public final class ParticleEngineLocalRefPatcher {
    public static final String PROPERTY = "stannum.particleEngineZeroLocalRef";
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));

    public static final String PARTICLE_ENGINE = "net.minecraft.client.particle.ParticleEngine";
    public static final String FLEROVIUM_PARTICLE_ENGINE_MIXIN =
            "com.moepus.flerovium.mixins.Particle.ParticleEngineMixin";

    private static final Logger LOGGER = LogManager.getLogger("Stannum/MixinEngine");
    private static final String PARTICLE_ENGINE_INTERNAL = PARTICLE_ENGINE.replace('.', '/');
    private static final String RENDER_NAME = "render";
    private static final String RENDER_DESC =
            "(Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;"
                    + "Lnet/minecraft/client/renderer/LightTexture;"
                    + "Lnet/minecraft/client/Camera;F"
                    + "Lnet/minecraft/client/renderer/culling/Frustum;)V";

    private static final String LOCAL_REF_IMPL_SUFFIX = "/LocalRefImpl";
    private static final String LOCAL_REF_INTERFACE_SUFFIX = "/LocalRef";

    private static final IExtension EXPORT_EXTENSION = new LocalRefExportExtension();

    private ParticleEngineLocalRefPatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        boolean matched = probe.hasMethod(PARTICLE_ENGINE, RENDER_NAME, RENDER_DESC)
                && probe.hasClass(FLEROVIUM_PARTICLE_ENGINE_MIXIN);
        if (matched && ENABLED) {
            ensureExtensionRegistered();
        }
        return matched;
    }

    /**
     * Registers {@link #EXPORT_EXTENSION} on the active SpongePowered Mixin {@link Extensions} registry
     * using public Mixin API only (no-op in offline unit tests without an active Mixin transformer).
     */
    public static void ensureExtensionRegistered() {
        if (!ENABLED || isOfflineModLauncherClasspath()) {
            return;
        }
        try {
            MixinEnvironment env = MixinEnvironment.getCurrentEnvironment();
            Object transformer = env != null ? env.getActiveTransformer() : null;
            if (!(transformer instanceof IMixinTransformer)) {
                env = MixinEnvironment.getDefaultEnvironment();
                transformer = env != null ? env.getActiveTransformer() : null;
            }
            if (!(transformer instanceof IMixinTransformer mixinTransformer)) {
                return;
            }
            if (!(mixinTransformer.getExtensions() instanceof Extensions extensions)) {
                return;
            }
            synchronized (EXPORT_EXTENSION) {
                if (!extensions.getExtensions().contains(EXPORT_EXTENSION)) {
                    extensions.add(EXPORT_EXTENSION);
                }
                List<IExtension> active = extensions.getActiveExtensions();
                if (active != null && !active.isEmpty() && !active.contains(EXPORT_EXTENSION)) {
                    extensions.select(env);
                }
            }
        } catch (Throwable ignored) {
            // Offline test environments without live Mixin runtime safely skip extension registration.
        }
    }

    /**
     * Package-visible accessor for offline verification of the {@link IExtension#export} callback path.
     */
    public static IExtension exportExtension() {
        return EXPORT_EXTENSION;
    }

    private static boolean isOfflineModLauncherClasspath() {
        try {
            Class<?> launcher = Class.forName("cpw.mods.modlauncher.Launcher", false,
                    ParticleEngineLocalRefPatcher.class.getClassLoader());
            return launcher.getField("INSTANCE").get(null) == null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Entry point called from {@code StannumMixinEngine.postApply} (and directly in unit tests).
     * Ensures the post-MixinExtras export extension is registered for live runs and also attempts
     * immediate stripping when {@code init}/{@code dispose} are already present.
     *
     * @return number of {@code LocalRefImpl} sites eliminated immediately.
     */
    public static int patch(ClassNode target) {
        if (ENABLED) {
            ensureExtensionRegistered();
        }
        return patchDirect(target);
    }

    /**
     * Eliminates all provably read-only {@code LocalRefImpl} allocations + bridge indirections
     * inside {@code ParticleEngine.render}. Idempotent and frame-preserving.
     *
     * @return number of {@code LocalRefImpl} sites eliminated.
     */
    public static int patchDirect(ClassNode target) {
        try {
            if (target == null || !PARTICLE_ENGINE_INTERNAL.equals(target.name) || !ENABLED) {
                return 0;
            }
            MethodNode render = findMethod(target, RENDER_NAME, RENDER_DESC);
            if (render == null) {
                return 0;
            }
            int stripped = 0;
            while (stripOneReadOnlyLocalRef(target, render)) {
                stripped++;
            }
            return stripped;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("ParticleEngineLocalRefPatcher", PARTICLE_ENGINE, failure);
            return 0;
        }
    }

    private static final class LocalRefExportExtension implements IExtension {
        @Override
        public boolean checkActive(MixinEnvironment environment) {
            return ENABLED;
        }

        @Override
        public void preApply(ITargetClassContext context) {}

        @Override
        public void postApply(ITargetClassContext context) {}

        @Override
        public void export(MixinEnvironment env, String name, boolean force, ClassNode classNode) {
            if (classNode != null && PARTICLE_ENGINE_INTERNAL.equals(classNode.name) && ENABLED) {
                int stripped = patchDirect(classNode);
                if (stripped > 0) {
                    LOGGER.info("ParticleEngine post-MixinExtras read-only LocalRefImpl eliminated: {}", stripped);
                } else {
                    LOGGER.debug("ParticleEngine post-MixinExtras read-only LocalRefImpl eliminated: 0");
                }
            }
        }
    }

    private static boolean stripOneReadOnlyLocalRef(ClassNode owner, MethodNode method) {
        BytecodeInstructions body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();

        for (int i = 0; i <= code.length - 4; i++) {
            if (!(code[i] instanceof TypeInsnNode newInsn)
                    || newInsn.getOpcode() != NEW
                    || !newInsn.desc.endsWith(LOCAL_REF_IMPL_SUFFIX)) {
                continue;
            }
            String implInternal = newInsn.desc;
            if (code[i + 1].getOpcode() != DUP
                    || !(code[i + 2] instanceof MethodInsnNode ctor)
                    || ctor.getOpcode() != INVOKESPECIAL
                    || !implInternal.equals(ctor.owner)
                    || !"<init>".equals(ctor.name)
                    || !"()V".equals(ctor.desc)
                    || !(code[i + 3] instanceof VarInsnNode storeRef)
                    || storeRef.getOpcode() != ASTORE) {
                continue;
            }
            int refSlot = storeRef.var;

            // Collect ALL references to refSlot across the entire method.
            List<Integer> uses = new ArrayList<>(4);
            boolean unsafe = false;
            for (int k = 0; k < code.length; k++) {
                if (k == i + 3) {
                    continue;
                }
                AbstractInsnNode n = code[k];
                if (n instanceof IincInsnNode inc && inc.var == refSlot) {
                    unsafe = true;
                    break;
                }
                if (n instanceof VarInsnNode v && v.var == refSlot) {
                    if (v.getOpcode() != ALOAD) {
                        unsafe = true;
                        break;
                    }
                    uses.add(k);
                }
            }
            if (unsafe || uses.size() != 3) {
                continue;
            }
            int firstUse = uses.get(0);
            int secondUse = uses.get(1);
            int disposeUse = uses.get(2);

            // Must be strictly ordered within a single basic block (no jumps entering/exiting between alloc & dispose).
            if (!(i + 3 < firstUse && firstUse < secondUse && secondUse < disposeUse)) {
                continue;
            }
            int nextBoundary = body.boundaries().nextSetBit(i + 1);
            if (nextBoundary >= 0 && nextBoundary <= disposeUse + 3) {
                continue;
            }

            // Determine whether this site follows:
            //   Pattern A (live MixinExtras 0.5.x):
            //     firstUse = ALOAD refSlot (pushed arg for bridge)
            //     secondUse..secondUse+2 = ALOAD refSlot; ALOAD localSlot; INVOKEVIRTUAL init(Object)V
            //     bridgeIdx = secondUse + 3
            //   Pattern B (classic / earlier MixinExtras):
            //     firstUse..firstUse+2 = ALOAD refSlot; ALOAD localSlot; INVOKEVIRTUAL init(Object)V
            //     secondUse = ALOAD refSlot (pushed arg for bridge)
            //     bridgeIdx = secondUse + 1
            int initUse;
            int callUse;
            int bridgeIdx;
            if (isInitTriple(code, secondUse, implInternal)) {
                // Pattern A: ALOAD refSlot (arg) -> ALOAD refSlot; ALOAD localSlot; init -> bridgeCall
                callUse = firstUse;
                initUse = secondUse;
                bridgeIdx = initUse + 3;
            } else if (isInitTriple(code, firstUse, implInternal)) {
                // Pattern B: ALOAD refSlot; ALOAD localSlot; init -> ALOAD refSlot (arg) -> bridgeCall
                initUse = firstUse;
                callUse = secondUse;
                bridgeIdx = callUse + 1;
            } else {
                continue;
            }

            if (bridgeIdx >= disposeUse) {
                continue;
            }
            int localSlot = ((VarInsnNode) code[initUse + 1]).var;
            if (localSlot == refSlot) {
                continue;
            }

            // Ensure localSlot is never written between callUse and disposeUse (so reading localSlot at callUse
            // is 100% equivalent to reading it at initUse + 1 and writing back unchanged at disposeUse + 3).
            if (writesLocalInRange(code, Math.min(callUse, initUse), disposeUse - 1, localSlot)) {
                continue;
            }

            // Verify bridge call at bridgeIdx: INVOKE(VIRTUAL|SPECIAL|STATIC) owner.<bridge>(..., L.../LocalRef;)R
            if (!(code[bridgeIdx] instanceof MethodInsnNode bridgeCall)
                    || !owner.name.equals(bridgeCall.owner)
                    || (bridgeCall.getOpcode() != INVOKEVIRTUAL
                    && bridgeCall.getOpcode() != INVOKESPECIAL
                    && bridgeCall.getOpcode() != INVOKESTATIC)) {
                continue;
            }
            MethodNode bridgeMethod = findMethod(owner, bridgeCall.name, bridgeCall.desc);
            if (bridgeMethod == null) {
                continue;
            }
            UnwrappedBridge unwrapped = analyzeReadOnlyBridge(owner, bridgeMethod);
            if (unwrapped == null) {
                continue;
            }

            // Verify dispose: ALOAD refSlot; INVOKEVIRTUAL <impl>.dispose()Ljava/lang/Object;; CHECKCAST <T>; ASTORE localSlot
            if (disposeUse + 3 >= code.length
                    || !(code[disposeUse + 1] instanceof MethodInsnNode disposeCall)
                    || disposeCall.getOpcode() != INVOKEVIRTUAL
                    || !implInternal.equals(disposeCall.owner)
                    || !"dispose".equals(disposeCall.name)
                    || !"()Ljava/lang/Object;".equals(disposeCall.desc)
                    || !(code[disposeUse + 2] instanceof TypeInsnNode disposeCast)
                    || disposeCast.getOpcode() != CHECKCAST
                    || !unwrapped.targetInternal.equals(disposeCast.desc)
                    || !(code[disposeUse + 3] instanceof VarInsnNode storeLocal)
                    || storeLocal.getOpcode() != ASTORE
                    || storeLocal.var != localSlot) {
                continue;
            }

            // Rewrite cleanly while preserving every StackMapTable FrameNode (single basic block, zero refSlot frames).
            for (int k = 0; k < 4; k++) {
                method.instructions.remove(code[i + k]);
            }
            for (int k = 0; k < 3; k++) {
                method.instructions.remove(code[initUse + k]);
            }
            method.instructions.set(code[callUse], new VarInsnNode(ALOAD, localSlot));
            method.instructions.set(code[bridgeIdx], new MethodInsnNode(
                    unwrapped.targetOpcode,
                    owner.name,
                    unwrapped.targetName,
                    unwrapped.targetDesc,
                    false));
            for (int k = 0; k < 4; k++) {
                method.instructions.remove(code[disposeUse + k]);
            }
            if (method.localVariables != null) {
                method.localVariables.removeIf(lv -> lv.index == refSlot);
            }
            return true;
        }
        return false;
    }

    private static boolean isInitTriple(AbstractInsnNode[] code, int idx, String implInternal) {
        return idx + 2 < code.length
                && code[idx + 1] instanceof VarInsnNode loadLocal
                && loadLocal.getOpcode() == ALOAD
                && code[idx + 2] instanceof MethodInsnNode initCall
                && initCall.getOpcode() == INVOKEVIRTUAL
                && implInternal.equals(initCall.owner)
                && "init".equals(initCall.name)
                && "(Ljava/lang/Object;)V".equals(initCall.desc);
    }

    private static boolean writesLocalInRange(AbstractInsnNode[] code, int fromInclusive, int toInclusive, int slot) {
        for (int k = fromInclusive; k <= toInclusive; k++) {
            AbstractInsnNode n = code[k];
            if (n instanceof IincInsnNode inc && inc.var == slot) {
                return true;
            }
            if (n instanceof VarInsnNode v && v.var == slot) {
                int op = v.getOpcode();
                if (op >= ISTORE && op <= ASTORE) {
                    return true;
                }
            }
        }
        return false;
    }

    private record UnwrappedBridge(int targetOpcode, String targetName, String targetDesc, String targetInternal) {}

    /**
     * Verifies {@code bridge} is a pure MixinExtras read-only {@code LocalRef} unwrapper whose ONLY
     * action is forwarding all params untouched while replacing the final {@code LocalRef} param with
     * {@code (TargetType) localRef.get()} into a real target method on {@code owner}.
     */
    private static UnwrappedBridge analyzeReadOnlyBridge(ClassNode owner, MethodNode bridge) {
        if ((bridge.access & (ACC_ABSTRACT | ACC_NATIVE)) != 0) {
            return null;
        }
        if (bridge.tryCatchBlocks != null && !bridge.tryCatchBlocks.isEmpty()) {
            return null;
        }
        boolean isStatic = (bridge.access & ACC_STATIC) != 0;
        Type[] bridgeArgs = Type.getArgumentTypes(bridge.desc);
        if (bridgeArgs.length == 0) {
            return null;
        }
        Type lastArg = bridgeArgs[bridgeArgs.length - 1];
        if (lastArg.getSort() != Type.OBJECT || !lastArg.getInternalName().endsWith(LOCAL_REF_INTERFACE_SUFFIX)) {
            return null;
        }
        Type returnType = Type.getReturnType(bridge.desc);

        BytecodeInstructions body = BytecodeInstructions.of(bridge);
        AbstractInsnNode[] code = body.code();
        int expectedLoads = (isStatic ? 0 : 1) + bridgeArgs.length;
        // Expected shape: [load this] + [load args 0..n-2] + [load lastArg] + INVOKEINTERFACE get + CHECKCAST T + INVOKE target + RETURN
        if (code.length != expectedLoads + 4) {
            return null;
        }

        int idx = 0;
        int slot = 0;
        if (!isStatic) {
            if (!(code[idx] instanceof VarInsnNode v) || v.getOpcode() != ALOAD || v.var != 0) {
                return null;
            }
            idx++;
            slot = 1;
        }
        for (int a = 0; a < bridgeArgs.length; a++) {
            int loadOp = bridgeArgs[a].getOpcode(ILOAD);
            if (!(code[idx] instanceof VarInsnNode v) || v.getOpcode() != loadOp || v.var != slot) {
                return null;
            }
            idx++;
            slot += bridgeArgs[a].getSize();
        }
        // Expect INVOKEINTERFACE <LocalRef>.get()Ljava/lang/Object;
        if (!(code[idx] instanceof MethodInsnNode getCall)
                || getCall.getOpcode() != INVOKEINTERFACE
                || !lastArg.getInternalName().equals(getCall.owner)
                || !"get".equals(getCall.name)
                || !"()Ljava/lang/Object;".equals(getCall.desc)) {
            return null;
        }
        idx++;
        // Expect CHECKCAST <targetInternal>
        if (!(code[idx] instanceof TypeInsnNode cast) || cast.getOpcode() != CHECKCAST) {
            return null;
        }
        String targetInternal = cast.desc;
        idx++;
        // Expect INVOKE(VIRTUAL|SPECIAL|STATIC) owner.<realHandler>
        if (!(code[idx] instanceof MethodInsnNode targetCall)
                || !owner.name.equals(targetCall.owner)) {
            return null;
        }
        int op = targetCall.getOpcode();
        if (isStatic ? (op != INVOKESTATIC) : (op != INVOKEVIRTUAL && op != INVOKESPECIAL)) {
            return null;
        }
        Type[] expectedTargetArgs = bridgeArgs.clone();
        expectedTargetArgs[expectedTargetArgs.length - 1] = Type.getObjectType(targetInternal);
        String expectedTargetDesc = Type.getMethodDescriptor(returnType, expectedTargetArgs);
        if (!expectedTargetDesc.equals(targetCall.desc)) {
            return null;
        }
        if (findMethod(owner, targetCall.name, targetCall.desc) == null) {
            return null;
        }
        idx++;
        // Expect matching return opcode
        int expectedRet = returnType == Type.VOID_TYPE ? RETURN : returnType.getOpcode(IRETURN);
        if (code[idx].getOpcode() != expectedRet) {
            return null;
        }
        return new UnwrappedBridge(op, targetCall.name, targetCall.desc, targetInternal);
    }

    private static MethodNode findMethod(ClassNode owner, String name, String desc) {
        if (owner.methods == null) {
            return null;
        }
        for (MethodNode m : owner.methods) {
            if (name.equals(m.name) && desc.equals(m.desc)) {
                return m;
            }
        }
        return null;
    }
}
