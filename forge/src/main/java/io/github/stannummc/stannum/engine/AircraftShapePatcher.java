package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

/** Immersive Aircraft 1.2.1 / 1.5.0. Keep the loader, stream, descriptor getters and all AABB writes. */
final class AircraftShapePatcher {
    static final String AIRCRAFT = "immersive_aircraft.entity.VehicleEntity";
    private static final String DESCRIPTOR = "immersive_aircraft/entity/misc/BoundingBoxDescriptor";
    private static final String CACHE = "io/github/stannummc/stannum/compat/AircraftRotation";
    private static final String FUNCTION = "stannum$rotatedBox";
    private static final String MAT = "Lorg/joml/Matrix3f;";
    private static final String NORMAL = "getVehicleNormalTransformQuantized";
    private static final String VECTOR = "Lorg/joml/Vector3f;";
    private static final String TRANSFORM = "(" + MAT + "FFF)" + VECTOR;
    private static final String BOX = "L" + DESCRIPTOR + ";)Lnet/minecraft/world/phys/AABB;";

    private AircraftShapePatcher() {}

    static boolean compatible(BytecodeProbe probe) {
        if (!edit(probe.findClass(AIRCRAFT), false)) return false;
        var box = probe.findClass(DESCRIPTOR);
        return box != null && (box.access & ACC_FINAL) != 0
                && original(method(box, "x", "()F"), "6f10e53eca7386f0725cd7c3")
                && original(method(box, "y", "()F"), "fb5a73eec16f5824aaf6fa05")
                && original(method(box, "z", "()F"), "bd49191dd4d1c383e8b28099")
                && original(method(box, "width", "()F"), "8b15a8289156c0fb69c0a15c")
                && original(method(box, "height", "()F"), "007c19e2db7fecd3f7161d4e")
                && original(method(probe.findClass("immersive_aircraft.entity.misc.VehicleData"),
                "getBoundingBoxes", "()Ljava/util/List;"), "f6190fbfb999ccc76c0a7f0d");
    }

    static boolean edit(ClassNode node, boolean apply) {
        var shapes = method(node, "getAdditionalShapes", "()Ljava/util/List;");
        var originalBox = method(node, "getOffsetBoundingBox", "(" + BOX);
        var rotation = method(node, NORMAL, "()" + MAT);
        if (!original(shapes, "0a54452b56ac081d27adc4d3", "e9ab2666cbbd441c9e611b3b")
                || !original(originalBox, "d0852061ad94c17fe1303986")
                || !original(rotation, "0085a9cbf28a427ea13ade11")
                || !original(method(node, "quantize", "(F)F"), "547bedcffeb0e00ab681224a")
                || !original(method(node, "getRoll", "()F"), "87c72710988ac9989450fbea")
                || !original(method(node, "transformVectorQuantized", "(FFF)" + VECTOR), "d451d44df8983699a1c54cc0")
                || !original(method(node, "transformVector", TRANSFORM), "e450358156ae9f941011be02")
                || node.methods.stream().anyMatch(m -> m.name.equals(FUNCTION))) return false;
        if (!apply) return true;

        String capture = "(L" + node.name + ";L" + CACHE + ";";
        var lambda = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, FUNCTION, capture + BOX, null, null);
        var code = of(originalBox).code();
        for (int i = 0; i < 7; i++) copy(lambda, code[i]);
        // x, y and z are evaluated before the matrix, including exceptions from a missing descriptor.
        for (int i = 6; i >= 4; i--) lambda.visitVarInsn(FSTORE, i);
        lambda.visitVarInsn(ALOAD, 1);
        var angles = of(rotation).code();
        for (int start : new int[]{6, 16, 25}) {
            for (int i = start; i < start + 4; i++) lambda.instructions.add(angles[i].clone(null));
        }
        lambda.visitMethodInsn(INVOKEVIRTUAL, CACHE, "matrix", "(FFF)" + MAT, false);
        for (int i = 4; i <= 6; i++) lambda.visitVarInsn(FLOAD, i);
        lambda.visitMethodInsn(INVOKEVIRTUAL, node.name, "transformVector", TRANSFORM, false);
        for (int i = 8; i < code.length; i++) copy(lambda, code[i]);
        lambda.visitMaxs(Math.max(originalBox.maxStack, 6), 7);
        node.methods.add(lambda);

        var stream = of(shapes).code();
        int at = stream.length - 6;
        var mapper = (InvokeDynamicInsnNode) stream[at + 2].clone(null);
        mapper.desc = capture + ")Ljava/util/function/Function;";
        mapper.bsmArgs = mapper.bsmArgs.clone();
        mapper.bsmArgs[1] = new Handle(H_INVOKESTATIC, node.name, FUNCTION, lambda.desc, false);
        var original = new LabelNode();
        var join = new LabelNode();
        var fast = new InsnList();
        fast.add(new InsnNode(DUP));
        fast.add(new VarInsnNode(ALOAD, 0));
        fast.add(new MethodInsnNode(INVOKESTATIC, CACHE, "supports", "(Ljava/util/List;Ljava/lang/Object;)Z", false));
        fast.add(new JumpInsnNode(IFEQ, original));
        fast.add(stream[at].clone(null));
        fast.add(new VarInsnNode(ALOAD, 0));
        fast.add(new TypeInsnNode(NEW, CACHE));
        fast.add(new InsnNode(DUP));
        fast.add(new MethodInsnNode(INVOKESPECIAL, CACHE, "<init>", "()V", false));
        fast.add(mapper);
        fast.add(new JumpInsnNode(GOTO, join));
        fast.add(original);
        shapes.instructions.insertBefore(stream[at], fast);
        shapes.instructions.insert(stream[at + 2], join);
        shapes.maxStack = Math.max(shapes.maxStack, 4);
        return true;
    }

    private static void copy(MethodNode target, AbstractInsnNode insn) {
        var copy = insn.clone(null);
        if (copy instanceof VarInsnNode v && v.var > 0) v.var++;
        target.instructions.add(copy);
    }
}
