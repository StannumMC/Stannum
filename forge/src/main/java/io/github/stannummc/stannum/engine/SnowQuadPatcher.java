package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static io.github.stannummc.stannum.engine.GameplayMixinModules.type;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class SnowQuadPatcher {
    private static final String CLIENT = "com.teamtea.eclipticseasons.client.";
    static final String LEGACY = CLIENT + "model.QuadFixer";
    static final String CURRENT = CLIENT + "model.bakequad.QuadFixer";
    static final String MODEL = CLIENT + "core.ModelManager";
    static final String EXTRA = CLIENT + "core.ExtraModelManager";
    static final String QUAD = "net/minecraft/client/renderer/block/model/BakedQuad";
    private static final String DIRECTION = "Lnet/minecraft/core/Direction;";
    private static final String FACE = "L" + QUAD + ";";
    private static final String HOOK = "io/github/stannummc/stannum/compat/SnowQuads";
    private static final String MARKER = HOOK + "$PlainQuad";
    private static final String PARAMETERS = "Lnet/minecraft/client/resources/model/BakedModel;"
            + "Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/core/BlockPos;" + DIRECTION + "Lnet/minecraft/util/RandomSource;JLjava/util/List;)Ljava/util/List;";

    private SnowQuadPatcher() {}

    static boolean compatible(BytecodeProbe p) {
        return quad(p.findClass(QUAD.replace('/', '.')), false)
                && (fixer(p.findClass(LEGACY), false) || fixer(p.findClass(CURRENT), false));
    }

    static boolean quad(ClassNode node, boolean apply) {
        if (!original(method(node, "m_111303_", "()[I"), "19002bbdb7389d5a5950a18c")
                || !original(method(node, "m_111306_", "()" + DIRECTION), "c23589a222e70c396c1afd6b")
                || node.interfaces.contains(MARKER)) return false;
        if (apply) node.interfaces.add(MARKER);
        return true;
    }

    static boolean fixer(ClassNode node, boolean apply) {
        var m = method(node, "fixQuadCTM", "(Ljava/util/ArrayList;)Ljava/util/ArrayList;");
        if (!original(m, "0b156e7e04a18ab5a56ac924", "631d3e3f724d4a645957bb20")
                || !original(method(node, "cover", "(" + FACE + FACE + ")Z"),
                        "87d14fde11985ed54f47f8ca", "a05dfd693a3b52813fce1cdb")
                || !original(method(node, "getMinValue", "([II)F"), "5dd70f9d6244612ddc34bbd0", "27f2dc4a8ec43f28056ca7ed")
                || !original(method(node, "getMaxValue", "([II)F"), "7cf1e1d33618104608473b76", "03f8281ed0e41027f4677584")
                || !axis(node, "getMinX", "a7139d2de804dc7d0926732e", "1a36fd7e6816786d6eec6297")
                || !axis(node, "getMinY", "b00a12c4e0e3593a953b5e31", "0f96a1d3212368eae23a2045")
                || !axis(node, "getMinZ", "6a7e4bebac09fba99a9cfdd7", "8a4246b9e3f96adc86b6b797")
                || !axis(node, "getMaxX", "1df2f442d6d4f17ab4452367", "4f961c9c6b319e5cae74eb2c")
                || !axis(node, "getMaxY", "ecf36105da9ef87e155e7b39", "206e645839a62550e918328f")
                || !axis(node, "getMaxZ", "3d1b918aaefe987cb1de90bb", "90432adf21c1424fe7a78021")) return false;
        if (!apply) return true;
        var code = of(m).code();
        int slot = m.maxLocals++;
        var init = new MethodNode();
        init.visitVarInsn(ALOAD, 0);
        init.visitFieldInsn(GETSTATIC, node.name, "posIndex", "I");
        init.visitFieldInsn(GETSTATIC, node.name, "vertice_Space", "I");
        init.visitMethodInsn(INVOKESTATIC, HOOK, "bounds", "(Ljava/util/ArrayList;II)[F", false);
        init.visitVarInsn(ASTORE, slot);
        m.instructions.insert(code[20], init.instructions);
        var choose = new MethodNode();
        Label normal = new Label(), end = new Label();
        choose.visitVarInsn(ALOAD, slot);
        choose.visitJumpInsn(IFNULL, normal);
        choose.visitVarInsn(ALOAD, slot);
        choose.visitVarInsn(ILOAD, 5);
        choose.visitVarInsn(ILOAD, 2);
        choose.visitMethodInsn(INVOKESTATIC, HOOK, "covers", "(" + FACE + FACE + "[FII)Z", false);
        choose.visitJumpInsn(GOTO, end);
        choose.visitLabel(normal);
        choose.instructions.add(code[46].clone(null));
        choose.visitLabel(end);
        m.instructions.insertBefore(code[46], choose.instructions);
        m.instructions.remove(code[46]);
        m.maxStack = Math.max(m.maxStack, 5);
        return true;
    }

    private static boolean axis(ClassNode node, String name, String old, String current) {
        return original(method(node, name, "(" + FACE + ")F"), old, current);
    }

    // The older ModelManager can already have our HEAD shortcut. Match the local copy, all
    // reads and both back edges, independently of instructions preceding that copy.
    static boolean manager(ClassNode node, boolean apply) {
        if (node == null) return false;
        boolean old = node.name.equals(MODEL.replace('.', '/'));
        String context = old ? "" : "Lcom/teamtea/eclipticseasons/client/core/ExtraRendererContext;";
        var m = method(node, "cancelTop", "(" + context + PARAMETERS);
        var init = uniqueCall(m, INVOKESPECIAL, "java/util/ArrayList", "<init>", "(Ljava/util/Collection;)V");
        if (init == null || (!apply && !original(m, "1fe45a64d73d9015715ae679", "a58f5c12ca917409762ec39c"))) return false;
        var b = of(m);
        var code = b.code();
        int i = index(code, init) - 3, list = old ? 8 : 9, pos = list + 3, quad = pos + 1;
        if (!b.matches(i, List.of(type(NEW, "java/util/ArrayList"), opcode(DUP), variable(ALOAD, list),
                n -> n == init, variable(ASTORE, list), opcode(ICONST_0), variable(ISTORE, pos)))
                || !b.matches(i + 7, List.of(variable(ILOAD, pos), variable(ALOAD, list),
                member(INVOKEINTERFACE, "java/util/List", "size", "()I"), opcode(IF_ICMPGE)))
                || !b.matches(i + 11, List.of(variable(ALOAD, list), variable(ILOAD, pos),
                member(INVOKEINTERFACE, "java/util/List", "get", "(I)Ljava/lang/Object;"),
                type(CHECKCAST, QUAD), variable(ASTORE, quad), variable(ALOAD, quad),
                member(INVOKEVIRTUAL, QUAD, "m_111306_", "()" + DIRECTION),
                member(GETSTATIC, "net/minecraft/core/Direction", "UP", DIRECTION), opcode(IF_ACMPNE)))
                || !b.matches(i + 20, List.of(variable(ALOAD, list), variable(ILOAD, pos),
                member(INVOKEINTERFACE, "java/util/List", "remove", "(I)Ljava/lang/Object;"), opcode(POP),
                n -> n instanceof IincInsnNode step && step.var == pos && step.incr == -1))
                || !b.matches(i + 25, List.of(n -> n instanceof IincInsnNode step && step.var == pos && step.incr == 1,
                opcode(GOTO))) || !b.jumpsTo(i + 10, i + 27) || !b.jumpsTo(i + 19, i + 25)
                || !b.jumpsTo(i + 26, i + 7)) return false;
        if (!apply) return true;
        var branch = new MethodNode();
        branch.visitVarInsn(ALOAD, list);
        branch.visitMethodInsn(INVOKESTATIC, HOOK, "compact", "(Ljava/util/List;)Z", false);
        branch.instructions.add(new JumpInsnNode(IFNE, ((JumpInsnNode) code[i + 10]).label));
        m.instructions.insert(code[i + 4], branch.instructions);
        return true;
    }
}
