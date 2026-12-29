package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.GameplayGuards.exact;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class GameplayLookupPatcher {
    static final String BOLTS = "io.redspace.ironsspellbooks.effect.guiding_bolt.GuidingBoltManager";
    static final String BUTTON = "net.blay09.mods.waystones.client.gui.widget.WaystoneButton";
    static final String REGISTRY = "net.minecraftforge.registries.ForgeRegistry";
    private static final String LABEL = "io/github/stannummc/stannum/compat/WaystoneDistance";
    private static final String FIELD = "stannum$distanceLabel";

    private GameplayLookupPatcher() {}

    static boolean curios(ClassNode node, boolean apply) {
        var find = method(node, "findFirstCurio", "(Ljava/util/function/Predicate;)Ljava/util/Optional;");
        var getter = method(node, "getCurios", "()Ljava/util/Map;");
        if (!original(find, "e571a5440660d625619d18a2") || !original(getter, "ca6130c28ad27aa110cd5174")) return false;
        if (!apply) return true;
        var code = of(find).code();
        var fast = new MethodNode();
        var original = new Label();
        var proceed = new Label();
        exact(fast, 0, node.name, original);
        fast.visitVarInsn(ALOAD, 0);
        fast.instructions.add(of(getter).code()[1].clone(null));
        fast.visitVarInsn(ASTORE, 2);
        exact(fast, 2, "java/util/LinkedHashMap", original);
        fast.visitVarInsn(ALOAD, 2);
        fast.visitJumpInsn(GOTO, proceed);
        fast.visitLabel(original);
        fast.instructions.add(code[0].clone(null));
        fast.instructions.add(code[1].clone(null));
        fast.visitLabel(proceed);
        // Only the wrapper changes. keySet, get and all slot callbacks keep using the initial table.
        find.instructions.insertBefore(code[0], fast.instructions);
        find.instructions.remove(code[0]);
        find.instructions.remove(code[1]);
        return true;
    }

    static boolean bolts(ClassNode node, boolean apply) {
        var tick = method(node, "serverTick", "(Lnet/minecraftforge/event/TickEvent$LevelTickEvent;)V");
        if (!original(tick, "df2979e137e676aaddbeca0a", "c5ea1a89bc705345ada47d64")) return false;
        if (!apply) return true;
        var code = of(tick).code();
        var nonEmpty = new LabelNode();
        var defer = new InsnList();
        defer.add(new InsnNode(DUP)); // size() was already called once
        defer.add(new JumpInsnNode(IFNE, nonEmpty));
        defer.add(new InsnNode(POP));
        defer.add(new InsnNode(RETURN));
        defer.add(nonEmpty);
        for (int i = 18; i <= 21; i++) {
            tick.instructions.remove(code[i]);
            defer.add(code[i]);
        }
        tick.instructions.insert(code[31], defer);
        return true;
    }

    static boolean kilometers(ClassNode node, boolean apply) {
        var render = method(node, "m_87963_", "(Lnet/minecraft/client/gui/GuiGraphics;IIF)V");
        if (!original(render, "44659c3d9180da4c18d31fb6")
                || node.fields.stream().anyMatch(f -> FIELD.equals(f.name))) return false;
        if (!apply) return true;
        var code = of(render).code();
        String desc = "L" + LABEL + ";";
        node.fields.add(new FieldNode(ACC_PRIVATE | ACC_TRANSIENT | ACC_SYNTHETIC, FIELD, desc, null, null));
        var fast = new MethodNode();
        fast.visitVarInsn(ALOAD, 0);
        fast.visitInsn(DUP);
        fast.visitFieldInsn(GETFIELD, node.name, FIELD, desc);
        fast.visitVarInsn(ILOAD, 6);
        fast.visitMethodInsn(INVOKESTATIC, LABEL, "label", "(" + desc + "I)" + desc, false);
        fast.visitInsn(DUP_X1);
        fast.visitFieldInsn(PUTFIELD, node.name, FIELD, desc);
        fast.visitMethodInsn(INVOKEVIRTUAL, LABEL, "text", "()Ljava/lang/String;", false);
        render.instructions.insertBefore(code[51], fast.instructions);
        for (int i = 51; i <= 69; i++) render.instructions.remove(code[i]);
        return true;
    }

    static boolean registryCompatible(BytecodeProbe p) {
        return registry(p.findClass(REGISTRY), false) && original(method(p.findClass(REGISTRY + "$OverrideOwner"),
                "key", "()Lnet/minecraft/resources/ResourceKey;"), "101621bbec13d9698dc67a21");
    }

    static boolean registry(ClassNode node, boolean apply) {
        var m = method(node, "getResourceKey", "(Ljava/lang/Object;)Ljava/util/Optional;");
        if (!original(m, "b7a0fbdbce9b75c878bf786f")) return false;
        if (!apply) return true;
        var code = of(m).code();
        var mapped = new LabelNode();
        var direct = new InsnList();
        direct.add(code[7].clone(null)); // retain linkage of the non-capturing owner key accessor
        direct.add(new InsnNode(POP));
        direct.add(new InsnNode(DUP));
        direct.add(new JumpInsnNode(IFNULL, mapped));
        direct.add(new MethodInsnNode(INVOKEVIRTUAL, node.name + "$OverrideOwner", "key",
                "()Lnet/minecraft/resources/ResourceKey;", false));
        direct.add(mapped);
        m.instructions.insertBefore(code[6], direct);
        m.instructions.remove(code[7]);
        m.instructions.remove(code[8]);
        return true;
    }
}
