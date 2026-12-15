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
 * Post-apply ASM patcher for {@code BiomeColorCacheUniformMixin}.
 *
 * Replaces the cancellable {@code CallbackInfoReturnable<Integer>} HEAD injection on
 * {@code BiomeColorCache.getColor(ColorResolver, int, int, int)} with a direct unboxed {@code long}-sentinel
 * call to {@code stannum$tryFastUniformColor(ColorResolver)J}, eliminating both
 * {@code CallbackInfoReturnable} and boxed {@code Integer.valueOf} allocations on chunk-meshing workers.
 */
public final class BiomeColorCacheBytecodePatcher {
    public static final String PROPERTY = "stannum.biomeColorCacheDirect";
    private static final String OWNER = "me/jellysquid/mods/sodium/client/world/biome/BiomeColorCache";
    private static final String GET_COLOR_DESC = "(Lnet/minecraft/world/level/ColorResolver;III)I";
    private static final String TRY_FAST_NAME = "stannum$tryFastUniformColor";
    private static final String TRY_FAST_DESC = "(Lnet/minecraft/world/level/ColorResolver;)J";
    private static final String MIXIN = "io.github.stannummc.stannum.mixin.embeddium.BiomeColorCacheUniformMixin";

    private BiomeColorCacheBytecodePatcher() {}

    public static boolean isEnabled() {
        return Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));
    }

    public static boolean patch(ClassNode target) {
        if (!isEnabled() || target == null || !OWNER.equals(target.name) || target.methods == null) {
            return false;
        }
        try {
            MethodNode tryFast = MixinPrimitiveHeadCallback.findMethod(target, TRY_FAST_NAME, TRY_FAST_DESC);
            if (tryFast == null || (tryFast.access & Opcodes.ACC_STATIC) != 0) {
                return false;
            }
            MethodNode getColor = MixinPrimitiveHeadCallback.findMethod(target, "getColor", GET_COLOR_DESC);
            if (getColor == null || (getColor.access & Opcodes.ACC_STATIC) != 0) {
                return false;
            }
            var callback = MixinPrimitiveHeadCallback.findUnique(target, getColor, (call, handler) ->
                    MixinHeadCallback.belongsTo(handler, MIXIN, call.name.endsWith("$stannum$fastUniformColor")));
            if (callback == null) {
                return false;
            }

            int invokeOpcode = (tryFast.access & Opcodes.ACC_PRIVATE) != 0
                    ? Opcodes.INVOKESPECIAL
                    : Opcodes.INVOKEVIRTUAL;
            InsnList replacement = new InsnList();
            LabelNode miss = new LabelNode();
            replacement.add(new VarInsnNode(Opcodes.ALOAD, 0));
            replacement.add(new VarInsnNode(Opcodes.ALOAD, 1));
            replacement.add(new MethodInsnNode(invokeOpcode, OWNER, TRY_FAST_NAME, TRY_FAST_DESC, false));
            replacement.add(new InsnNode(Opcodes.DUP2));
            replacement.add(new InsnNode(Opcodes.LCONST_0));
            replacement.add(new InsnNode(Opcodes.LCMP));
            replacement.add(new JumpInsnNode(Opcodes.IFLT, miss));
            replacement.add(new InsnNode(Opcodes.L2I));
            replacement.add(new InsnNode(Opcodes.IRETURN));
            replacement.add(miss);
            replacement.add(new InsnNode(Opcodes.POP2));

            callback.replace(getColor, replacement);
            getColor.maxStack = Math.max(getColor.maxStack, 6);
            return true;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("BiomeColorCacheBytecodePatcher", OWNER, failure);
            return false;
        }
    }
}
