package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;
import org.objectweb.asm.Label;
import org.objectweb.asm.Type;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageLootPatches {
    private StorageLootPatches() {}

    private static final String TICKER = "noobanidus.mods.lootr.block.entities.TileTicker";
    private static final String ORDERED = "it/unimi/dsi/fastutil/objects/ObjectLinkedOpenHashSet";

    static MixinModule module() {
        return MixinModule.forMod("lootr_queue", "lootr", "Lootr Queue", "lootr")
                .anchors(TICKER)
                .optInServerPatch("OrderedEntriesMixin", "stannum.lootrOrderedEntries",
                        StorageLootPatches::canSnapshot, n -> SNAPSHOT.edit(n, true))
                .optInServerPatch("NeighborCapacityMixin", "stannum.lootrNeighborCapacity",
                        p -> p.hasMethod(ORDERED.replace('/', '.'), "<init>", "(I)V") && NEIGHBORS.matches(p, TICKER),
                        n -> NEIGHBORS.edit(n, true))
                .build();
    }

    private static final String ENTRY = TICKER.replace('.', '/') + "$Entry";
    private static final String DIMENSION = "net/minecraft/resources/ResourceKey";
    private static final String POSITION = "net/minecraft/core/BlockPos";

    private static boolean canSnapshot(BytecodeProbe p) {
        var entry = p.findClass(TICKER + "$Entry");
        return entry != null && TICKER.replace('.', '/').equals(entry.nestHostClass)
                && original(method(entry, "hashCode", "()I"), "3e99c2ec9b5657f6dfed71d7")
                && original(method(entry, "equals", "(Ljava/lang/Object;)Z"), "47fe49922c66ea361cb2c9b3")
                && p.hasField(TICKER + "$Entry", "dimension", "L" + DIMENSION + ";")
                && p.hasField(TICKER + "$Entry", "position", "L" + POSITION + ";")
                && SNAPSHOT.matches(p, TICKER);
    }

    static final Edit SNAPSHOT = (target, apply) -> {
        var tick = method(target, "serverTick", "(Lnet/minecraftforge/event/TickEvent$ServerTickEvent;)V");
        String name = "stannum$orderedEntries";
        String desc = "(Ljava/util/Set;)Ljava/util/Collection;";
        if (!original(tick, "b1653e0fe241eacd642d5779") || target.nestMembers == null
                || !target.nestMembers.contains(ENTRY) || method(target, name, desc) != null) return false;
        if (apply) {
            var check = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC | ACC_STATIC, name, desc, null, null);
            var fallback = new Label();
            var next = new Label();
            var done = new Label();
            check.visitVarInsn(ALOAD, 0);
            exact(check, ORDERED, fallback);
            check.visitVarInsn(ALOAD, 0);
            check.visitMethodInsn(INVOKEINTERFACE, "java/util/Set", "toArray", "()[Ljava/lang/Object;", true);
            check.visitVarInsn(ASTORE, 1);
            check.visitInsn(ICONST_0);
            check.visitVarInsn(ISTORE, 2);
            check.visitLabel(next);
            check.visitVarInsn(ILOAD, 2);
            check.visitVarInsn(ALOAD, 1);
            check.visitInsn(ARRAYLENGTH);
            check.visitJumpInsn(IF_ICMPGE, done);
            check.visitVarInsn(ALOAD, 1);
            check.visitVarInsn(ILOAD, 2);
            check.visitInsn(AALOAD);
            check.visitVarInsn(ASTORE, 3);
            check.visitVarInsn(ALOAD, 3);
            exact(check, ENTRY, fallback);
            for (String type : new String[]{POSITION, DIMENSION}) {
                check.visitVarInsn(ALOAD, 3);
                check.visitTypeInsn(CHECKCAST, ENTRY);
                check.visitFieldInsn(GETFIELD, ENTRY, type.equals(POSITION) ? "position" : "dimension", "L" + type + ";");
                exact(check, type, fallback);
            }
            check.visitIincInsn(2, 1);
            check.visitJumpInsn(GOTO, next);
            check.visitLabel(done);
            check.visitVarInsn(ALOAD, 1);
            check.visitMethodInsn(INVOKESTATIC, "java/util/Arrays", "asList", "([Ljava/lang/Object;)Ljava/util/List;", false);
            check.visitInsn(ARETURN);
            check.visitLabel(fallback);
            check.visitTypeInsn(NEW, ORDERED);
            check.visitInsn(DUP);
            check.visitVarInsn(ALOAD, 0);
            check.visitMethodInsn(INVOKESPECIAL, ORDERED, "<init>", "(Ljava/util/Collection;)V", false);
            check.visitInsn(ARETURN);
            check.visitMaxs(3, 4);
            target.methods.add(check);
            // Snapshot under listLock, consume under worldLock. Pending updates and the separate
            // toRemove set (including its semantics on errors) are not touched.
            var code = BytecodeInstructions.of(tick).code();
            tick.instructions.remove(code[21]);
            tick.instructions.remove(code[22]);
            tick.instructions.set(code[24], new MethodInsnNode(INVOKESTATIC, target.name, name, desc, false));
            ((MethodInsnNode) code[43]).owner = "java/util/Collection";
            tick.localVariables = null;
        }
        return true;
    };

    private static void exact(MethodNode check, String type, Label fallback) {
        var present = new Label();
        check.visitInsn(DUP);
        check.visitJumpInsn(IFNONNULL, present);
        check.visitInsn(POP);
        check.visitJumpInsn(GOTO, fallback);
        check.visitLabel(present);
        check.visitMethodInsn(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false);
        check.visitLdcInsn(Type.getObjectType(type));
        check.visitJumpInsn(IF_ACMPNE, fallback);
    }

    static final Edit NEIGHBORS = (target, apply) -> {
        var add = method(target, "addEntry", "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V");
        if (!original(add, "607f082dafca49d0c3317803")) return false;
        var init = uniqueCall(add, INVOKESPECIAL, ORDERED, "<init>", "()V");
        if (init == null) return false;
        if (apply) {
            // In an unclipped 5x5 area, the 25th distinct chunk otherwise forces a rehash.
            // Opt-in: near a world border there may be too few chunks to justify the extra capacity.
            add.instructions.insertBefore(init, new IntInsnNode(BIPUSH, 25));
            init.desc = "(I)V";
            add.maxStack++;
        }
        return true;
    };
}
