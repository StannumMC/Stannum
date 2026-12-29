package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;

final class ContraptionLightWork {
    private ContraptionLightWork() {}

    static MixinModule module(boolean neo) {
        var grid = new RenderTarget("com.simibubi.create.content.contraptions.render.ContraptionVisual",
                node -> resolve(node, neo));
        return MixinModule.forMod("create_light", "create", "Create moving light sections", "create")
                .anchors(grid.owner())
                .optInPatch("ContraptionLightGridMixin", "stannum.contraptionLightGrid", p ->
                        p.methodCallsOnce("dev.engine_room.flywheel.impl.visualization.storage.SectionTracker",
                                "sections", "(Lit/unimi/dsi/fastutil/longs/LongSet;)V",
                                "it.unimi.dsi.fastutil.longs.LongArraySet", "<init>",
                                "(Lit/unimi/dsi/fastutil/longs/LongSet;)V") && grid.matches(p), grid::patch)
                .build();
    }

    private static Runnable resolve(ClassNode node, boolean neo) {
        var method = RenderTarget.method(node, "checkAndUpdateLightSections", "()V", neo
                ? "0fa382a4d59040be32245f40211cae337b1ac9b0040e824357270d68f32f71b7"
                : "7704a4d247b5ae0b18b4e4374763c768e87340751b3ab5a72a1f95f71e1683ac");
        if (method == null) return null;
        return () -> {
            var code = BytecodeInstructions.of(method).code();
            var grid = new InsnList();
            for (int slot = 2; slot <= 7; slot++) grid.add(new VarInsnNode(ILOAD, slot));
            grid.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/ContraptionLightGrid",
                    "build", "(IIIIII)Lit/unimi/dsi/fastutil/longs/LongArraySet;", false));
            grid.add(new VarInsnNode(ASTORE, 8));
            grid.add(new VarInsnNode(ALOAD, 8));
            // Join the original outer loop exit. The collector and both cached bounds stay in place.
            grid.add(new JumpInsnNode(IFNONNULL, ((JumpInsnNode) code[90]).label));
            method.instructions.insertBefore(code[82], grid);
            method.maxStack = Math.max(6, method.maxStack);
        };
    }
}
