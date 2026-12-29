package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.method;
import static io.github.stannummc.stannum.engine.BytecodeMatch.original;
import static org.objectweb.asm.Opcodes.*;

final class SnapshotPatcher {
    private static final String ACCESS = "io/github/stannummc/stannum/compat/EmptySnapshot";
    private static final String SOURCE = "stannum$snapshotSource";
    private static final String PACKAGE = "com/illusivesoulworks/polymorph/common/capability/";
    private static final String DATA = PACKAGE + "AbstractRecipeData";
    private static final String BLOCK = PACKAGE + "AbstractBlockEntityRecipeData";
    private static final String HIGHLIGHTED = PACKAGE + "AbstractHighlightedRecipeData";
    private static final String FURNACE = PACKAGE + "FurnaceRecipeData";

    private SnapshotPatcher() {}

    static MixinModule recipes(boolean forge) {
        var builder = MixinModule.forMod("polymorph_empty", "polymorph", "Polymorph furnace listeners", "polymorph")
                .anchors(DATA.replace('/', '.'), FURNACE.replace('/', '.'));
        String key = "stannum.furnaceListenerSnapshot";
        if (forge) {
            builder.serverPatch("FurnaceListenerMapMixin", key, p -> matches(p, true),
                    c -> listenerMap(c, true, true));
        }
        return builder.serverPatch("RecipeBroadcastMixin", key, p -> matches(p, forge),
                c -> broadcast(c, forge, true)).build();
    }

    private static boolean matches(BytecodeProbe probe, boolean forge) {
        if (probe.findMod("fastsuite") != null) return false;
        var furnace = probe.findClass(FURNACE);
        var block = probe.findClass(BLOCK);
        if (forge) {
            var highlighted = probe.findClass(HIGHLIGHTED);
            if (highlighted == null || !BLOCK.equals(highlighted.superName)
                    || highlighted.methods.stream().anyMatch(m -> m.name.equals("getListeners"))) return false;
        }
        return furnace != null && (forge ? HIGHLIGHTED : BLOCK).equals(furnace.superName)
                && block != null && DATA.equals(block.superName)
                && furnace.methods.stream().noneMatch(m -> m.name.equals("getListeners"))
                && (forge ? listenerMap(block, true, false)
                        : block.methods.stream().noneMatch(m -> m.name.equals("getListeners")))
                && broadcast(probe.findClass(DATA), forge, false);
    }

    private static boolean listenerMap(ClassNode c, boolean forge, boolean apply) {
        return c != null && (forge ? BLOCK : DATA).equals(c.name)
                && original(method(c, "<init>", forge ? "(Lnet/minecraft/world/level/block/entity/BlockEntity;)V"
                        : "(Ljava/lang/Object;)V"), forge ? "c331c16bab26187bed670750" : "17b9c98bf93a2321318dcfe6")
                && original(method(c, "getListeners", forge ? "()Ljava/util/Set;" : "()Ljava/util/Collection;"),
                        forge ? "6c9589285a659c9d085f8c7d" : "6cbf36b71231eb38adfc8925")
                && expose(c, "listeners", apply);
    }

    private static boolean broadcast(ClassNode c, boolean forge, boolean apply) {
        if (c == null || !DATA.equals(c.name)) return false;
        var m = method(c, "sendRecipesListToListeners", forge ? "(Z)V" : "()V");
        if (!original(m, forge ? "7588d3ed3621a05f78eadb02" : "1da44fedc692ca25642ce580")) return false;
        var call = BytecodeMatch.uniqueCall(m, INVOKEVIRTUAL, DATA, "getListeners",
                forge ? "()Ljava/util/Set;" : "()Ljava/util/Collection;");
        if (call == null || (!forge && !listenerMap(c, false, apply))) return false;
        if (apply) {
            // getPacketData may itself add a listener. Only check after it has run.
            var normal = new LabelNode();
            var guard = new InsnList();
            guard.add(new InsnNode(DUP));
            guard.add(check(FURNACE));
            guard.add(new JumpInsnNode(IFEQ, normal));
            guard.add(new InsnNode(POP));
            guard.add(new InsnNode(RETURN));
            guard.add(normal);
            m.instructions.insertBefore(call, guard);
            m.maxStack = Math.max(m.maxStack, 3);
        }
        return true;
    }

    static InsnList check(String owner) {
        var test = new InsnList();
        test.add(new LdcInsnNode(Type.getObjectType(owner)));
        test.add(new MethodInsnNode(INVOKESTATIC, ACCESS, "canSkip", "(Ljava/lang/Object;Ljava/lang/Class;)Z", true));
        return test;
    }

    static boolean expose(ClassNode c, String field, boolean apply) {
        if (c.interfaces.contains(ACCESS) || c.methods.stream().anyMatch(m -> SOURCE.equals(m.name))
                || c.fields.stream().noneMatch(f -> field.equals(f.name) && "Ljava/util/Map;".equals(f.desc)
                    && (f.access & (ACC_STATIC | ACC_FINAL | ACC_PRIVATE)) == (ACC_FINAL | ACC_PRIVATE))) return false;
        if (apply) {
            c.interfaces.add(ACCESS);
            var getter = c.visitMethod(ACC_PUBLIC | ACC_FINAL | ACC_SYNTHETIC, SOURCE, "()Ljava/util/Map;", null, null);
            getter.visitCode();
            getter.visitVarInsn(ALOAD, 0);
            getter.visitFieldInsn(GETFIELD, c.name, field, "Ljava/util/Map;");
            getter.visitInsn(ARETURN);
            getter.visitMaxs(1, 1);
            getter.visitEnd();
        }
        return true;
    }
}
