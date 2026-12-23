package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.List;
import java.util.Map;

import static io.github.stannummc.stannum.compat.ShapeCallbackBody.load;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static org.objectweb.asm.Opcodes.*;

/** Removes the private cancellable callback around the biome query used by both shaders and weather. */
public final class BiomeCornerLookupBytecodePatcher {
    private static final String OWNER = "net/minecraft/world/level/biome/BiomeManager";
    private static final String LOOKUP = "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/Holder;";
    private static final String MIXIN = "io.github.stannummc.stannum.mixin.vanilla.BiomeCornerLookupMixin";

    private BiomeCornerLookupBytecodePatcher() {}

    public static boolean patch(ClassNode target) {
        if (!OWNER.equals(target.name)) return false;
        for (MethodNode method : target.methods) {
            if (method.name.equals("m_204214_") && method.desc.equals(LOOKUP)) {
                var callback = MixinHeadCallback.findUnique(target, method, (call, handler) ->
                        MixinHeadCallback.belongsTo(handler, MIXIN, call.name.endsWith("$stannum$lookupCorner")));
                return callback != null && replaceLookup(method, callback);
            }
        }
        return false;
    }

    private static boolean replaceLookup(MethodNode target, MixinHeadCallback.Match callback) {
        MethodNode handler = callback.handler();
        if ((handler.access & (ACC_STATIC | ACC_SYNCHRONIZED)) != 0
                || handler.tryCatchBlocks != null && !handler.tryCatchBlocks.isEmpty()) return false;
        var body = BytecodeInstructions.of(handler);
        var code = body.code();
        if (code.length != 13 || !(code[0] instanceof FieldInsnNode option)
                || !member(GETSTATIC, OWNER, "STANNUM_CORNER_CACHE_ALL_THREADS", "Z").test(option)
                || !(code[1] instanceof JumpInsnNode enabled) || enabled.getOpcode() != IFNE
                || !(code[3] instanceof JumpInsnNode disabled) || disabled.getOpcode() != IFEQ
                || !Integer.valueOf(4).equals(body.labels().get(enabled.label))
                || !Integer.valueOf(12).equals(body.labels().get(disabled.label))
                || !member(INVOKESTATIC, "com/mojang/blaze3d/systems/RenderSystem", "isOnRenderThread", "()Z").test(code[2])
                || !body.matches(4, List.of(load(2), load(0),
                        member(GETFIELD, OWNER, "f_47862_", "L" + OWNER + "$NoiseBiomeSource;"), load(0),
                        member(GETFIELD, OWNER, "f_47863_", "J"), load(1),
                        member(INVOKESTATIC, "io/github/stannummc/stannum/worldgen/BiomeCornerLookup", "getBiome",
                                "(L" + OWNER + "$NoiseBiomeSource;J" + LOOKUP.substring(1)),
                        member(INVOKEVIRTUAL, MixinHeadCallback.CIR, "setReturnValue", "(Ljava/lang/Object;)V")))
                || code[12].getOpcode() != RETURN) return false;

        InsnList replacement = new InsnList();
        LabelNode lookup = new LabelNode();
        replacement.add(option.clone(Map.of()));
        replacement.add(new JumpInsnNode(IFNE, lookup));
        replacement.add(code[2].clone(Map.of()));
        replacement.add(new JumpInsnNode(IFEQ, callback.resume()));
        replacement.add(lookup);
        for (int i = 5; i <= 10; i++) {
            replacement.add(code[i].clone(Map.of()));
        }
        replacement.add(new InsnNode(ARETURN));
        callback.replace(target, replacement);
        target.maxStack = Math.max(target.maxStack, 4);
        return true;
    }
}
