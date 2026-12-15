package io.github.stannummc.stannum.engine;

import java.lang.reflect.Field;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;

public final class ParticleMovementSmokeTest {
    private static final String FIXTURE = "fixture/ParticleTail";
    private static final String TARGET = ParticleMovementPatcher.OWNER.replace('/', '.');

    public static void main(String[] args) throws Exception {
        var probe = BytecodeProbe.fromClassLoader(ParticleMovementSmokeTest.class.getClassLoader());
        if (!ParticleMovementPatcher.matches(probe) || ParticleMovementPatcher.matches(new BytecodeProbe(n -> null)))
            throw new AssertionError("Unexpected availability");
        ClassNode source = probe.findClass(TARGET);
        var m = source.methods.stream().filter(x -> x.name.equals("m_6257_") && x.desc.equals("(DDD)V")).findFirst().orElseThrow();
        var code = BytecodeInstructions.of(m).code();
        LabelNode start = new LabelNode();
        m.instructions.insertBefore(code[code.length - 28], start);
        var field = (FieldInsnNode) code[code.length - 2];
        String originalField = field.name;
        field.name = "other";
        if (ParticleMovementPatcher.patch(source)) throw new AssertionError("Changed field accepted");
        field.name = originalField;
        if (!ParticleMovementPatcher.patch(source)) throw new AssertionError("Stock tail skipped");
        var patched = BytecodeInstructions.of(m).code();
        for (int i = 0; i < 15; i++) {
            if (patched[patched.length - 15 + i] != code[code.length - 15 + i])
                throw new AssertionError("Horizontal velocity branches changed");
        }
        while (m.instructions.getFirst() != start) m.instructions.remove(m.instructions.getFirst());
        for (var n : m.instructions.toArray()) {
            if (n.getOpcode() < 0 && !(n instanceof LabelNode)) m.instructions.remove(n);
            else if (n instanceof FieldInsnNode f) f.owner = FIXTURE;
        }
        m.localVariables = null;
        m.name = "apply";
        m.desc = "(DDDDDD)V";
        m.access = ACC_PUBLIC;
        var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        writer.visit(V17, ACC_PUBLIC, FIXTURE, null, "java/lang/Object", null);
        writer.visitField(ACC_PUBLIC, "f_107218_", "Z", null, null).visitEnd();
        writer.visitField(ACC_PUBLIC, "f_107215_", "D", null, null).visitEnd();
        writer.visitField(ACC_PUBLIC, "f_107217_", "D", null, null).visitEnd();
        var ctor = writer.visitMethod(ACC_PUBLIC, "<init>", "()V", null, null);
        ctor.visitCode();
        ctor.visitVarInsn(ALOAD, 0);
        ctor.visitMethodInsn(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        ctor.visitInsn(RETURN);
        ctor.visitMaxs(1, 1);
        ctor.visitEnd();
        m.accept(writer);
        writer.visitEnd();
        byte[] bytes = writer.toByteArray();
        Class<?> type = new ClassLoader() {
            Class<?> define() { return defineClass(null, bytes, 0, bytes.length); }
        }.define();
        var instance = type.getConstructor().newInstance();
        var apply = type.getMethod("apply", double.class, double.class, double.class, double.class, double.class, double.class);
        Field ground = type.getField("f_107218_"), x = type.getField("f_107215_"), z = type.getField("f_107217_");
        double[] values = {-0.0, 0.0, -0.35, 1.5, Double.MIN_VALUE, Double.NEGATIVE_INFINITY,
                Double.POSITIVE_INFINITY, Double.longBitsToDouble(0xfff8000000001234L)};
        for (double requested : values) for (double moved : values) for (double speed : values) {
            x.setDouble(instance, speed);
            z.setDouble(instance, -speed);
            apply.invoke(instance, moved, moved, -moved, requested, requested, requested);
            if (ground.getBoolean(instance) != (requested != moved && requested < 0)
                    || !same(x.getDouble(instance), requested == moved ? speed : 0.0)
                    || !same(z.getDouble(instance), requested == -moved ? -speed : 0.0))
                throw new AssertionError("Ground or velocity diverged");
        }
        System.out.println("PASS particle movement tail, raw velocities and changed layout");
    }

    private static boolean same(double a, double b) {
        return Double.doubleToRawLongBits(a) == Double.doubleToRawLongBits(b);
    }
}
