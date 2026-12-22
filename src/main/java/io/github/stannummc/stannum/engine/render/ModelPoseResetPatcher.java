package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

public final class ModelPoseResetPatcher {
    public static final String PROPERTY = "stannum.modelPoseReset";
    public static final String LEGENDARY_MONSTERS = "net.miauczel.legendary_monsters.entity.client.HauntedGuardModel";
    public static final String LEGENDARY_MONSTERS_MODERN = "net.miauczel.legendary_monsters.entity.client.Model.HauntedGuardModel";
    public static final String CATACLYSM = "com.github.L_Ender.cataclysm.client.model.entity.Maledictus_Model";

    private static final String PART = "net/minecraft/client/model/geom/ModelPart";
    private static final String POSE = "net/minecraft/client/model/geom/PartPose";
    private static final String PART_TYPE = "L" + PART + ";";
    private static final String LOAD_POSE = "(L" + POSE + ";)V";
    private static final String STREAM = "Ljava/util/stream/Stream;";
    private static final String CONSUMER = "Ljava/util/function/Consumer;";
    private static final String PART_ACTION = "(" + PART_TYPE + ")V";
    private static final String MAP = "Ljava/util/Map;";
    private static final String ACCESS = "io/github/stannummc/stannum/compat/ModelPoseReset";
    private static final String GETTER = "stannum$getResetChildren";
    private static final String CHILDREN = "f_104213_";
    private static final String CHILDREN_BACKING = "stannum$traversalBacking";
    private static final String CHILDREN_VIEW = "stannum$traversalView";
    private static final List<Predicate<AbstractInsnNode>> READ_ONLY_CHILDREN = List.of(
            variable(ALOAD, 0), variable(ALOAD, 0), member(GETFIELD, PART, CHILDREN, MAP),
            member(INVOKESTATIC, "java/util/Collections", "unmodifiableMap", "(" + MAP + ")" + MAP),
            member(PUTFIELD, PART, CHILDREN, MAP));
    private static final String GET_ALL_PARTS = "m_171331_";
    private static final Predicate<AbstractInsnNode> GET_PARTS =
            member(INVOKEVIRTUAL, PART, GET_ALL_PARTS, "()" + STREAM);
    private static final Predicate<AbstractInsnNode> FOR_EACH =
            member(INVOKEINTERFACE, "java/util/stream/Stream", "forEach", "(" + CONSUMER + ")V");

    private ModelPoseResetPatcher() {}

    public static boolean matchesAccess(BytecodeProbe probe) {
        return hasVanillaTraversal(probe.findClass(PART.replace('/', '.')));
    }

    public static boolean matches(BytecodeProbe probe, String model) {
        ClassNode node = probe.findClass(model);
        return node != null && rewriteConsumers(node, false) != 0;
    }

