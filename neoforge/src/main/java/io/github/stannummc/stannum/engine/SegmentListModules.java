package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;

final class SegmentListModules {
    private SegmentListModules() {}

    static MixinModule module() {
        var segments = new RenderTarget("net.irisshaders.batchedentityrendering.impl.FullyBufferedMultiBufferSource", node -> {
            if (!RenderWorkModules.body(node, "<init>,getBuffer,readyUp,lambda$readyUp$0,endBatch,endBatchWithType",
                    "447af3a14efe38138e1a9b25e602a37c6c771ff852bc54fddd58d5f6b788fad8")) return null;
            var collect = node.methods.stream().filter(m -> m.name.equals("readyUp")).findFirst().orElseThrow();
            return () -> {
                var code = BytecodeInstructions.of(collect).code();
                var check = new InsnList();
                check.add(new VarInsnNode(ALOAD, 0));
                check.add(code[62].clone(null));
                check.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/SegmentLists",
                        "factory", "(Ljava/util/function/Function;Ljava/util/LinkedHashMap;)Ljava/util/function/Function;", false));
                collect.instructions.insertBefore(code[42], check);
                collect.maxStack = Math.max(4, collect.maxStack);
            };
        });
        return MixinModule.forMod("iris_segments", "iris", "Iris small segment groups", "iris")
                .anchors(segments.owner())
                .patch("SmallSegmentListMixin", "stannum.smallSegmentLists", segments::matches, segments::patch)
                .build();
    }
}
