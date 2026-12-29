package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StoragePositionPatches {
    private StoragePositionPatches() {}

    private static final String AI = "com.klikli_dev.occultism.common.entity.ai.";
    static final String PROXY = AI + "goal.FallbackDepositToControllerGoal";
    static final String TREE = AI + "sensor.NearestTreeSensor";
    static final String PIPE = "blusunrize.immersiveengineering.common.blocks.metal.FluidPipeBlockEntity";
    private static final String POS = "net/minecraft/core/BlockPos";
    private static final String POSITION = "L" + POS + ";";
    private static final String BOUNDS = "(" + POSITION + POSITION + ")";
    private static final String PIPE_DESC = "(" + POSITION + "Lnet/minecraft/world/level/Level;)Ljava/util/Set;";

    static boolean canScan(BytecodeProbe p, String owner, Edit edit) {
        var pos = p.findClass(POS.replace('/', '.'));
        var target = p.findClass(owner);
        if (target == null) return false;
        boolean neo = target.version >= V21;
        return original(method(pos, neo ? "betweenClosedStream" : "m_121990_", BOUNDS + "Ljava/util/stream/Stream;"),
                        neo ? "a0a47c7101773a914f0f2e1b" : "3bc175a38a613aea0833adc1")
                && original(method(pos, neo ? "betweenClosed" : "m_121940_", BOUNDS + "Ljava/lang/Iterable;"),
                        neo ? "fe3a98f4b5743d53faf26e70" : "f0fd2ff2c44cd9bfed6a6408")
                && original(method(pos, neo ? "immutable" : "m_7949_", "()" + POSITION),
                        neo ? "01bb1bac9d0bc497cc39d7ad" : "7d8916e87a4249cb843487b8")
                && edit.matches(p, owner);
    }

    static final Edit PROXY_SCAN = (target, apply) -> scan(target, apply, false);
    static final Edit STUMP_SCAN = (target, apply) -> scan(target, apply, true);

    private static boolean scan(ClassNode target, boolean apply, boolean stump) {
        var method = stump ? method(target, "getStump", "(Lnet/minecraft/world/level/Level;" + POSITION + ")" + POSITION)
                : method(target, "findClosestStorageProxy", "()Lnet/minecraft/world/level/block/entity/BlockEntity;");
        boolean neo = target.version >= V21;
        if (!original(method, stump ? (neo ? "533efb56b679819b6a681402" : "d03a5050ede93185777cd2b2")
                : (neo ? "cba7ce46537b1fff1d78415c" : "4329d411aa8b0fd3a2b768d6"))) return false;
        if (apply) {
            var code = BytecodeInstructions.of(method).code();
            int begin = stump ? 10 : 47;
            int iterator = stump ? 14 : 55;
            int cast = stump ? 21 : 62;
            method.instructions.set(code[begin], new MethodInsnNode(INVOKESTATIC, POS,
                    neo ? "betweenClosed" : "m_121940_", BOUNDS + "Ljava/lang/Iterable;", false));
            for (int i = begin + 1; i < iterator; i++) method.instructions.remove(code[i]);
            method.instructions.set(code[iterator], new MethodInsnNode(INVOKEINTERFACE, "java/lang/Iterable",
                    "iterator", "()Ljava/util/Iterator;", true));
            // betweenClosed reuses a mutable cursor. Freeze before any lookup or recursion.
            method.instructions.insert(code[cast], new MethodInsnNode(INVOKEVIRTUAL, POS,
                    neo ? "immutable" : "m_7949_", "()" + POSITION, false));
        }
        return true;
    }

    static boolean canTraverse(BytecodeProbe p) {
        var target = p.findClass(PIPE);
        if (target == null) return false;
        boolean neo = target.version >= V21;
        return original(method(p.findClass(POS.replace('/', '.')), neo ? "relative" : "m_121945_",
                        "(Lnet/minecraft/core/Direction;)" + POSITION),
                        neo ? "b0d14ffc8f11433ce2a96436" : "92c738e493028f3f5c39fc11")
                && TRAVERSE.matches(p, PIPE);
    }

    static final Edit TRAVERSE = (target, apply) -> {
        var walk = method(target, "getConnectedFluidHandlers", PIPE_DESC);
        boolean neo = target.version >= V21;
        String helper = "stannum$immutablePipeWalk";
        if (method(target, helper, PIPE_DESC) != null
                || !original(walk, neo ? "4514b58bd075731dfd493b5d" : "2ab29cb7d9b674e51cd3613b")) return false;
        if (apply) {
            var fast = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC | ACC_STATIC, helper, PIPE_DESC, null, null);
            walk.accept(fast);
            var code = BytecodeInstructions.of(fast).code();
            // Only the queue and visited membership are private. The ordered world/capability
            // accesses and externally observed concurrent result set stay exactly where they were.
            String queue = "java/util/ArrayDeque";
            String visited = "java/util/HashSet";
            ((TypeInsnNode) code[15]).desc = queue;
            ((TypeInsnNode) code[19]).desc = visited;
            int remove = neo ? 123 : 112;
            for (int i : new int[]{17, 30, 33, 41, 93, remove}) ((MethodInsnNode) code[i]).owner = queue;
            for (int i : new int[]{21, 36, 50, neo ? 60 : 57}) ((MethodInsnNode) code[i]).owner = visited;
            for (int i : new int[]{41, remove}) {
                var call = (MethodInsnNode) code[i];
                call.name = i == 41 ? "getFirst" : "removeFirst";
                call.desc = "()Ljava/lang/Object;";
                fast.instructions.remove(code[i - 1]);
            }
            fast.localVariables = null;
            target.methods.add(fast);
            // Dispatch before the first world read. Unknown BlockPos subclasses, mutable positions
            // and null keep the original lists without executing the scan twice.
            var check = new InsnList();
            var original = new LabelNode();
            check.add(new VarInsnNode(ALOAD, 0));
            check.add(new JumpInsnNode(IFNULL, original));
            check.add(new VarInsnNode(ALOAD, 0));
            check.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
            check.add(new LdcInsnNode(Type.getObjectType(POS)));
            check.add(new JumpInsnNode(IF_ACMPNE, original));
            check.add(new VarInsnNode(ALOAD, 0));
            check.add(new VarInsnNode(ALOAD, 1));
            check.add(new MethodInsnNode(INVOKESTATIC, target.name, helper, PIPE_DESC, false));
            check.add(new InsnNode(ARETURN));
            check.add(original);
            walk.instructions.insert(check);
        }
        return true;
    };
}
