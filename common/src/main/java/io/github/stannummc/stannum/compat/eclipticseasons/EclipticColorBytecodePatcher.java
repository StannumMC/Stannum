package io.github.stannummc.stannum.compat.eclipticseasons;

import io.github.stannummc.stannum.compat.MixinHeadCallback;
import io.github.stannummc.stannum.compat.MixinPrimitiveHeadCallback;
import io.github.stannummc.stannum.compat.OptimizationWarnings;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Post-apply ASM patcher for {@code EclipticSeasonsColorMixin} on {@code BiomeColorsHandler} (0.10.x and 0.15.x).
 *
 * Replaces all cancellable {@code CallbackInfoReturnable<Integer>} HEAD injections with direct unboxed
 * primitive {@code int} returns, eliminating {@code CallbackInfoReturnable} and {@code Integer.valueOf}
 * allocations on chunk-meshing workers while keeping identical fallback semantics when seasonal colors are active.
 */
public final class EclipticColorBytecodePatcher {
    public static final String PROPERTY = "stannum.eclipticFastColorsDirect";

    private static final String OWNER = "com/teamtea/eclipticseasons/client/color/season/BiomeColorsHandler";
    private static final String MIXIN = "io.github.stannummc.stannum.mixin.eclipticseasons.EclipticSeasonsColorMixin";
    private static final String COMPAT = "io/github/stannummc/stannum/compat/eclipticseasons/EclipticSeasonsCompat";
    private static final String FOLIAGE_COLOR = "net/minecraft/world/level/FoliageColor";
    private static final String BIOME = "net/minecraft/world/level/biome/Biome";

    private static final String LEAF_BLOCK_COLOR_DESC =
            "(Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/world/level/BlockAndTintGetter;"
                    + "Lnet/minecraft/core/BlockPos;I)I";
    private static final String GET_LEAVES_COLOR_DESC =
            "(I[Lcom/teamtea/eclipticseasons/api/constant/solar/color/leaves/LeaveColor;"
                    + "Lnet/minecraft/core/BlockPos;)I";
    private static final String FIX_COLOR_DESC =
            "([Lcom/teamtea/eclipticseasons/api/constant/solar/color/leaves/LeaveColor;"
                    + "Lnet/minecraft/core/BlockPos;"
                    + "Lcom/teamtea/eclipticseasons/api/constant/solar/SolarTerm;I)I";
    private static final String TRY_FIX_COLOR_NAME = "stannum$tryFastFixBirchColor";
    private static final String TRY_FIX_COLOR_DESC =
            "([Lcom/teamtea/eclipticseasons/api/constant/solar/color/leaves/LeaveColor;"
                    + "Lnet/minecraft/core/BlockPos;"
                    + "Lcom/teamtea/eclipticseasons/api/constant/solar/SolarTerm;I)J";
    private static final String RESOLVER_LAMBDA_DESC = "(Lnet/minecraft/world/level/biome/Biome;DD)I";

    private EclipticColorBytecodePatcher() {}

