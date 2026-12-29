package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;

import java.util.List;
import static org.objectweb.asm.Opcodes.ICONST_1;

final class RenderWorkModules {
    private static final String CHUNK = "me.jellysquid.mods.sodium.client.render.chunk.";

    private RenderWorkModules() {}

    static List<MixinModule> all() {
        var input = new RenderTarget(CHUNK + "RenderSectionManager", RenderWorkModules::sortInput);
        var mesh = EmbeddiumMeshWork.module("org.embeddedt.embeddium.render.chunk.sorting.TranslucentQuadAnalyzer",
                "me.jellysquid.mods.sodium.client.world", false);
        mesh.patch("SortInputSizeMixin", "stannum.singleSortInput", p -> input.matches(p) && privateInput(p), input::patch);
        return List.of(mesh.build(), RenderProgramWork.uniforms("oculus"), RenderProgramWork.animation(),
                ContraptionLightWork.module(false), RenderGraphModules.module("oculus"), UniformListenerModules.module("oculus"),
                TickerRemovalModules.module(), LightUpdateWork.module(false));
    }

    private static boolean privateInput(BytecodeProbe probe) {
        var task = probe.findClass(CHUNK + "compile.tasks.ChunkBuilderSortTask");
        return task != null && RenderTarget.method(task, "<init>",
                "(Lme/jellysquid/mods/sodium/client/render/chunk/RenderSection;FFFILjava/util/Map;)V",
                "207da65886b173731776dff986df5d2ab9217f1ea8f609b9ca011a7d856230bb") != null
                && RenderTarget.method(task, "execute",
                "(Lme/jellysquid/mods/sodium/client/render/chunk/compile/ChunkBuildContext;"
                        + "Lme/jellysquid/mods/sodium/client/util/task/CancellationToken;)"
                        + "Lme/jellysquid/mods/sodium/client/render/chunk/compile/ChunkBuildOutput;",
                "4566ae4935dc9554575741607dfe38db95bdb2f37f790c42aa220f5b8c0b77cc") != null;
    }

    private static Runnable sortInput(ClassNode node) {
        var create = RenderTarget.method(node, "createSortTask",
                "(Lme/jellysquid/mods/sodium/client/render/chunk/RenderSection;I)"
                        + "Lme/jellysquid/mods/sodium/client/render/chunk/compile/tasks/ChunkBuilderSortTask;",
                "ba2ca95a77865a0b99691db6d745257a7b795d4d2ac1f761057a847177015b57");
        if (create == null) return null;
        return () -> {
            // Exactly one TRANSLUCENT key. The publicly exposed output map is deliberately unchanged.
            var ctor = (MethodInsnNode) BytecodeInstructions.of(create).code()[2];
            create.instructions.insertBefore(ctor, new InsnNode(ICONST_1));
            ctor.desc = "(I)V";
        };
    }
}
