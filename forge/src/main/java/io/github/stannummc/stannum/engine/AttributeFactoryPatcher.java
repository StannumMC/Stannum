package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

/** Opt-in for frequently accessed attribute maps. A never-read table retains one extra reference. */
final class AttributeFactoryPatcher {
    static final String EVENTS = "com.bobmowzie.mowziesmobs.server.ServerEventHandler";
    static final String TARGET = "net.minecraft.world.entity.ai.attributes.AttributeMap";
    private static final String FACTORY = "stannum$attributeFactory";
    private static final String FUNCTION = "Ljava/util/function/Function;";
    private static final String ATTRIBUTE = "Lnet/minecraft/world/entity/ai/attributes/Attribute";
    private static final String LOOKUP = "(" + ATTRIBUTE + ";)" + ATTRIBUTE + "Instance;";

    private AttributeFactoryPatcher() {}

    static boolean edit(ClassNode node, boolean apply) {
        var m = method(node, "m_22146_", LOOKUP);
        // SRG and the merged npefix check. The null-supplier callback always executes first.
        if (!original(m, "21bfd1825664aa05c2d94c3f", "234a17a05dca4ff2d24f7d14")
                || !TARGET.equals(node.name.replace('/', '.'))
                || !original(method(node, "m_22187_", LOOKUP), "bbc2a134f172d158706771c4")
                || node.fields.stream().anyMatch(f -> FACTORY.equals(f.name))) return false;
        if (!apply) return true;
        var code = of(m).code();
        var indy = code[code.length - 4];
        int map = m.maxLocals++;
        var store = new InsnList();
        store.add(new InsnNode(DUP));
        store.add(new VarInsnNode(ASTORE, map));
        m.instructions.insert(code[code.length - 7], store);

        node.fields.add(new FieldNode(ACC_PRIVATE | ACC_TRANSIENT | ACC_VOLATILE | ACC_SYNTHETIC, FACTORY, FUNCTION, null, null));
        var original = new LabelNode();
        var done = new LabelNode();
        var fast = new InsnList();
        // Capture the actual Map from the stack. A custom Map can observe callback identity.
        fast.add(new VarInsnNode(ALOAD, map));
        fast.add(new JumpInsnNode(IFNULL, original));
        fast.add(new VarInsnNode(ALOAD, map));
        fast.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
        fast.add(new LdcInsnNode(Type.getObjectType("java/util/HashMap")));
        fast.add(new JumpInsnNode(IF_ACMPNE, original));
        // A cloned subclass could hold a factory bound to the source instance.
        fast.add(new InsnNode(DUP));
        fast.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
        fast.add(new LdcInsnNode(Type.getObjectType(node.name)));
        fast.add(new JumpInsnNode(IF_ACMPNE, original));
        fast.add(new FieldInsnNode(GETFIELD, node.name, FACTORY, FUNCTION));
        fast.add(new InsnNode(DUP));
        fast.add(new JumpInsnNode(IFNONNULL, done));
        fast.add(new InsnNode(POP));
        fast.add(new VarInsnNode(ALOAD, 0));
        fast.add(indy.clone(null));
        fast.add(new InsnNode(DUP));
        fast.add(new VarInsnNode(ALOAD, 0));
        fast.add(new InsnNode(SWAP));
        fast.add(new FieldInsnNode(PUTFIELD, node.name, FACTORY, FUNCTION));
        fast.add(new JumpInsnNode(GOTO, done));
        fast.add(original);
        m.instructions.insertBefore(indy, fast);
        m.instructions.insert(indy, done);
        m.maxStack = Math.max(m.maxStack, 5);
        return true;
    }
}
