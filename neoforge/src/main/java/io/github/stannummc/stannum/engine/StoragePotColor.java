package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StoragePotColor {
    private StoragePotColor() {}

    private static final String RENDERER = "net.darkhax.botanypots.common.impl.data.display.renderer.SimpleDisplayStateRenderer";
    private static final String DESC = "(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;"
            + "Lnet/minecraft/core/BlockPos;Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"
            + "Lcom/mojang/blaze3d/vertex/VertexConsumer;Ljava/util/Optional;Ljava/util/List;II)V";

    static MixinModule module() {
        return MixinModule.forMod("botanypots", "botanypots", "Botany Pots", "botanypots")
                .anchors(RENDERER)
                .patch("QuadColorMixin", "stannum.potQuadColor", p -> COLORS.matches(p, RENDERER),
                        n -> COLORS.edit(n, true)).build();
    }

    static final Edit COLORS = (target, apply) -> {
        var render = method(target, "renderQuadList", DESC);
        if (!original(render, "b299b434935aefecddc94e6f")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(render).code();
            int rgba = render.maxLocals;
            render.maxLocals += 4;
            var white = new InsnList();
            var explicit = new InsnList();
            var draw = new InsnList();
            for (int i = 0; i < 4; i++) {
                white.add(new InsnNode(FCONST_1));
                white.add(new VarInsnNode(FSTORE, rgba + i));
                // Read the supplied array in original RGBA order, including bounds exceptions.
                for (int j = 0; j < 3; j++) explicit.add(code[91 + 3 * i + j].clone(null));
                explicit.add(new VarInsnNode(FSTORE, rgba + i));
                draw.add(new VarInsnNode(FLOAD, rgba + i));
            }
            var level = new InsnList();
            for (int i = 0; i < 3; i++) {
                int start = new int[]{58, 69, 80}[i];
                int last = new int[]{65, 76, 85}[i];
                for (int j = start; j <= last; j++) level.add(code[j].clone(null));
                level.add(new VarInsnNode(FSTORE, rgba + i));
            }
            render.instructions.insertBefore(code[10], white);
            render.instructions.insert(code[36], explicit);
            render.instructions.insertBefore(code[50], level);
            render.instructions.insertBefore(code[91], draw);
            for (int i = 10; i <= 28; i++) render.instructions.remove(code[i]);
            for (int i = 50; i <= 87; i++) render.instructions.remove(code[i]);
            for (int i = 91; i <= 102; i++) render.instructions.remove(code[i]);
            render.localVariables = null;
        }
        return true;
    };
}
