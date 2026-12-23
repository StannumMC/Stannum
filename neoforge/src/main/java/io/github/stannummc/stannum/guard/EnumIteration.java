package io.github.stannummc.stannum.guard;

import org.objectweb.asm.ConstantDynamic;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.*;

import static org.objectweb.asm.Opcodes.*;

/** Share the compiler-generated values() array only when its consumers cannot retain or write it. */
final class EnumIteration {
    private static final Handle INVOKE = new Handle(H_INVOKESTATIC, "java/lang/invoke/ConstantBootstraps", "invoke",
            "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/Class;"
                    + "Ljava/lang/invoke/MethodHandle;[Ljava/lang/Object;)Ljava/lang/Object;", false);

    private EnumIteration() {}

    static int patch(ClassNode owner) {
        if ((owner.version & 0xffff) < V11) return 0;
        int changes = 0;
        for (var method : owner.methods) {
            if (method.name.startsWith("<") || !method.tryCatchBlocks.isEmpty()) continue;
            for (var node : method.instructions.toArray()) {
                if (!(node instanceof MethodInsnNode call) || call.getOpcode() != INVOKESTATIC || call.itf
                        || !call.name.equals("values") || !call.desc.equals("()[L" + call.owner + ";")
                        || !readOnly(method, call)) continue;
                // Resolve on first use, just like the original call. No eager enum initialization.
                Handle values = new Handle(H_INVOKESTATIC, call.owner, call.name, call.desc, false);
                var constant = new ConstantDynamic("stannum$values", call.desc.substring(2), INVOKE, values);
                method.instructions.set(call, new LdcInsnNode(constant));
                changes++;
            }
        }
        return changes;
    }

    private static boolean readOnly(MethodNode method, MethodInsnNode call) {
        var n = call.getNext();
        if (n == null) return false;
        if (n.getOpcode() == ARRAYLENGTH) return true;
        if (n.getOpcode() == ILOAD && n.getNext() != null && n.getNext().getOpcode() == AALOAD) return true;
        if (!(n instanceof VarInsnNode store) || store.getOpcode() != ASTORE) return false;

        // Only accept javac's enhanced-for shape. Every use of this local must be length or array lookup.
        int lengths = 0, reads = 0;
        for (var op : method.instructions) {
            if (op == store) continue;
            if (!(op instanceof VarInsnNode load) || load.var != store.var) continue;
            if (load.getOpcode() != ALOAD || load.getNext() == null) return false;
            var next = load.getNext();
            if (next.getOpcode() == ARRAYLENGTH) {
                lengths++;
            } else if (next.getOpcode() == ILOAD && next.getNext() != null && next.getNext().getOpcode() == AALOAD) {
                reads++;
            } else {
                return false;
            }
        }
        return lengths == 1 && reads == 1;
    }
}
