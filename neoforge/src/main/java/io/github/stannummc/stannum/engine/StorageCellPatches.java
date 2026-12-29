package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageCellPatches {
    private StorageCellPatches() {}

    private static final String CHAIN = "gripe._90.megacells.misc.CompressionChain";
    private static final String BIG = "java/math/BigInteger";
    private static final String DESC = "(Ljava/math/BigInteger;ILappeng/api/stacks/AEItemKey;)Ljava/util/Map;";

    static MixinModule module() {
        return MixinModule.forMod("megacells", "megacells", "MEGA Cells", "megacells")
                .anchors(CHAIN)
                .serverPatch("CompressionArithmeticMixin", "stannum.compressionArithmetic",
                        p -> p.hasClass("appeng.api.stacks.AEItemKey") && DIVISION.matches(p, CHAIN),
                        n -> DIVISION.edit(n, true))
                .build();
    }

    private static final Edit DIVISION = (target, apply) -> {
        var stacks = method(target, "initStacks", DESC);
        if (!original(stacks, "a6a631cea77b3c168dfd4fff")
                || !original(method(target, "bigCount", "(Lnet/minecraft/world/item/ItemStack;)Ljava/math/BigInteger;"),
                        "d54fe25f3f1a28ffb4cb6ca5")) return false;
        if (apply) {
            // Only this loop consumes both quotient and remainder on every step. Preserve map
            // identity, capacity, key creation, put order and the final clamped cutoff value.
            var code = BytecodeInstructions.of(stacks).code();
            int pair = stacks.maxLocals++;
            var original = new LabelNode();
            var remainder = new LabelNode();
            var before = new InsnList();
            before.add(new InsnNode(ACONST_NULL));
            before.add(new VarInsnNode(ASTORE, pair));
            before.add(new VarInsnNode(ALOAD, 1));
            before.add(new JumpInsnNode(IFNULL, original));
            before.add(new VarInsnNode(ALOAD, 1));
            before.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
            before.add(new LdcInsnNode(Type.getObjectType(BIG)));
            before.add(new JumpInsnNode(IF_ACMPNE, original));
            before.add(new MethodInsnNode(INVOKEVIRTUAL, BIG, "divideAndRemainder",
                    "(Ljava/math/BigInteger;)[Ljava/math/BigInteger;", false));
            before.add(new InsnNode(DUP));
            before.add(new VarInsnNode(ASTORE, pair));
            before.add(new InsnNode(ICONST_1));
            before.add(new InsnNode(AALOAD));
            before.add(new JumpInsnNode(GOTO, remainder));
            before.add(original);
            stacks.instructions.insertBefore(code[34], before);
            stacks.instructions.insert(code[34], remainder);
            var quotient = new LabelNode();
            var divide = new LabelNode();
            var after = new InsnList();
            after.add(new VarInsnNode(ALOAD, pair));
            after.add(new JumpInsnNode(IFNULL, divide));
            after.add(new VarInsnNode(ALOAD, pair));
            after.add(new InsnNode(ICONST_0));
            after.add(new InsnNode(AALOAD));
            after.add(new JumpInsnNode(GOTO, quotient));
            after.add(divide);
            stacks.instructions.insertBefore(code[38], after);
            stacks.instructions.insertBefore(code[41], quotient);
            stacks.maxStack = Math.max(stacks.maxStack, 6);
        }
        return true;
    };
}
