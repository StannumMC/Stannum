package io.github.stannummc.stannum.startup;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.Map;

import static org.objectweb.asm.Opcodes.*;

final class ForgeScanPatch {
    static final String CLASS_NAME = "net.minecraftforge.fml.loading.moddiscovery.Scanner";
    static final String INTERNAL_NAME = CLASS_NAME.replace('.', '/');
    private static final String PACKAGE = "net/minecraftforge/fml/loading/moddiscovery/";
    private static final Map<String, String> VISITORS = Map.of(
            "ModAnnotationVisitor", "ca2709bc5f2600c42b0d81b9f198a1c092717c5b55fe8e523f251c904c706770",
            "ModClassVisitor", "2cc136e59c29f46e94d96c51dfd906895a95bee58a578fe471827356a6c394ed",
            "ModFieldVisitor", "4fdf5a94c36da3ca8256691763beadf80d1b9f64f9401e30737ee3d65ad1b240",
            "ModAnnotation", "18866776d6eb2e5fca6bffaea8439e1046096496193247d939b61fd7cbd7989e",
            "ModMethodVisitor", "41d1c57d9712adbf532727b525f47ed3dbe3496b9036271d48b8fd76831bc370");

    private ForgeScanPatch() {}

    static boolean apply(ClassNode node, Module module) throws Exception {
        // This visitor family records class, field and method metadata and has no code-level callbacks.
        for (var visitor : VISITORS.entrySet()) {
            if (!VerifiedClass.matches(module, PACKAGE + visitor.getKey(), visitor.getValue())) return false;
        }
        for (var method : node.methods) {
            if (!method.name.equals("fileVisitor")
                    || !method.desc.equals("(Ljava/nio/file/Path;Lnet/minecraftforge/forgespi/language/ModFileScanData;)V")) continue;
            AbstractInsnNode flags = null;
            for (var insn : method.instructions) {
                if (!call(insn, "org/objectweb/asm/ClassReader", "accept", "(Lorg/objectweb/asm/ClassVisitor;I)V")) continue;
                AbstractInsnNode candidate = previous(insn);
                AbstractInsnNode visitor = previous(candidate);
                AbstractInsnNode reader = previous(visitor);
                if (flags != null || candidate == null || candidate.getOpcode() != ICONST_0
                        || !loads(visitor, 4) || !loads(reader, 5)) return false;
                flags = candidate;
            }
            if (flags == null) return false;
            method.instructions.set(flags, new InsnNode(ICONST_0 + ClassReader.SKIP_CODE));
            return true;
        }
        return false;
    }

    private static AbstractInsnNode previous(AbstractInsnNode node) {
        if (node == null) return null;
        do { node = node.getPrevious(); } while (node != null && node.getOpcode() < 0);
        return node;
    }

    private static boolean loads(AbstractInsnNode insn, int index) {
        return insn instanceof VarInsnNode variable && variable.getOpcode() == ALOAD && variable.var == index;
    }

    private static boolean call(AbstractInsnNode insn, String owner, String name, String desc) {
        return insn instanceof MethodInsnNode method && method.getOpcode() == INVOKEVIRTUAL
                && method.owner.equals(owner) && method.name.equals(name) && method.desc.equals(desc);
    }
}