    static boolean patchAccess(ClassNode target) {
        if (!hasVanillaTraversal(target) || target.interfaces.contains(ACCESS)
                || target.methods.stream().anyMatch(method -> method.name.equals(GETTER))) {
            return false;
        }
        var method = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, GETTER, "()" + MAP, null, null);
        if (captureWrappedChildren(target)) {
            var live = new LabelNode();
            method.instructions.add(new VarInsnNode(ALOAD, 0));
            method.instructions.add(new FieldInsnNode(GETFIELD, PART, CHILDREN, MAP));
            method.instructions.add(new VarInsnNode(ALOAD, 0));
            method.instructions.add(new FieldInsnNode(GETFIELD, PART, CHILDREN_VIEW, MAP));
            method.instructions.add(new JumpInsnNode(IF_ACMPNE, live));
            method.instructions.add(new VarInsnNode(ALOAD, 0));
            method.instructions.add(new FieldInsnNode(GETFIELD, PART, CHILDREN_BACKING, MAP));
            method.instructions.add(new InsnNode(ARETURN));
            method.instructions.add(live);
            method.instructions.add(new FrameNode(F_SAME, 0, null, 0, null));
        }
        method.instructions.add(new VarInsnNode(ALOAD, 0));
        method.instructions.add(new FieldInsnNode(GETFIELD, PART, CHILDREN, MAP));
        method.instructions.add(new InsnNode(ARETURN));
        method.maxLocals = 1;
        method.maxStack = 2;
        target.interfaces.add(ACCESS);
        target.methods.add(method);
        return true;
    }

    private static boolean captureWrappedChildren(ClassNode target) {
        MethodNode wrappingMethod = null;
        AbstractInsnNode wrappingCall = null, store = null;
        for (var method : target.methods) {
            if (!hasChildWrapper(method)) {
                continue;
            }
            var body = BytecodeInstructions.of(method);
            for (int i = 0; i + READ_ONLY_CHILDREN.size() <= body.code().length; i++) {
                if (body.matches(i, READ_ONLY_CHILDREN)) {
                    if (wrappingMethod != null) {
                        return false;
                    }
                    wrappingMethod = method;
                    wrappingCall = body.code()[i + 3];
                    store = body.code()[i + 4];
                }
            }
        }
        if (wrappingMethod == null) {
            return false;
        }
        target.visitField(ACC_PRIVATE | ACC_SYNTHETIC, CHILDREN_BACKING, MAP, null, null).visitEnd();
        target.visitField(ACC_PRIVATE | ACC_SYNTHETIC, CHILDREN_VIEW, MAP, null, null).visitEnd();
        // Keep the actual wrapper in the source field and use its backing only while that wrapper is current.
        wrappingMethod.instructions.insertBefore(wrappingCall, new InsnNode(DUP2));
        wrappingMethod.instructions.insertBefore(wrappingCall, new FieldInsnNode(PUTFIELD, PART, CHILDREN_BACKING, MAP));
        wrappingMethod.instructions.insertBefore(store, new InsnNode(DUP2));
        wrappingMethod.instructions.insertBefore(store, new FieldInsnNode(PUTFIELD, PART, CHILDREN_VIEW, MAP));
        wrappingMethod.maxStack = Math.max(wrappingMethod.maxStack, 4);
        return true;
    }

    private static boolean hasChildWrapper(MethodNode method) {
        for (var instruction : method.instructions) {
            if (instruction instanceof MethodInsnNode call && call.getOpcode() == INVOKESTATIC
                    && call.owner.equals("java/util/Collections") && call.name.equals("unmodifiableMap")) {
                return true;
            }
        }
        return false;
    }

    static boolean patch(ClassNode target) {
        return patchConsumers(target) != 0;
    }

    static int patchConsumers(ClassNode target) {
        return rewriteConsumers(target, true);
    }

    private static int rewriteConsumers(ClassNode target, boolean apply) {
        int patched = 0;
        Set<Handle> flagWriters = null;
        for (var method : target.methods) {
            if (!hasTraversalCall(method)) {
                continue;
            }
            var body = BytecodeInstructions.of(method);
            var code = body.code();
            for (int i = 0; i + 2 < code.length; i++) {
                if (!GET_PARTS.test(code[i]) || !FOR_EACH.test(code[i + 2])
                        || body.boundaries().get(i + 1) || body.boundaries().get(i + 2)
                        || !(code[i + 1] instanceof InvokeDynamicInsnNode indy) || !isPartConsumer(indy)) {
                    continue;
                }
                boolean reset = new Handle(H_INVOKEVIRTUAL, PART, "m_233569_", "()V", false).equals(indy.bsmArgs[1]);
                if (!reset) {
                    if (flagWriters == null) {
                        flagWriters = findFlagWriters(target);
                    }
                    if (!flagWriters.contains(indy.bsmArgs[1])) {
                        continue;
                    }
                }
                if (!apply) {
                    return 1;
                }
                method.instructions.remove(code[i]);
                if (reset) {
                    method.instructions.remove(indy);
                }
                method.instructions.set(code[i + 2], new MethodInsnNode(INVOKESTATIC, ACCESS,
                        reset ? "reset" : "forEachPart", reset ? PART_ACTION : "(" + PART_TYPE + CONSUMER + ")V", true));
                patched++;
            }
        }
        return patched;
    }

    private static boolean hasTraversalCall(MethodNode method) {
        for (var instruction : method.instructions) {
            if (GET_PARTS.test(instruction)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPartConsumer(InvokeDynamicInsnNode indy) {
        return indy.name.equals("accept") && indy.desc.equals("()" + CONSUMER)
                && LAMBDA_METAFACTORY.equals(indy.bsm) && indy.bsmArgs.length == 3
                && Type.getMethodType("(Ljava/lang/Object;)V").equals(indy.bsmArgs[0])
                && Type.getMethodType(PART_ACTION).equals(indy.bsmArgs[2]);
    }

    private static Set<Handle> findFlagWriters(ClassNode target) {
        Set<Handle> writers = new HashSet<>();
        boolean isInterface = (target.access & ACC_INTERFACE) != 0;
        for (var method : target.methods) {
            if (!PART_ACTION.equals(method.desc) || (method.access & ACC_STATIC) == 0
                    || (method.access & ACC_SYNCHRONIZED) != 0 || !method.tryCatchBlocks.isEmpty()) {
                continue;
            }
            var body = BytecodeInstructions.of(method);
            if (body.code().length == 4 && body.matches(0, List.of(variable(ALOAD, 0),
                    node -> isInt(node, 0) || isInt(node, 1),
                    node -> node instanceof FieldInsnNode field && field.getOpcode() == PUTFIELD
                            && PART.equals(field.owner) && "Z".equals(field.desc)
                            && (field.name.equals("f_233556_") || field.name.equals("f_104207_")),
                    opcode(RETURN)))) {
                writers.add(new Handle(H_INVOKESTATIC, target.name, method.name, method.desc, isInterface));
            }
        }
        return writers;
    }

    private static boolean hasVanillaTraversal(ClassNode target) {
        if (target == null || !PART.equals(target.name)
                || target.fields.stream().noneMatch(field -> field.name.equals(CHILDREN)
                        && field.desc.equals(MAP) && (field.access & ACC_STATIC) == 0)) {
            return false;
        }
        List<Predicate<AbstractInsnNode>> loadPose = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            loadPose.add(variable(ALOAD, 0));
            loadPose.add(variable(ALOAD, 1));
            loadPose.add(member(GETFIELD, POSE, "f_" + (171405 + i) + "_", "F"));
            loadPose.add(member(PUTFIELD, PART, "f_" + (104200 + i) + "_", "F"));
        }
        for (int i = 0; i < 3; i++) {
            loadPose.add(variable(ALOAD, 0));
            loadPose.add(opcode(FCONST_1));
            loadPose.add(member(PUTFIELD, PART, "f_" + (233553 + i) + "_", "F"));
        }
        loadPose.add(opcode(RETURN));
        return hasBody(target, "m_171331_", "()" + STREAM, List.of(
                variable(ALOAD, 0),
                member(INVOKESTATIC, "java/util/stream/Stream", "of", "(Ljava/lang/Object;)" + STREAM),
                variable(ALOAD, 0),
                member(GETFIELD, PART, CHILDREN, MAP),
                member(INVOKEINTERFACE, "java/util/Map", "values", "()Ljava/util/Collection;"),
                member(INVOKEINTERFACE, "java/util/Collection", "stream", "()" + STREAM),
                n -> lambda(n, "apply", "()Ljava/util/function/Function;", "(Ljava/lang/Object;)Ljava/lang/Object;",
                        "m_171331_", "()" + STREAM, "(" + PART_TYPE + ")" + STREAM),
                member(INVOKEINTERFACE, "java/util/stream/Stream", "flatMap", "(Ljava/util/function/Function;)" + STREAM),
                member(INVOKESTATIC, "java/util/stream/Stream", "concat", "(" + STREAM + STREAM + ")" + STREAM),
                opcode(ARETURN)))
                && hasBody(target, "m_233569_", "()V", List.of(
                        variable(ALOAD, 0), variable(ALOAD, 0), member(GETFIELD, PART, "f_233557_", "L" + POSE + ";"),
                        member(INVOKEVIRTUAL, PART, "m_171322_", LOAD_POSE), opcode(RETURN)))
                && hasBody(target, "m_171322_", LOAD_POSE, loadPose);
    }

    private static boolean hasBody(ClassNode target, String name, String desc,
                                   List<Predicate<AbstractInsnNode>> sequence) {
        return target.methods.stream().anyMatch(method -> {
            if (!method.name.equals(name) || !method.desc.equals(desc)
                    || (method.access & ACC_STATIC) != 0 || !method.tryCatchBlocks.isEmpty()) {
                return false;
            }
            var body = BytecodeInstructions.of(method);
            return body.code().length == sequence.size() && body.matches(0, sequence);
        });
    }

    private static boolean lambda(AbstractInsnNode instruction, String name, String desc, String sam,
                                  String target, String targetDesc, String instantiated) {
        return instruction instanceof InvokeDynamicInsnNode indy && indy.name.equals(name) && indy.desc.equals(desc)
                && LAMBDA_METAFACTORY.equals(indy.bsm) && indy.bsmArgs.length == 3
                && Type.getMethodType(sam).equals(indy.bsmArgs[0])
                && new Handle(H_INVOKEVIRTUAL, PART, target, targetDesc, false).equals(indy.bsmArgs[1])
                && Type.getMethodType(instantiated).equals(indy.bsmArgs[2]);
    }
}
