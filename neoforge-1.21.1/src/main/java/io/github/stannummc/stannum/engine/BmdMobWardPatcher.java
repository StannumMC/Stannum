package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

final class BmdMobWardPatcher {
    private static final String ROOT = "com/cerbon/bosses_of_mass_destruction/";
    static final String TARGET = (ROOT + "block/custom/MobWardBlock").replace('/', '.');
    static final String CACHE = ROOT + "capability/ChunkBlockCache";
    private static final String CHUNK = "net/minecraft/world/level/ChunkPos";
    private static final String POS = "net/minecraft/core/BlockPos";
    private static final String CALLBACK = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;";
    private static final String REGISTRY = "Lcom/cerbon/cerbons_api/api/registry/RegistryEntry;";
    private static final String METHOD = "lambda$canSpawn$1";
    private static final String DESC = "(L" + CHUNK + ";L" + POS + "$MutableBlockPos;" + CALLBACK + "L" + CACHE + ";)V";

    private BmdMobWardPatcher() {}

    static boolean matches(BytecodeProbe probe) {
        return probe.hasField(CACHE.replace('/', '.'), "map", "Ljava/util/HashMap;")
                && probe.resolveMethod(TARGET, METHOD, DESC, BmdMobWardPatcher::matchesBody) != null;
    }

    static boolean patch(ClassNode target) {
        for (var method : target.methods) {
            if (!METHOD.equals(method.name) || !DESC.equals(method.desc) || !matchesBody(method)) continue;
            LabelNode fallback = new LabelNode();
            InsnList check = new InsnList();
            check.add(new VarInsnNode(ALOAD, 3));
            check.add(new VarInsnNode(ALOAD, 0));
            check.add(new VarInsnNode(ALOAD, 1));
            check.add(new FieldInsnNode(GETSTATIC, ROOT + "block/BMDBlocks", "MOB_WARD", REGISTRY));
            check.add(new MethodInsnNode(INVOKEINTERFACE, "com/cerbon/cerbons_api/api/registry/RegistryEntry",
                    "get", "()Ljava/lang/Object;", true));
            check.add(new org.objectweb.asm.tree.TypeInsnNode(CHECKCAST, "net/minecraft/world/level/block/Block"));
            check.add(new VarInsnNode(ALOAD, 2));
            check.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/BmdWardScan", "check",
                    "(Ljava/lang/Object;L" + CHUNK + ";L" + POS + ";Lnet/minecraft/world/level/block/Block;" + CALLBACK + ")Z", false));
            check.add(new JumpInsnNode(IFEQ, fallback));
            check.add(new InsnNode(RETURN));
            check.add(fallback);
            method.instructions.insert(check);
            return true;
        }
        return false;
    }

    private static boolean matchesBody(MethodNode method) {
        if ((method.access & ACC_STATIC) == 0 || !method.tryCatchBlocks.isEmpty()) return false;
        var body = BytecodeInstructions.of(method);
        var code = body.code();
        var x = member(GETFIELD, CHUNK, "x", "I");
        var z = member(GETFIELD, CHUNK, "z", "I");
        var origin = variable(ALOAD, 0);
        var abs = member(INVOKESTATIC, "java/lang/Math", "abs", "(I)I");
        var distance = List.of(abs, node -> isInt(node, 64), opcode(IF_ICMPGE));
        var lookup = member(INVOKEVIRTUAL, CACHE, "getBlocksFromChunk",
                "(L" + CHUNK + ";Lnet/minecraft/world/level/block/Block;)Ljava/util/List;");
        int distances = 0;
        int lookups = 0;
        for (int i = 0; i < code.length; i++) {
            if (body.matches(i, distance)) distances++;
            if (lookup.test(code[i])) lookups++;
        }
        return code.length == 81 && distances == 3 && lookups == 1
                && body.matches(0, List.of(origin, x, opcode(ICONST_4), opcode(ISUB), variable(ISTORE, 4)))
                && body.matches(5, List.of(variable(ILOAD, 4), origin, x, opcode(ICONST_4), opcode(IADD), opcode(IF_ICMPGT)))
                && body.matches(11, List.of(origin, z, opcode(ICONST_4), opcode(ISUB), variable(ISTORE, 5)))
                && body.matches(16, List.of(variable(ILOAD, 5), origin, z, opcode(ICONST_4), opcode(IADD), opcode(IF_ICMPGT)))
                && body.matches(28, List.of(member(GETSTATIC, ROOT + "block/BMDBlocks", "MOB_WARD", REGISTRY),
                        member(INVOKEINTERFACE, "com/cerbon/cerbons_api/api/registry/RegistryEntry", "get", "()Ljava/lang/Object;"),
                        opcode(CHECKCAST), lookup))
                && body.matches(70, List.of(variable(ALOAD, 2), opcode(ICONST_0),
                        member(INVOKESTATIC, "java/lang/Boolean", "valueOf", "(Z)Ljava/lang/Boolean;"),
                        member(INVOKEVIRTUAL, "org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable",
                                "setReturnValue", "(Ljava/lang/Object;)V")));
    }
}
