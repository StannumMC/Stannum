package io.github.stannummc.stannum.startup;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

import static org.objectweb.asm.Opcodes.*;

final class MixinOpcodePatch {
    static final String CLASS_NAME = "org.spongepowered.asm.util.Bytecode";
    static final String INTERNAL_NAME = CLASS_NAME.replace('.', '/');
    // Mixin 0.8.5 (Forge), 0.8.7 (Fabric forks 0.15.2 and 0.16.4 on NeoForge).
    private static final java.util.Set<String> ORIGINALS = java.util.Set.of(
            "4e1778d03277fd62bde5fce2d65932922f8cb710926a0ecb94393f3a7d2dfb47",
            "f739f2b50dc1deb178df4cd16a977808795d965a0fe0118a5af233f5db8abe37",
            "7d09e6f007a2ffb7ed3cb4e67d044b2941b7e6521c5ae70a7527391a20ee1c0f");
    private static final String FIRST = "UNINITIALIZED_THIS";

    private MixinOpcodePatch() {}

    static boolean apply(ClassNode node, Module module, ClassLoader loader) throws Exception {
        if (!ORIGINALS.contains(VerifiedClass.hash(module, INTERNAL_NAME))) return false;
        for (var method : node.methods) {
            if (!method.name.equals("getOpcodeName") || !method.desc.equals("(I)Ljava/lang/String;")) continue;
            var code = Arrays.stream(method.instructions.toArray()).filter(insn -> insn.getOpcode() >= 0)
                    .toArray(AbstractInsnNode[]::new);
            if (code.length != 5 || !(code[0] instanceof VarInsnNode input) || input.getOpcode() != ILOAD || input.var != 0
                    || !(code[1] instanceof LdcInsnNode marker) || !FIRST.equals(marker.cst)
                    || code[2].getOpcode() != ICONST_1
                    || !(code[3] instanceof MethodInsnNode original) || original.getOpcode() != INVOKESTATIC
                    || !original.owner.equals(INTERNAL_NAME) || !original.name.equals("getOpcodeName")
                    || !original.desc.equals("(ILjava/lang/String;I)Ljava/lang/String;")
                    || code[4].getOpcode() != ARETURN) return false;

            Map<Integer, String> names = opcodeNames(Class.forName("org.objectweb.asm.Opcodes", false, loader));
            if (names.isEmpty()) return false;
            InsnList lookup = new InsnList();
            LabelNode fallback = new LabelNode();
            int[] opcodes = new int[names.size()];
            LabelNode[] matches = new LabelNode[names.size()];
            int index = 0;
            for (int opcode : names.keySet()) {
                opcodes[index] = opcode;
                matches[index++] = new LabelNode();
            }
            lookup.add(new VarInsnNode(ILOAD, 0));
            lookup.add(new LookupSwitchInsnNode(fallback, opcodes, matches));
            for (int i = 0; i < opcodes.length; i++) {
                lookup.add(matches[i]);
                lookup.add(frame());
                lookup.add(new LdcInsnNode(names.get(opcodes[i])));
                lookup.add(new InsnNode(ARETURN));
            }
            lookup.add(fallback);
            lookup.add(frame());
            method.instructions.insert(lookup);
            return true;
        }
        return false;
    }

    static Map<Integer, String> opcodeNames(Class<?> opcodes) throws IllegalAccessException {
        Map<Integer, String> names = new TreeMap<>();
        boolean instructions = false;
        // Mixin selects the first matching int from this boundary in ASM's declared fields.
        for (var field : opcodes.getDeclaredFields()) {
            if (FIRST.equals(field.getName())) instructions = true;
            if (!instructions || field.getType() != int.class) continue;
            int opcode = field.getInt(null);
            if (opcode > 0 && opcode <= 255) names.putIfAbsent(opcode, field.getName());
        }
        return names;
    }

    private static FrameNode frame() {
        return new FrameNode(F_NEW, 1, new Object[]{INTEGER}, 0, null);
    }
}
