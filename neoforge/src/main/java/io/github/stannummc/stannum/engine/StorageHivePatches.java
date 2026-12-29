package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageHivePatches {
    private StorageHivePatches() {}

    private static final String HIVE = "cy.jdkdigital.productivebees.common.block.entity.AdvancedBeehiveBlockEntityAbstract";
    private static final String BEE = "net.minecraft.world.level.block.entity.BeehiveBlockEntity$BeeData";
    private static final String TIMER = "io/github/stannummc/stannum/compat/storage/BeeTimer";
    private static final String UPGRADE = "cy.jdkdigital.productivelib.common.block.entity.IUpgradeableBlockEntity";

    static List<MixinModule> all() {
        return List.of(MixinModule.forMod("productivebees_hive", "productivebees", "Productive Bees Hive", "productivebees")
                .anchors(HIVE)
                .serverPatch("BeeTimerMixin", "stannum.beeTimers", StorageHivePatches::supported,
                        n -> TIME.edit(n, true))
                .serverPatch("HiveResidentsMixin", "stannum.beeTimers", StorageHivePatches::supported,
                        n -> HIVE_TICK.edit(n, true)).build(),
                MixinModule.forMod("productivelib", "productivelib", "Productive Lib", "productivelib")
                        .anchors(UPGRADE)
                        .serverPatch("UpgradeSlotsMixin", "stannum.beeUpgradeSlots",
                                p -> p.hasClass(StorageBeePatches.CENTRIFUGE) && COUNT.matches(p, UPGRADE),
                                n -> COUNT.edit(n, true))
                        .build());
    }

    private static boolean supported(BytecodeProbe p) {
        return p.hasClass(HIVE) && TIME.matches(p, BEE) && HIVE_TICK.matches(p, HIVE)
                && p.hasMethod("net.minecraft.server.level.ServerLevel", "getServer", "()Lnet/minecraft/server/MinecraftServer;")
                && p.hasMethod("net.minecraft.util.thread.BlockableEventLoop", "isSameThread", "()Z");
    }

    static final Edit TIME = (target, apply) -> {
        var tick = method(target, "tick", "()Z");
        if (!original(tick, "a2e358ad91770801e62cccb5") || target.interfaces.contains(TIMER)
                || method(target, "stannum$ticksRemaining", "()J") != null) return false;
        if (apply) {
            var code = BytecodeInstructions.of(tick).code();
            var remaining = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, "stannum$ticksRemaining", "()J", null, null);
            var valid = new LabelNode();
            var body = remaining.instructions;
            body.add(new VarInsnNode(ALOAD, 0));
            body.add(code[8].clone(null));
            body.add(new InsnNode(DUP));
            body.add(new JumpInsnNode(IFNONNULL, valid));
            body.add(new InsnNode(POP));
            body.add(new LdcInsnNode(-1L));
            body.add(new InsnNode(LRETURN));
            body.add(valid);
            body.add(code[9].clone(null));
            body.add(new InsnNode(I2L));
            body.add(new VarInsnNode(ALOAD, 0));
            body.add(code[2].clone(null));
            body.add(new InsnNode(I2L));
            body.add(new InsnNode(LSUB));
            body.add(new InsnNode(LRETURN));
            remaining.visitMaxs(4, 1);
            target.interfaces.add(TIMER);
            target.methods.add(remaining);
        }
        return true;
    };

    static final Edit HIVE_TICK = (target, apply) -> {
        var tick = method(target, "tickBees", "(Lnet/minecraft/server/level/ServerLevel;"
                + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;L" + target.name + ";)V");
        if (!original(tick, "484dbb0440ecddc202bd85e9")) return false;
        if (apply) {
            // The original loop still executes every BeeData.tick and all outer sound/counter logic.
            // A missing timer interface or any potentially due resident takes the original copy.
            var code = BytecodeInstructions.of(tick).code();
            var copy = new LabelNode();
            var loop = new LabelNode();
            var test = new InsnList();
            test.add(new VarInsnNode(ALOAD, 0));
            test.add(new JumpInsnNode(IFNULL, copy));
            test.add(new VarInsnNode(ALOAD, 0));
            test.add(new MethodInsnNode(INVOKEVIRTUAL, "net/minecraft/server/level/ServerLevel", "getServer",
                    "()Lnet/minecraft/server/MinecraftServer;", false));
            test.add(new MethodInsnNode(INVOKEVIRTUAL, "net/minecraft/server/MinecraftServer", "isSameThread", "()Z", false));
            test.add(new JumpInsnNode(IFEQ, copy));
            test.add(code[6].clone(null));
            test.add(code[7].clone(null));
            test.add(new MethodInsnNode(INVOKESTATIC, TIMER, "allWaiting", "(Ljava/util/List;)Z", true));
            test.add(new JumpInsnNode(IFEQ, copy));
            test.add(code[6].clone(null));
            test.add(code[7].clone(null));
            test.add(new JumpInsnNode(GOTO, loop));
            test.add(copy);
            tick.instructions.insertBefore(code[4], test);
            tick.instructions.insertBefore(code[9], loop);
        }
        return true;
    };

    static final Edit COUNT = (target, apply) -> {
        if ((target.access & ACC_INTERFACE) == 0) return false;
        var count = method(target, "getUpgradeCount", "(Lnet/minecraft/world/item/Item;)I");
        if (!original(count, "a4f1610099bd20945bb85f24")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(count).code();
            for (int offset : new int[]{1, 2, 23, 25, 29}) count.instructions.remove(code[offset]);
            count.instructions.set(code[0], new InsnNode(ICONST_0));
            count.instructions.set(code[3], new VarInsnNode(ISTORE, 2));
            count.instructions.set(code[24], new IincInsnNode(2, 1));
            count.instructions.set(code[28], new VarInsnNode(ILOAD, 2));
            count.localVariables = null;
        }
        return true;
    };
}
