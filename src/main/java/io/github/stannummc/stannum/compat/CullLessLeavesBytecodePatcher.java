package io.github.stannummc.stannum.compat;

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
 * Post-apply ASM patcher for {@code CullLessLeavesSliceMixin} on {@code dev.isxander.culllessleaves.CullLessLeaves}.
 *
 * Replaces Mixin's cancellable {@code CallbackInfoReturnable<Boolean>} HEAD injection on
 * {@code shouldCullSide(BlockGetter, BlockPos, Direction)} with a direct unboxed {@code int} tri-state
 * call ({@code 0 = false}, {@code 1 = true}, {@code -1 = fallback}), eliminating both
 * {@code CallbackInfoReturnable} allocation and per-face {@code System.nanoTime()} syscalls.
 */
public final class CullLessLeavesBytecodePatcher {
    public static final String PROPERTY = "stannum.cullLessLeavesDirect";
    private static final String OWNER = "dev/isxander/culllessleaves/CullLessLeaves";
    private static final String SHOULD_CULL_DESC =
            "(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z";
    private static final String TRY_FAST_NAME = "stannum$tryFastShouldCullSide";
    private static final String TRY_FAST_DESC =
            "(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)I";
    private static final String MIXIN = "io.github.stannummc.stannum.mixin.culllessleaves.CullLessLeavesSliceMixin";

    private CullLessLeavesBytecodePatcher() {}

    public static boolean isEnabled() {
        return Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));
    }

    public static boolean patch(ClassNode target) {
        if (!isEnabled() || target == null || !OWNER.equals(target.name) || target.methods == null) {
            return false;
        }
        try {
            MethodNode tryFast = MixinPrimitiveHeadCallback.findMethod(target, TRY_FAST_NAME, TRY_FAST_DESC);
            if (tryFast == null || (tryFast.access & Opcodes.ACC_STATIC) == 0) {
                return false;
            }
            MethodNode shouldCull = MixinPrimitiveHeadCallback.findMethod(target, "shouldCullSide", SHOULD_CULL_DESC);
            if (shouldCull == null || (shouldCull.access & Opcodes.ACC_STATIC) == 0) {
                return false;
            }
            var callback = MixinPrimitiveHeadCallback.findUnique(target, shouldCull, (call, handler) ->
                    MixinHeadCallback.belongsTo(handler, MIXIN, call.name.endsWith("$stannum$sampleLeafLine")));
            if (callback == null) {
                return false;
            }

            InsnList replacement = new InsnList();
            LabelNode miss = new LabelNode();
            replacement.add(new VarInsnNode(Opcodes.ALOAD, 0));
            replacement.add(new VarInsnNode(Opcodes.ALOAD, 1));
            replacement.add(new VarInsnNode(Opcodes.ALOAD, 2));
            replacement.add(new MethodInsnNode(Opcodes.INVOKESTATIC, OWNER, TRY_FAST_NAME, TRY_FAST_DESC, false));
            replacement.add(new InsnNode(Opcodes.DUP));
            replacement.add(new JumpInsnNode(Opcodes.IFLT, miss));
            replacement.add(new InsnNode(Opcodes.IRETURN));
            replacement.add(miss);
            replacement.add(new InsnNode(Opcodes.POP));

            callback.replace(shouldCull, replacement);
            shouldCull.maxStack = Math.max(shouldCull.maxStack, 3);
            return true;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("CullLessLeavesBytecodePatcher", OWNER, failure);
            return false;
        }
    }
}
