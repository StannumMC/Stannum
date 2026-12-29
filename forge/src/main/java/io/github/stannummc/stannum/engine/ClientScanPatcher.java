package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.GameplayGuards.exact;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class ClientScanPatcher {
    static final String CLOUDS = "twilightforest.client.CloudEvents";
    static final String SCRY = "com.hollingsworth.arsnouveau.api.scrying.CompoundScryer";
    private static final String API = "com/hollingsworth/arsnouveau/api/scrying/";
    private static final String STATE = "net/minecraft/world/level/block/state/BlockState";
    private static final String INPUTS = "(L" + STATE + ";Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/player/Player;";
    private static final String TICKS = "(Lnet/minecraftforge/event/TickEvent$";
    private static final String LIST = "java/util/List";

    private ClientScanPatcher() {}

    static boolean cloudsCompatible(BytecodeProbe p) {
        return clouds(p.findClass(CLOUDS), false) && GameplayCollectionPatcher.seededRandom(p)
                && original(method(p.findClass("twilightforest.util.Vec2i"), "<init>", "(II)V"), "be86f609d82ce8ad45683b8f");
    }

    static boolean clouds(ClassNode node, boolean apply) {
        var tick = method(node, "clientTick", TICKS + "ClientTickEvent;)V");
        if (!original(tick, "26c8cf26bc5b3beb3975188d") || !original(method(node, "<clinit>", "()V"), "c3bc2f11ab92d30e57bd85ee")) return false;
        if (!apply) return true;
        var code = of(tick).code();
        var guard = new MethodNode();
        Label fallback = new Label();
        // After the ten-tick rebuild, renderer seed, particle option and camera reads. The RNG is private.
        int list = tick.maxLocals++;
        guard.instructions.add(code[253].clone(null));
        guard.visitVarInsn(ASTORE, list);
        exact(guard, list, "java/util/ArrayList", fallback);
        guard.visitVarInsn(ALOAD, list);
        guard.visitMethodInsn(INVOKEINTERFACE, LIST, "isEmpty", "()Z", true);
        guard.visitJumpInsn(IFEQ, fallback);
        guard.visitInsn(RETURN);
        guard.visitLabel(fallback);
        tick.instructions.insertBefore(code[220], guard.instructions);
        return true;
    }

    static boolean scryCompatible(BytecodeProbe p) {
        return scry(p.findClass(SCRY), false)
                && original(method(p.findClass(API + "TagScryer"), "shouldRevealBlock", INPUTS + ")Z"),
                "577bfb1172e237e6709f2c4d")
                && original(method(p.findClass("net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase"),
                "m_204336_", "(Lnet/minecraft/tags/TagKey;)Z"), "fb7d4c7610c29e1d6970ab02")
                && original(method(p.findClass("com.hollingsworth.arsnouveau.common.event.ScryEvents"),
                "playerTickEvent", TICKS + "PlayerTickEvent;)V"), "9842badef46ca6337dbc3c2a");
    }

    static boolean scry(ClassNode node, boolean apply) {
        var test = method(node, "shouldRevealBlock", INPUTS + ")Z");
        var child = method(node, "lambda$shouldRevealBlock$0", INPUTS + "L" + API + "IScryer;)Z");
        if (!original(test, "099808fdf03461f0d3fa6266") || !original(child, "6e3ef4af6de506b993e1a268")) return false;
        if (!apply) return true;
        var fast = new MethodNode();
        var original = new Label();
        exact(fast, 0, node.name, original);
        exact(fast, 1, STATE, original);
        fast.visitVarInsn(ALOAD, 0);
        fast.visitFieldInsn(GETFIELD, node.name, "scryerList", "Ljava/util/List;");
        fast.visitVarInsn(ASTORE, 4);
        exact(fast, 4, "java/util/ArrayList", original);
        fast.visitVarInsn(ALOAD, 4);
        fast.visitMethodInsn(INVOKEINTERFACE, LIST, "size", "()I", true);
        fast.visitInsn(ICONST_2);
        fast.visitJumpInsn(IF_ICMPNE, original);
        // Verify the pair before running either callback. Unrecognized lists still call their own stream().
        for (int i = 0; i < 2; i++) {
            fast.visitVarInsn(ALOAD, 4);
            fast.visitInsn(ICONST_0 + i);
            fast.visitMethodInsn(INVOKEINTERFACE, LIST, "get", "(I)Ljava/lang/Object;", true);
            fast.visitVarInsn(ASTORE, 5 + i);
            exact(fast, 5 + i, API + "TagScryer", original);
        }
        for (int i = 0; i < 2; i++) {
            for (int slot = 1; slot <= 3; slot++) fast.visitVarInsn(ALOAD, slot);
            fast.visitVarInsn(ALOAD, 5 + i);
            fast.visitTypeInsn(CHECKCAST, API + "IScryer");
            fast.visitMethodInsn(INVOKESTATIC, node.name, child.name, child.desc, false);
            if (i == 0) {
                Label second = new Label();
                fast.visitJumpInsn(IFEQ, second);
                fast.visitInsn(ICONST_1);
                fast.visitInsn(IRETURN);
                fast.visitLabel(second);
            } else fast.visitInsn(IRETURN);
        }
        fast.visitLabel(original);
        test.instructions.insert(fast.instructions);
        test.maxLocals = Math.max(test.maxLocals, 7);
        test.maxStack = Math.max(test.maxStack, 4);
        return true;
    }
}
