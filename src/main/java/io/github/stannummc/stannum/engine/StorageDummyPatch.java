package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageDummyPatch {
    private StorageDummyPatch() {}

    private static final String DUMMY = "net.mehvahdjukaar.dummmmmmy.common.TargetDummyEntity";

    static MixinModule module() {
        return MixinModule.forMod("dummmmmmy", "dummmmmmy", "Target Dummy", "dummmmmmy")
                .anchors(DUMMY)
                .optInServerPatch("CombatMessageMixin", "stannum.dummyCombatMessage", p -> {
                    if (!MESSAGE.matches(p, DUMMY)) return false;
                    boolean neo = p.findClass(DUMMY).version >= V21;
                    return original(method(p.findClass("net.minecraft.network.chat.Component"),
                                    neo ? "translatable" : "m_237110_",
                                    "(Ljava/lang/String;[Ljava/lang/Object;)Lnet/minecraft/network/chat/MutableComponent;"),
                            neo ? "f7a1dc99b1d1b4e5554fada6" : "0d02e1a91a2b2da1717c25c5");
                }, n -> MESSAGE.edit(n, true))
                .build();
    }

    static final Edit MESSAGE = (target, apply) -> {
        var message = method(target, "showDpsMessageTo", "(Lnet/minecraft/server/level/ServerPlayer;FFFZ)V");
        if (!original(message, "9c67e904b5d99dd32f74f887", "a89b95c826aedfb53cea5d29")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(message).code();
            for (int start : new int[]{36, 48}) {
                var used = new LabelNode();
                var store = new LabelNode();
                var skip = new InsnList();
                // The public DecimalFormat is shared and mutable. Still format both values in
                // order and only skip creating the unused component and its argument array.
                skip.add(code[start + 6].clone(null));
                skip.add(new InsnNode(FCONST_0));
                skip.add(new InsnNode(FCMPL));
                skip.add(new JumpInsnNode(IFGT, used));
                for (int i = start + 5; i <= start + 8; i++) skip.add(code[i].clone(null));
                skip.add(new InsnNode(POP));
                skip.add(new InsnNode(ACONST_NULL));
                skip.add(new JumpInsnNode(GOTO, store));
                skip.add(used);
                message.instructions.insertBefore(code[start], skip);
                message.instructions.insertBefore(code[start + 11], store);
            }
        }
        return true;
    };
}
