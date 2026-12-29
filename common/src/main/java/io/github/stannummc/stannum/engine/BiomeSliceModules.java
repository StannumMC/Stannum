package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.RenderTarget.method;
import static org.objectweb.asm.Opcodes.*;

final class BiomeSliceModules {
    private static final String RESOLVER = "Lnet/minecraft/world/level/ColorResolver;";
    private static final String MAP = "Lit/unimi/dsi/fastutil/objects/Reference2ReferenceOpenHashMap;";
    private static final String LOOKUP = "stannum$readSlices";

    private BiomeSliceModules() {}

    static RenderTarget target(String owner, String constructor, String get, String init) {
        return new RenderTarget(owner, node -> {
            if (node.methods.stream().anyMatch(m -> LOOKUP.equals(m.name))
                    || node.fields.stream().noneMatch(f -> "slices".equals(f.name) && MAP.equals(f.desc)
                    && (f.access & (ACC_PRIVATE | ACC_FINAL | ACC_STATIC)) == (ACC_PRIVATE | ACC_FINAL))) return null;
            String slice = node.name.substring(0, node.name.lastIndexOf('/')) +
                    (owner.endsWith("LevelColorCache") ? "/LevelBiomeSlice" : "/BiomeSlice");
            if (method(node, "<init>", "(L" + slice + ";I)V", constructor) == null
                    || method(node, "initializeSlices", "(" + RESOLVER + ")V", init) == null) return null;
            for (var m : node.methods) {
                if (!m.name.equals("getColor") || !m.desc.equals("(" + RESOLVER + "III)I") || !m.tryCatchBlocks.isEmpty()) continue;
                var view = BytecodeInstructions.of(m);
                int offset = view.code().length - (owner.endsWith("LevelColorCache") ? 71 : 65);
                if (offset < 0) return null;
                if (offset > 0) {
                    // Accept only Stannum's already-installed uniform callback, and recheck the entire tail.
                    boolean direct = false;
                    for (int i = 0; i < offset; i++) {
                        if (view.code()[i] instanceof MethodInsnNode call && call.owner.equals(node.name)
                                && call.name.equals("stannum$tryFastUniformColor")) direct = true;
                    }
                    if (!direct) return null;
                    var copy = new MethodNode();
                    m.accept(copy);
                    var start = BytecodeInstructions.of(copy).code()[offset];
                    while (start.getPrevious() != null) copy.instructions.remove(start.getPrevious());
                    if (!get.equals(NativeKernelPatcher.shape(node, copy))) return null;
                } else if (!get.equals(NativeKernelPatcher.shape(node, m))) return null;
                return () -> weave(node, m, view.code(), offset + 30);
            }
            return null;
        });
    }

    private static void weave(ClassNode node, MethodNode original, AbstractInsnNode[] code, int i) {
        var helper = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC, LOOKUP, "(" + RESOLVER + ")Ljava/lang/Object;", null, null);
        var out = helper.instructions;
        var absent = new LabelNode();
        var known = new LabelNode();
        for (int k = 0; k < 3; k++) out.add(code[i + k].clone(null));
        out.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/embeddium/BiomeSlices",
                "lookup", "(" + MAP + "Ljava/lang/Object;)Ljava/lang/Object;", false));
        out.add(new InsnNode(DUP));
        out.add(new JumpInsnNode(IFNULL, absent));
        out.add(new InsnNode(ARETURN));
        out.add(absent);
        out.add(new FrameNode(F_SAME1, 0, null, 1, new Object[]{"java/lang/Object"}));
        out.add(new InsnNode(POP));
        // On a miss (including a mapped null), perform the original containsKey, initialization and get.
        for (int k = 0; k < 12; k++) {
            if (k == 8) {
                out.add(known);
                out.add(new FrameNode(F_SAME, 0, null, 0, null));
            }
            out.add(k == 4 ? new JumpInsnNode(IFNE, known) : code[i + k].clone(null));
        }
        out.add(new InsnNode(ARETURN));
        helper.maxStack = 2;
        helper.maxLocals = 2;
        node.methods.add(helper);
        // Preserve the original empty-stack frame immediately before the final lookup.
        for (int k = 0; k < 8; k++) original.instructions.remove(code[i + k]);
        original.instructions.remove(code[i + 9]);
        original.instructions.set(code[i + 11], new MethodInsnNode(INVOKESPECIAL, node.name, LOOKUP, helper.desc, false));
    }
}
