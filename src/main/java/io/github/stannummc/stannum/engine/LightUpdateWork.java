package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.method;
import static io.github.stannummc.stannum.engine.BytecodeMatch.original;
import static org.objectweb.asm.Opcodes.*;

final class LightUpdateWork {
    private static final String STORAGE = "dev.engine_room.flywheel.backend.engine.LightStorage";

    private LightUpdateWork() {}

    static MixinModule module(boolean neo) {
        var updates = new RenderTarget(STORAGE, node -> {
            var plan = method(node, "lambda$createFramePlan$0", "()V");
            if (!original(plan, neo ? "e260a79fca4765beb881d573" : "5bd6dc004685dd371297a69d")
                    || !original(method(node, "<init>", "(Lnet/minecraft/world/level/LevelAccessor;)V"),
                    "7af9b676dcd20dee3d2038a4")
                    || !original(method(node, "createFramePlan", "()Ldev/engine_room/flywheel/api/task/Plan;"),
                    "ed68dfb71bd9ebdbd1b95f8b")
                    || !original(method(node, "removeUnusedSections", "()V"), "1eb7486e3e7e318f62f2ca50")) return null;
            return () -> {
                // After stale sections are removed. Non-null requests, including empty ones, never take this edge.
                var code = BytecodeInstructions.of(plan).code();
                var skip = new InsnList();
                var cleanup = new LabelNode();
                skip.add(new VarInsnNode(ALOAD, 0));
                skip.add(code[50].clone(null));
                skip.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/LightSectionIndex",
                        "empty", "(Lit/unimi/dsi/fastutil/longs/Long2IntMap;)Z", false));
                skip.add(new JumpInsnNode(IFNE, cleanup));
                plan.instructions.insertBefore(code[37], skip);
                plan.instructions.insertBefore(code[107], cleanup);
                plan.instructions.insert(cleanup, RenderTarget.frame(plan, node.name));
            };
        });
        return MixinModule.forMod("flywheel_updates", "flywheel", "Flywheel light updates", "flywheel")
                .anchors(STORAGE)
                .optInPatch("EmptyLightUpdatesMixin", "stannum.flywheelEmptyUpdates", updates::matches, updates::patch)
                .build();
    }
}
