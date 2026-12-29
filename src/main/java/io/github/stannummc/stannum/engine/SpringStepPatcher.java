package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class SpringStepPatcher {
    private static final String OWNER = "com/bobmowzie/mowziesmobs/client/model/tools/dynamics/GeckoDynamicChain";
    private static final String DESC = "(FFFZFIF)V";
    private static final String STEP = "stannum$integrateSpring";
    private static final String ARRAY = "[Lnet/minecraft/world/phys/Vec3;";

    private SpringStepPatcher() {}

    static MixinModule module() {
        return MixinModule.forMod("mowzie_chain", "mowziesmobs", "Mowzie's Mobs springs", "mowziesmobs")
                .anchors(OWNER.replace('/', '.'))
                .patch("SpringStepMixin", "stannum.springReset",
                        p -> edit(p.findClass(OWNER), false), c -> edit(c, true)).build();
    }

    private static boolean edit(ClassNode c, boolean apply) {
        if (c == null || !OWNER.equals(c.name) || method(c, STEP, DESC) != null) return false;
        var m = method(c, "updateSpringConstraint", DESC);
        // Older releases use the same signature but never reset on long frames.
        if (!original(m, "38873f7d13f9510b7a56b8d9", "613a5de01b2f84d79328f547")) return false;
        if (!apply) return true;
        boolean integrate = Boolean.getBoolean("stannum.springIntermediates");
        if (integrate) c.methods.add(integrator(m));
        var start = BytecodeInstructions.of(m).code()[8];
        var normal = new LabelNode();
        var reset = new LabelNode();
        var ready = new LabelNode();
        var code = new InsnList();
        if (!integrate) {
            code.add(new VarInsnNode(FLOAD, 7));
            code.add(new InsnNode(FCONST_1));
            code.add(new InsnNode(FCMPL));
            code.add(new JumpInsnNode(IFLE, normal));
        }
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
        code.add(new LdcInsnNode(Type.getObjectType(OWNER)));
        code.add(new JumpInsnNode(IF_ACMPNE, normal));
        for (String field : new String[]{"p", "p0", "pOrig", "a", "m", "d"}) {
            code.add(new VarInsnNode(ALOAD, 0));
            code.add(new FieldInsnNode(GETFIELD, OWNER, field, field.equals("m") || field.equals("d") ? "[F" : ARRAY));
        }
        for (int i : new int[]{1, 2, 3, 5, 6, 7}) code.add(new VarInsnNode(i == 6 ? ILOAD : FLOAD, i));
        code.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/SpringInputs", "valid",
                "(" + ARRAY.repeat(4) + "[F[FFFFFIF)Z", false));
        code.add(new JumpInsnNode(IFEQ, normal));
        if (integrate) {
            code.add(new VarInsnNode(FLOAD, 7));
            code.add(new InsnNode(FCONST_1));
            code.add(new InsnNode(FCMPL));
            code.add(new JumpInsnNode(IFGT, reset));
            code.add(new VarInsnNode(ALOAD, 0));
            for (int i = 1; i <= 7; i++) code.add(new VarInsnNode(i == 4 || i == 6 ? ILOAD : FLOAD, i));
            code.add(new MethodInsnNode(INVOKESPECIAL, OWNER, STEP, DESC, false));
            code.add(new InsnNode(RETURN));
        }
        // Earlier iterations only copy the same input. Run the final one, including its exact root interpolation.
        code.add(reset);
        code.add(new VarInsnNode(ILOAD, 6));
        code.add(new InsnNode(ICONST_1));
        code.add(new InsnNode(ISUB));
        code.add(new JumpInsnNode(GOTO, ready));
        code.add(normal);
        m.instructions.insertBefore(start, code);
        m.instructions.insert(start, ready);
        m.maxStack = Math.max(m.maxStack, 12);
        return true;
    }

    private static MethodNode integrator(MethodNode original) {
        var m = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC, STEP, DESC, null, null);
        original.accept(m);
        var code = m.instructions;
        var a = BytecodeInstructions.of(m).code();
        int acceleration = m.maxLocals++;
        int predicted = m.maxLocals++;
        // Keep a[i] local until the last substep. No other code reads the intermediate value.
        var save = new InsnList();
        var keep = new LabelNode();
        var done = new LabelNode();
        save.add(new InsnNode(DUP));
        save.add(new VarInsnNode(ASTORE, acceleration));
        lastStep(save, keep);
        save.add(new InsnNode(POP));
        save.add(new InsnNode(POP2));
        save.add(new JumpInsnNode(GOTO, done));
        save.add(keep);
        code.insertBefore(a[184], save);
        code.insert(a[184], done);
        code.insertBefore(a[207], new VarInsnNode(ALOAD, acceleration));
        remove(code, a, 207, 210);

        // The corrected position overwrites the prediction before it can escape.
        code.insertBefore(a[222], new VarInsnNode(ASTORE, predicted));
        code.insertBefore(a[222], new InsnNode(POP2));
        code.insertBefore(a[222], new VarInsnNode(ALOAD, predicted));
        remove(code, a, 222, 226);

        // Hold the immutable prior position by reference, then copy it on the last step.
        code.insertBefore(a[105], new VarInsnNode(ALOAD, 0));
        code.insertBefore(a[105], new FieldInsnNode(GETFIELD, OWNER, "p", ARRAY));
        code.insertBefore(a[105], new VarInsnNode(ILOAD, 10));
        code.insertBefore(a[105], new InsnNode(AALOAD));
        remove(code, a, 105, 122);
        var previous = new InsnList();
        var copy = new LabelNode();
        var store = new LabelNode();
        lastStep(previous, copy);
        previous.add(new VarInsnNode(ALOAD, 11));
        previous.add(new JumpInsnNode(GOTO, store));
        previous.add(copy);
        code.insertBefore(a[259], previous);
        code.insertBefore(a[268], store);
        m.maxStack += 3;
        return m;
    }

    private static void lastStep(InsnList code, LabelNode last) {
        code.add(new VarInsnNode(ILOAD, 9));
        code.add(new InsnNode(ICONST_1));
        code.add(new InsnNode(IADD));
        code.add(new VarInsnNode(ILOAD, 6));
        code.add(new JumpInsnNode(IF_ICMPEQ, last));
    }

    private static void remove(InsnList code, AbstractInsnNode[] a, int from, int to) {
        for (int i = from; i <= to; i++) code.remove(a[i]);
    }
}
