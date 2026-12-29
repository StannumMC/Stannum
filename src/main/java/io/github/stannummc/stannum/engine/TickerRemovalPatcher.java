package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

/** Subtle Effects 1.7.1. Share the temporary IDs and collector within one outer traversal only. */
final class TickerRemovalPatcher {
    static final String OWNER = "einstein.subtle_effects.tickers.TickerManager";
    private static final String INTS = "it/unimi/dsi/fastutil/ints/";
    private static final String IDS = "L" + INTS + "IntList;";
    private static final String MAP = INTS + "Int2ObjectMap";
    private static final String CONSUMER = "Ljava/util/function/BiConsumer;";
    private static final String LEVEL = "Lnet/minecraft/world/level/Level;";
    private static final String ARGS = "Ljava/lang/Integer;L" + MAP + ";)V";
    private static final String VISIT = "stannum$visitTickers";

    private TickerRemovalPatcher() {}

    static boolean edit(ClassNode node, boolean apply) {
        var tick = method(node, "tickTickers", "(" + LEVEL + ")V");
        var visit = method(node, "lambda$tickTickers$3", "(" + LEVEL + ARGS);
        var collect = method(node, "lambda$tickTickers$2",
                "(" + IDS + "Ljava/lang/Integer;Leinstein/subtle_effects/tickers/Ticker;)V");
        var remove = method(node, "remove", "(IL" + INTS + "IntCollection;)V");
        if (!original(tick, "e196416d3697370992cd5b2f") || !original(visit, "fe8a2a83bb489fbe30cf9f9c")
                || !original(collect, "5aef89be02e60cc7e0afe6f1") || !original(remove, "2382540e8b84c9c7dd7c01d4")
                || node.methods.stream().anyMatch(m -> m.name.equals(VISIT))) return false;
        if (!apply) return true;
        var original = of(visit).code();
        var code = of(tick).code();
        String captures = "(" + LEVEL + IDS + CONSUMER;
        var target = new Handle(H_INVOKESTATIC, node.name, VISIT, captures + ARGS, false);
        var callback = (InvokeDynamicInsnNode) code[2].clone(null);
        callback.desc = captures + ")" + CONSUMER;
        callback.bsmArgs = callback.bsmArgs.clone();
        callback.bsmArgs[1] = target;

        // Empty and single-entity maps, or a replaced map with custom traversal, retain the original callback.
        var body = new InsnList();
        var small = new LabelNode();
        var done = new LabelNode();
        body.add(new InsnNode(DUP));
        body.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
        body.add(new LdcInsnNode(Type.getObjectType(INTS + "Int2ObjectOpenHashMap")));
        body.add(new JumpInsnNode(IF_ACMPNE, small));
        body.add(new InsnNode(DUP));
        body.add(new MethodInsnNode(INVOKEINTERFACE, MAP, "size", "()I", true));
        body.add(new InsnNode(ICONST_1));
        body.add(new JumpInsnNode(IF_ICMPLE, small));
        body.add(new VarInsnNode(ALOAD, 0));
        for (int i = 14; i <= 16; i++) body.add(original[i].clone(null)); // new IntArrayList()
        body.add(new InsnNode(DUP));
        body.add(original[20].clone(null)); // original isRemoved / tick predicate
        body.add(callback);
        body.add(code[3].clone(null));
        body.add(new JumpInsnNode(GOTO, done));
        body.add(small);
        tick.instructions.insert(code[0], body);
        tick.instructions.insert(code[3], done);
        tick.maxStack = Math.max(tick.maxStack, 4);

        var copy = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, VISIT, target.getDesc(), null, null);
        visit.accept(copy);
        copy.localVariables = null;
        var copied = of(copy).code();
        // New slots 1 and 2 capture the list and its collector. The old local 4 becomes unnecessary.
        for (var insn : copied) {
            if (insn instanceof VarInsnNode v && v.var > 0) v.var = v.var == 4 ? 1 : v.var + 2;
        }
        for (int i = 14; i <= 17; i++) copy.instructions.remove(copied[i]);
        copy.instructions.insertBefore(copied[18], new VarInsnNode(ALOAD, 1));
        copy.instructions.insertBefore(copied[18], new MethodInsnNode(INVOKEINTERFACE, INTS + "IntList", "clear", "()V", true));
        copy.instructions.set(copied[19], new VarInsnNode(ALOAD, 2));
        copy.instructions.remove(copied[20]);
        copy.maxLocals = 6;
        node.methods.add(copy);
        return true;
    }
}
