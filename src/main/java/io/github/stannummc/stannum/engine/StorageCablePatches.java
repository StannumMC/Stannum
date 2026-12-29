package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageCablePatches {
    private StorageCablePatches() {}

    private static final String TILE = "owmii.powah.block.cable.CableTile";
    private static final String NET = "owmii.powah.block.cable.CableNet";
    private static final String FORGE = "owmii.powah.forge.block.ForgeCableTile";
    private static final String BRIDGE = "io/github/stannummc/stannum/compat/storage/CableViews";
    private static final String VIEWS = "stannum$receivingCables";
    private static final String ITERABLE = "()Ljava/lang/Iterable;";
    private static final String PAIR = "(Ljava/lang/Iterable;Ljava/lang/Iterable;)";

    static MixinModule module() {
        return MixinModule.forMod("powah", "powah", "Powah", "powah")
                .anchors(TILE)
                .serverPatch("CableViewsMixin", "stannum.cableViews", StorageCablePatches::supported,
                        n -> PRODUCER.edit(n, true))
                .serverPatch("CableReceiverMixin", "stannum.cableViews", StorageCablePatches::supported,
                        n -> RECEIVER.edit(n, true)).build();
    }

    private static boolean supported(BytecodeProbe p) {
        var net = p.findClass(NET);
        if (!original(method(net, "<init>", "(Ljava/util/List;)V"), "dbeb96e1c9244cd81a403554")
                || !original(method(net, "calculateNetwork", "(Lowmii/powah/block/cable/CableTile;)V"),
                        "25a4bf4fa571c2be33e2b698", "c11751423dd62d22f2c4a8c4")) return false;
        return PRODUCER.matches(p, TILE) && RECEIVER.matches(p, p.findClass(TILE).version >= V21 ? TILE : FORGE);
    }

    static final Edit PRODUCER = (target, apply) -> {
        var views = method(target, "getCables", ITERABLE);
        if (method(target, VIEWS, ITERABLE) != null || target.interfaces.contains(BRIDGE)
                || !original(views, "9321bfb61b8d695183103241")) return false;
        if (apply) {
            var pair = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, VIEWS, ITERABLE, null, null);
            views.accept(pair);
            var code = BytecodeInstructions.of(pair).code();
            var guard = new InsnList();
            var original = new LabelNode();
            guard.add(new InsnNode(DUP2));
            guard.add(new MethodInsnNode(INVOKESTATIC, BRIDGE, "standard", PAIR + "Z", true));
            guard.add(new JumpInsnNode(IFEQ, original));
            guard.add(new MethodInsnNode(INVOKESTATIC, BRIDGE, "once", PAIR + "Ljava/lang/Iterable;", true));
            guard.add(new InsnNode(ARETURN));
            guard.add(original);
            pair.instructions.insertBefore(code[31], guard);
            pair.maxStack = Math.max(pair.maxStack, 4);
            target.interfaces.add(BRIDGE);
            target.methods.add(pair);
        }
        return true;
    };

    static final Edit RECEIVER = (target, apply) -> {
        boolean neo = target.name.equals(TILE.replace('.', '/'));
        var receive = method(target, "receiveEnergy", "(JZLnet/minecraft/core/Direction;)J");
        if (!original(receive, neo ? "c930762fd58b1f146e41b56b" : "c2f8457b66f49e838ff33ff1")
                || (!neo && (!target.superName.equals(TILE.replace('.', '/'))
                || method(target, "getCables", ITERABLE) != null))) return false;
        if (apply) {
            var code = BytecodeInstructions.of(receive).code();
            int call = neo ? 23 : 20;
            var fallback = new LabelNode();
            var ready = new LabelNode();
            var select = new InsnList();
            select.add(new InsnNode(DUP));
            select.add(new TypeInsnNode(INSTANCEOF, BRIDGE));
            select.add(new JumpInsnNode(IFEQ, fallback));
            select.add(new InsnNode(DUP));
            select.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
            select.add(new LdcInsnNode(Type.getObjectType(target.name)));
            select.add(new JumpInsnNode(IF_ACMPNE, fallback));
            select.add(new TypeInsnNode(CHECKCAST, BRIDGE));
            select.add(new MethodInsnNode(INVOKEINTERFACE, BRIDGE, VIEWS, ITERABLE, true));
            select.add(new JumpInsnNode(GOTO, ready));
            select.add(fallback);
            receive.instructions.insertBefore(code[call], select);
            receive.instructions.insert(code[call], ready);
        }
        return true;
    };
}
