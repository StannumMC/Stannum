package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;

final class ComboModules {
    private static final String ATTACK = "net/bettercombat/api/WeaponAttributes$Attack";
    private static final String ARRAY = "[L" + ATTACK + ";";
    private static final String TEST = "stannum$unconditionalCombo";

    private ComboModules() {}

    static MixinModule betterCombat() {
        var combo = new RenderTarget("net.bettercombat.logic.PlayerAttackHelper", ComboModules::select);
        return MixinModule.forMod("bettercombat_combo", "bettercombat", "Better Combat combos", "bettercombat")
                .anchors(combo.owner())
                .optInServerPatch("UnconditionalComboMixin", "stannum.unconditionalCombo", p -> {
                    var attack = p.findClass(ATTACK.replace('/', '.'));
                    return attack != null && (attack.access & ACC_FINAL) != 0
                            && RenderTarget.method(attack, "conditions", "()[Lnet/bettercombat/api/WeaponAttributes$Condition;",
                            "5182724dcba0ef6db1b5ee8008c7e7431d3a1d3a1e8a118a58ca5033e83f9fc5") != null && combo.matches(p);
                }, combo::patch)
                .build();
    }

    private static Runnable select(ClassNode node) {
        if (node.methods.stream().anyMatch(m -> TEST.equals(m.name))
                || !RenderWorkModules.body(node, "selectAttack,lambda$selectAttack$0,lambda$selectAttack$1",
                "e325d5ad1042eafd4530e3e700797b0ba3a603f4a8169587effbb0c6a9295d9e")) return null;
        var method = node.methods.stream().filter(m -> "selectAttack".equals(m.name)).findFirst().orElseThrow();
        return () -> {
            var code = BytecodeInstructions.of(method).code();
            var test = buildTest();
            node.methods.add(test);
            var skip = new InsnList();
            var select = new LabelNode();
            skip.add(new VarInsnNode(ALOAD, 4));
            skip.add(new MethodInsnNode(INVOKESTATIC, node.name, TEST, test.desc, false));
            skip.add(new JumpInsnNode(IFNE, select));
            method.instructions.insertBefore(code[3], skip);
            method.instructions.insertBefore(code[13], select);
            var selected = RenderTarget.frame(method, INTEGER, "net/bettercombat/api/WeaponAttributes",
                    "net/minecraft/world/entity/player/Player", INTEGER, ARRAY);
            // The old first frame appended the attack array. It is already in the new jump target's locals.
            for (var op : method.instructions) {
                if (op instanceof FrameNode frame) {
                    if (frame.type == F_APPEND) method.instructions.set(frame, new FrameNode(F_SAME, 0, null, 0, null));
                    break;
                }
            }
            method.instructions.insert(select, selected);
        };
    }

    // Generated on the target so the optional Attack class is never resolved during module discovery.
    private static MethodNode buildTest() {
        var method = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, TEST, "(" + ARRAY + ")Z", null, null);
        var fail = new LabelNode();
        var check = new LabelNode();
        var pass = new LabelNode();
        var advance = new LabelNode();
        var code = method.instructions;
        code.add(new InsnNode(ICONST_0));
        code.add(new VarInsnNode(ISTORE, 1));
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new JumpInsnNode(IFNULL, fail));
        code.add(check);
        code.add(new FrameNode(F_APPEND, 1, new Object[]{INTEGER}, 0, null));
        code.add(new VarInsnNode(ILOAD, 1));
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new InsnNode(ARRAYLENGTH));
        code.add(new JumpInsnNode(IF_ICMPGE, pass));
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new VarInsnNode(ILOAD, 1));
        code.add(new InsnNode(AALOAD));
        code.add(new VarInsnNode(ASTORE, 2));
        code.add(new VarInsnNode(ALOAD, 2));
        code.add(new JumpInsnNode(IFNULL, fail));
        code.add(new VarInsnNode(ALOAD, 2));
        code.add(new MethodInsnNode(INVOKEVIRTUAL, ATTACK, "conditions",
                "()[Lnet/bettercombat/api/WeaponAttributes$Condition;", false));
        code.add(new VarInsnNode(ASTORE, 2));
        code.add(new VarInsnNode(ALOAD, 2));
        code.add(new JumpInsnNode(IFNULL, advance));
        code.add(new VarInsnNode(ALOAD, 2));
        code.add(new InsnNode(ARRAYLENGTH));
        code.add(new JumpInsnNode(IFNE, fail));
        code.add(advance);
        code.add(new FrameNode(F_SAME, 0, null, 0, null));
        code.add(new IincInsnNode(1, 1));
        code.add(new JumpInsnNode(GOTO, check));
        code.add(fail);
        code.add(new FrameNode(F_SAME, 0, null, 0, null));
        code.add(new InsnNode(ICONST_0));
        code.add(new InsnNode(IRETURN));
        code.add(pass);
        code.add(new FrameNode(F_SAME, 0, null, 0, null));
        code.add(new InsnNode(ICONST_1));
        code.add(new InsnNode(IRETURN));
        method.maxLocals = 3;
        method.maxStack = 2;
        return method;
    }
}
