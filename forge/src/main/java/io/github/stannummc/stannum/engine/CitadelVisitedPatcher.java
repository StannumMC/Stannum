package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.CitadelPathfindingCompat;
import org.objectweb.asm.tree.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static io.github.stannummc.stannum.engine.GameplayMixinModules.type;
import static org.objectweb.asm.Opcodes.*;

final class CitadelVisitedPatcher {
    private static final String JOB = CitadelPathfindingCompat.PATH_JOB_CLASS.replace('.', '/');
    private static final String NODE = "com/github/alexthe666/citadel/server/entity/pathfinding/raycoms/MNode";
    private static final String N = "L" + NODE + ";";
    private static final String POS = "Lnet/minecraft/core/BlockPos;";
    private static final String TABLE = "io/github/stannummc/stannum/compat/VisitedNodes";
    private static final String MAP = "Ljava/util/Map;";
    private static final String BOX = "(I)Ljava/lang/Integer;";
    private static final String OBJECT = "Ljava/lang/Object;";

    private CitadelVisitedPatcher() {}

    static boolean compatible(BytecodeProbe probe) {
        return scan(probe.findClass(JOB)) != null
                && probe.hasMethod("it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap", "get", "(I)" + OBJECT)
                && probe.hasMethod("it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap", "put", "(I" + OBJECT + ")" + OBJECT);
    }

    static boolean patch(ClassNode node) {
        var edits = scan(node);
        if (edits == null) return false;
        edits.forEach(Runnable::run);
        return true;
    }

    // Reject any sixth use, escaping read or foreign walk replacement before changing either constructor.
    private static List<Runnable> scan(ClassNode node) {
        if (node == null || !JOB.equals(node.name) || node.fields.stream().noneMatch(f ->
                f.name.equals("nodesVisited") && MAP.equals(f.desc)
                        && (f.access & (ACC_PRIVATE | ACC_FINAL | ACC_STATIC)) == (ACC_PRIVATE | ACC_FINAL))) return null;
        List<Runnable> edits = new ArrayList<>(5);
        Set<String> constructors = new HashSet<>();
        Set<String> users = new HashSet<>();
        for (MethodNode m : node.methods) {
            var body = of(m);
            var code = body.code();
            for (int i = 0; i < code.length; i++) {
                if (!(code[i] instanceof FieldInsnNode field) || !field.owner.equals(JOB)
                        || !field.name.equals("nodesVisited")) continue;
                if (!field.desc.equals(MAP)) return null;
                if (field.getOpcode() == PUTFIELD) {
                    if (!m.name.equals("<init>") || !constructors.add(m.desc)
                            || !body.matches(i - 4, List.of(variable(ALOAD, 0), type(NEW, "java/util/HashMap"),
                            opcode(DUP), member(INVOKESPECIAL, "java/util/HashMap", "<init>", "()V"),
                            member(PUTFIELD, JOB, "nodesVisited", MAP)))) return null;
                    var allocation = (TypeInsnNode) code[i - 3];
                    var init = (MethodInsnNode) code[i - 1];
                    edits.add(() -> {
                        allocation.desc = TABLE;
                        init.owner = TABLE;
                    });
                    continue;
                }
                if (field.getOpcode() != GETFIELD || !users.add(m.name)) return null;
                boolean get = m.name.equals("walk");
                boolean first = m.name.equals("getAndSetupStartNode");
                String merged = mergedOwner(m);
                if (merged != null && !(get && merged.equals(
                        "io.github.stannummc.stannum.mixin.citadel.CitadelPathJobAllocMixin"))) return null;
                int box = i + (first ? 4 : 2);
                int call = box + (get ? 1 : 2);
                if (call + 1 >= code.length || i == 0 || !variable(ALOAD, 0).test(code[i - 1])
                        || !body.boundaries().get(i, call + 2).isEmpty()
                        || !member(INVOKESTATIC, "java/lang/Integer", "valueOf", BOX).test(code[box])) return null;
                if (first) {
                    if (!m.desc.equals("()" + N) || !variable(ALOAD, 0).test(code[i + 1])
                            || !member(GETFIELD, JOB, "start", POS).test(code[i + 2])
                            || !member(INVOKESTATIC, JOB, "computeNodeKey", "(" + POS + ")I").test(code[i + 3])) return null;
                } else if (get) {
                    if (!m.desc.equals("(" + N + POS + ")Z") || code[i + 1].getOpcode() != ILOAD) return null;
                } else if (!m.name.equals("createNode") || !m.desc.equals("(" + N + POS + "IZDDD)" + N)
                        || !variable(ILOAD, 3).test(code[i + 1])) return null;
                String name = get ? "get" : "put";
                String args = get ? "" : OBJECT;
                if (!member(INVOKEINTERFACE, "java/util/Map", name, "(" + OBJECT + args + ")" + OBJECT)
                        .test(code[call])) return null;
                if (get ? !type(CHECKCAST, NODE).test(code[call + 1])
                        : code[box + 1].getOpcode() != ALOAD || code[call + 1].getOpcode() != POP) return null;
                edits.add(() -> {
                    m.instructions.remove(code[box]);
                    m.instructions.set(code[call], new MethodInsnNode(INVOKESTATIC, TABLE, name,
                            "(" + MAP + "I" + args + ")" + OBJECT, false));
                });
            }
        }
        return constructors.size() == 2 && users.size() == 3 ? edits : null;
    }
}
