package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageEnergyPatch {
    private StorageEnergyPatch() {}

    private static final String OWNER = "dev.latvian.mods.kubejs.block.entity.EnergyStorageAttachment";

    static MixinModule module() {
        return MixinModule.forMod("kubejs_energy", "kubejs", "KubeJS Energy", "kubejs")
                .anchors(OWNER)
                .serverPatch("EnergyRecipientsMixin", "stannum.energyRecipients",
                        p -> RECIPIENTS.matches(p, OWNER), n -> RECIPIENTS.edit(n, true))
                .build();
    }

    static final Edit RECIPIENTS = (target, apply) -> {
        var tick = method(target, "serverTick", "()V");
        if (!original(tick, "c4b16d5396f826df1e2e012d")) return false;
        if (!apply) return true;
        var code = BytecodeInstructions.of(tick).code();
        int first = tick.maxLocals++;
        var insns = tick.instructions;
        var init = new InsnList();
        init.add(new InsnNode(ACONST_NULL));
        init.add(new VarInsnNode(ASTORE, first));
        init.add(new InsnNode(ACONST_NULL));
        insns.insertBefore(code[7], init);
        for (int i = 7; i <= 10; i++) insns.remove(code[i]);

        // Store the first capability separately until a second connection is found. Do not call
        // any receiver until the entire directional scan and the original division are finished.
        var append = new InsnList();
        var later = new LabelNode();
        var ready = new LabelNode();
        append.add(new VarInsnNode(ALOAD, first));
        append.add(new JumpInsnNode(IFNONNULL, later));
        append.add(new VarInsnNode(ALOAD, 6));
        append.add(new VarInsnNode(ASTORE, first));
        append.add(new JumpInsnNode(GOTO, ((JumpInsnNode) code[42]).label));
        append.add(later);
        append.add(new VarInsnNode(ALOAD, 1));
        append.add(new JumpInsnNode(IFNONNULL, ready));
        append.add(new TypeInsnNode(NEW, "java/util/ArrayList"));
        append.add(new InsnNode(DUP));
        append.add(new InsnNode(ICONST_2));
        append.add(new MethodInsnNode(INVOKESPECIAL, "java/util/ArrayList", "<init>", "(I)V", false));
        append.add(new InsnNode(DUP));
        append.add(new VarInsnNode(ASTORE, 1));
        append.add(new VarInsnNode(ALOAD, first));
        append.add(code[49].clone(null));
        append.add(new InsnNode(POP));
        append.add(ready);
        insns.insertBefore(code[47], append);
        var end = ((JumpInsnNode) code[55]).label;
        insns.set(code[53], new VarInsnNode(ALOAD, first));
        insns.remove(code[54]);
        insns.set(code[55], new JumpInsnNode(IFNULL, end));

        var size = new InsnList();
        var several = new LabelNode();
        var divide = new LabelNode();
        size.add(new VarInsnNode(ALOAD, 1));
        size.add(new JumpInsnNode(IFNONNULL, several));
        size.add(new InsnNode(ICONST_1));
        size.add(new JumpInsnNode(GOTO, divide));
        size.add(several);
        insns.insertBefore(code[62], size);
        insns.insertBefore(code[64], divide);

        var start = new InsnList();
        var many = new LabelNode();
        var consume = new LabelNode();
        start.add(new VarInsnNode(ALOAD, 1));
        start.add(new JumpInsnNode(IFNONNULL, many));
        start.add(new InsnNode(ACONST_NULL));
        start.add(new VarInsnNode(ASTORE, 3));
        start.add(new VarInsnNode(ALOAD, first));
        start.add(new VarInsnNode(ASTORE, 4));
        start.add(new JumpInsnNode(GOTO, consume));
        start.add(many);
        insns.insertBefore(code[68], start);
        insns.insertBefore(code[78], consume);
        insns.insertBefore(code[95], new VarInsnNode(ALOAD, 3));
        insns.insertBefore(code[95], new JumpInsnNode(IFNULL, end));
        tick.localVariables = null;
        return true;
    };
}
