package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static org.objectweb.asm.Opcodes.*;

final class FlywheelFrameModules {
    private static final String BASE = "dev.engine_room.flywheel.backend.engine.";
    private static final String HELPER = "io/github/stannummc/stannum/compat/FlywheelFrameWork";

    private FlywheelFrameModules() {}

    static MixinModule flywheel() {
        var solid = new RenderTarget(BASE + "LightDataCollector", FlywheelFrameModules::solid);
        var draw = new RenderTarget(BASE + "DrawManager", FlywheelFrameModules::snapshot);
        return MixinModule.forMod("flywheel_frame", "flywheel", "Flywheel frame preparation", "flywheel")
                .anchors(solid.owner(), draw.owner())
                .patch("LightOcclusionMixin", "stannum.flywheelSolidWords", solid::matches, solid::patch)
                .optInPatch("InstancerSnapshotMixin", "stannum.flywheelInstancerSnapshot", draw::matches, draw::patch)
                .build();
    }

    private static Runnable solid(ClassNode node) {
        var method = RenderTarget.method(node, "collectSolidData", "(JJ)V",
                "d04352704f7c5f3b9f56f73290319d005ccaaccbb6cec1048ff1df8c6aba42fc");
        if (method == null) return null;
        return () -> {
            // Keep every block lookup and the native write loop. Null represents no set bits yet.
            var code = BytecodeInstructions.of(method).code();
            var ins = method.instructions;
            ins.set(code[16], new InsnNode(ACONST_NULL));
            for (int i = 17; i <= 19; i++) ins.remove(code[i]);
            ins.insert(code[66], new VarInsnNode(ASTORE, 9));
            ins.set(code[66], new MethodInsnNode(INVOKESTATIC, HELPER, "set", "([JI)[J", false));
            ins.remove(code[75]);
            ins.set(code[80], new MethodInsnNode(INVOKESTATIC, HELPER, "used", "([J)I", false));
            for (var op : ins) {
                if (op instanceof FrameNode frame && frame.local != null) {
                    frame.local.replaceAll(t -> "java/util/BitSet".equals(t) ? "[J" : t);
                }
            }
            if (method.localVariables != null) {
                for (var local : method.localVariables) if (local.index == 9) local.desc = "[J";
            }
        };
    }

    private static Runnable snapshot(ClassNode node) {
        if (!RenderWorkModules.body(node, "createFramePlan,lambda$createFramePlan$0",
                "dfc3f21787744f4648b0448ec0e8c38b9bdc13513d190f4bc0b56b5e189f973c")) return null;
        var method = RenderTarget.method(node, "lambda$createFramePlan$0", "()Ljava/util/List;",
                "b27a696dc9a805bae9e24cc15c4aae3eb08a30ac0f286a687e78731463035262");
        if (method == null) return null;
        return () -> {
            var code = BytecodeInstructions.of(method).code();
            for (int i : new int[]{0, 1, 4}) method.instructions.remove(code[i]);
            method.instructions.set(code[5], new MethodInsnNode(INVOKESTATIC, HELPER, "snapshot",
                    "(Ljava/util/Map;)Ljava/util/List;", false));
        };
    }
}