    public static boolean isEnabled() {
        return Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));
    }

    /**
     * Patches every matching {@code EclipticSeasonsColorMixin} HEAD callback on {@code BiomeColorsHandler}.
     *
     * @return number of methods rewritten (up to 6 on 0.10.x, up to 7 on 0.15.x)
     */
    public static int patch(ClassNode target) {
        if (!isEnabled() || target == null || !OWNER.equals(target.name) || target.methods == null) {
            return 0;
        }
        int patched = 0;
        patched += safePatch("getSpruceColor", () ->
                patchFoliageLeafMethod(target, "getSpruceColor", "$stannum$fastSpruceColor", "m_46106_"));
        patched += safePatch("getBirchColor", () ->
                patchFoliageLeafMethod(target, "getBirchColor", "$stannum$fastBirchColor", "m_46112_"));
        patched += safePatch("getMangroveColor", () ->
                patchFoliageLeafMethod(target, "getMangroveColor", "$stannum$fastMangroveColor", "m_220346_"));
        patched += safePatch("getLeavesColor", () -> patchGetLeavesColor(target));
        patched += safePatch("fixColor", () -> patchFixColor(target));
        patched += safePatch("lambda$static$0", () -> patchGrassResolver(target));
        patched += safePatch("lambda$static$1", () -> patchFoliageResolver(target));
        return patched;
    }

    private static int safePatch(String methodName, java.util.function.BooleanSupplier step) {
        try {
            return step.getAsBoolean() ? 1 : 0;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("EclipticColorBytecodePatcher", OWNER + "." + methodName, failure);
            return 0;
        }
    }

    private static boolean patchFoliageLeafMethod(ClassNode target, String targetMethod,
                                                  String handlerSuffix, String foliageColorMethod) {
        MethodNode method = MixinPrimitiveHeadCallback.findMethod(target, targetMethod, LEAF_BLOCK_COLOR_DESC);
        if (method == null || (method.access & Opcodes.ACC_STATIC) == 0) {
            return false;
        }
        var callback = MixinPrimitiveHeadCallback.findUnique(target, method, (call, handler) ->
                MixinHeadCallback.belongsTo(handler, MIXIN, call.name.endsWith(handlerSuffix)));
        if (callback == null) {
            return false;
        }
        InsnList replacement = new InsnList();
        replacement.add(new MethodInsnNode(Opcodes.INVOKESTATIC, COMPAT,
                "shouldBypassLeavesSeasonalColor", "()Z", false));
        replacement.add(new JumpInsnNode(Opcodes.IFEQ, callback.resume()));
        replacement.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FOLIAGE_COLOR, foliageColorMethod, "()I", false));
        replacement.add(new InsnNode(Opcodes.IRETURN));
        callback.replace(method, replacement);
        method.maxStack = Math.max(method.maxStack, 2);
        return true;
    }

    private static boolean patchGetLeavesColor(ClassNode target) {
        MethodNode method = MixinPrimitiveHeadCallback.findMethod(target, "getLeavesColor", GET_LEAVES_COLOR_DESC);
        if (method == null || (method.access & Opcodes.ACC_STATIC) == 0) {
            return false;
        }
        var callback = MixinPrimitiveHeadCallback.findUnique(target, method, (call, handler) ->
                MixinHeadCallback.belongsTo(handler, MIXIN, call.name.endsWith("$stannum$fastLeavesColor")));
        if (callback == null) {
            return false;
        }
        InsnList replacement = new InsnList();
        replacement.add(new MethodInsnNode(Opcodes.INVOKESTATIC, COMPAT,
                "shouldBypassLeavesSeasonalColor", "()Z", false));
        replacement.add(new JumpInsnNode(Opcodes.IFEQ, callback.resume()));
        replacement.add(new VarInsnNode(Opcodes.ILOAD, 0));
        replacement.add(new InsnNode(Opcodes.IRETURN));
        callback.replace(method, replacement);
        method.maxStack = Math.max(method.maxStack, 2);
        return true;
    }

    private static boolean patchFixColor(ClassNode target) {
        MethodNode helper = MixinPrimitiveHeadCallback.findMethod(target, TRY_FIX_COLOR_NAME, TRY_FIX_COLOR_DESC);
        if (helper == null || (helper.access & Opcodes.ACC_STATIC) == 0) {
            return false;
        }
        MethodNode method = MixinPrimitiveHeadCallback.findMethod(target, "fixColor", FIX_COLOR_DESC);
        if (method == null || (method.access & Opcodes.ACC_STATIC) == 0) {
            return false;
        }
        var callback = MixinPrimitiveHeadCallback.findUnique(target, method, (call, handler) ->
                MixinHeadCallback.belongsTo(handler, MIXIN, call.name.endsWith("$stannum$fastFixBirchColor")));
        if (callback == null) {
            return false;
        }
        InsnList replacement = new InsnList();
        LabelNode miss = new LabelNode();
        replacement.add(new VarInsnNode(Opcodes.ALOAD, 0));
        replacement.add(new VarInsnNode(Opcodes.ALOAD, 1));
        replacement.add(new VarInsnNode(Opcodes.ALOAD, 2));
        replacement.add(new VarInsnNode(Opcodes.ILOAD, 3));
        replacement.add(new MethodInsnNode(Opcodes.INVOKESTATIC, OWNER, TRY_FIX_COLOR_NAME, TRY_FIX_COLOR_DESC, false));
        replacement.add(new InsnNode(Opcodes.DUP2));
        replacement.add(new InsnNode(Opcodes.LCONST_0));
        replacement.add(new InsnNode(Opcodes.LCMP));
        replacement.add(new JumpInsnNode(Opcodes.IFLT, miss));
        replacement.add(new InsnNode(Opcodes.L2I));
        replacement.add(new InsnNode(Opcodes.IRETURN));
        replacement.add(miss);
        replacement.add(new InsnNode(Opcodes.POP2));
        callback.replace(method, replacement);
        method.maxStack = Math.max(method.maxStack, 6);
        return true;
    }

    private static boolean patchGrassResolver(ClassNode target) {
        MethodNode method = MixinPrimitiveHeadCallback.findMethod(target, "lambda$static$0", RESOLVER_LAMBDA_DESC);
        if (method == null || (method.access & Opcodes.ACC_STATIC) == 0) {
            return false;
        }
        var callback = MixinPrimitiveHeadCallback.findUnique(target, method, (call, handler) ->
                MixinHeadCallback.belongsTo(handler, MIXIN, call.name.endsWith("$stannum$fastGrassResolver")));
        if (callback == null) {
            return false;
        }
        InsnList replacement = new InsnList();
        replacement.add(new VarInsnNode(Opcodes.ALOAD, 0));
        replacement.add(new JumpInsnNode(Opcodes.IFNULL, callback.resume()));
        replacement.add(new MethodInsnNode(Opcodes.INVOKESTATIC, COMPAT,
                "shouldBypassSeasonalColor", "()Z", false));
        replacement.add(new JumpInsnNode(Opcodes.IFEQ, callback.resume()));
        replacement.add(new VarInsnNode(Opcodes.ALOAD, 0));
        replacement.add(new VarInsnNode(Opcodes.DLOAD, 1));
        replacement.add(new VarInsnNode(Opcodes.DLOAD, 3));
        replacement.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, BIOME, "m_47464_", "(DD)I", false));
        replacement.add(new InsnNode(Opcodes.IRETURN));
        callback.replace(method, replacement);
        method.maxStack = Math.max(method.maxStack, 5);
        return true;
    }

    private static boolean patchFoliageResolver(ClassNode target) {
        MethodNode method = MixinPrimitiveHeadCallback.findMethod(target, "lambda$static$1", RESOLVER_LAMBDA_DESC);
        if (method == null || (method.access & Opcodes.ACC_STATIC) == 0) {
            return false;
        }
        var callback = MixinPrimitiveHeadCallback.findUnique(target, method, (call, handler) ->
                MixinHeadCallback.belongsTo(handler, MIXIN, call.name.endsWith("$stannum$fastFoliageResolver")));
        if (callback == null) {
            return false;
        }
        InsnList replacement = new InsnList();
        replacement.add(new VarInsnNode(Opcodes.ALOAD, 0));
        replacement.add(new JumpInsnNode(Opcodes.IFNULL, callback.resume()));
        replacement.add(new MethodInsnNode(Opcodes.INVOKESTATIC, COMPAT,
                "shouldBypassSeasonalColor", "()Z", false));
        replacement.add(new JumpInsnNode(Opcodes.IFEQ, callback.resume()));
        replacement.add(new VarInsnNode(Opcodes.ALOAD, 0));
        replacement.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, BIOME, "m_47542_", "()I", false));
        replacement.add(new InsnNode(Opcodes.IRETURN));
        callback.replace(method, replacement);
        method.maxStack = Math.max(method.maxStack, 2);
        return true;
    }
}
