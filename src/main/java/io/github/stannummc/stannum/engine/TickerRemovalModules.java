package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.*;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static io.github.stannummc.stannum.engine.RenderTarget.method;
import static org.objectweb.asm.Opcodes.*;

final class TickerRemovalModules {
    private static final String TYPE = "einstein/subtle_effects/ticking/tickers/Ticker";
    private static final String LIST = "Ljava/util/List;";

    private TickerRemovalModules() {}

    static MixinModule module() {
        var tickers = new RenderTarget((TYPE + "Manager").replace('/', '.'), TickerRemovalModules::tick);
        return MixinModule.forMod("subtle_tickers", "subtleeffects", "Subtle Effects ticker removal", "subtle_effects")
                .anchors(tickers.owner())
                .optInPatch("TickerRemovalMixin", "stannum.tickerRemoval", tickers::matches, tickers::patch)
                .build();
    }

    private static Runnable tick(ClassNode node) {
        if (method(node, "<clinit>", "()V", "0754ed5ceb7598054297c44521edc40ef59e375c6dfe81b300857b5b887bf2ea") == null
                || method(node, "lambda$tick$0", "(L" + TYPE + ";)V",
                "0de990286abcc304f7f66c07f6d03267f3d3f9b6033b18033c09c61885fe139b") == null) return null;
        for (var m : node.methods) {
            if (!"tick".equals(m.name) || !"()V".equals(m.desc) || !m.tryCatchBlocks.isEmpty()) continue;
            var body = BytecodeInstructions.of(m);
            var ops = body.code();
            if (ops.length != 19 || body.boundaries().nextSetBit(0) >= 0 && body.boundaries().nextSetBit(0) < 19
                    || !member(GETSTATIC, node.name, "REMOVE_QUEUE", LIST).test(ops[9])
                    || !member(GETSTATIC, node.name, "TICKERS", LIST).test(ops[10])
                    || !opcode(DUP).test(ops[11]) || !opcode(POP).test(ops[13])
                    || !member(INVOKESTATIC, "java/util/Objects", "requireNonNull", "(Ljava/lang/Object;)Ljava/lang/Object;").test(ops[12])
                    || !(ops[14] instanceof InvokeDynamicInsnNode callback)
                    || !LAMBDA_METAFACTORY.equals(callback.bsm) || callback.bsmArgs.length != 3
                    || !(callback.bsmArgs[1] instanceof Handle h) || !h.equals(new Handle(H_INVOKEINTERFACE,
                    "java/util/List", "remove", "(Ljava/lang/Object;)Z", true))
                    || !member(INVOKEINTERFACE, "java/util/List", "forEach", "(Ljava/util/function/Consumer;)V").test(ops[15])
                    || !member(GETSTATIC, node.name, "REMOVE_QUEUE", LIST).test(ops[16])
                    || !member(INVOKEINTERFACE, "java/util/List", "clear", "()V").test(ops[17])) return null;
            return () -> {
                m.instructions.insertBefore(ops[15], ops[10].clone(null));
                m.instructions.set(ops[15], new MethodInsnNode(INVOKESTATIC,
                        "io/github/stannummc/stannum/compat/TickerRemovals", "remove",
                        "(" + LIST + "Ljava/util/function/Consumer;" + LIST + ")V", false));
                m.maxStack = Math.max(3, m.maxStack);
            };
        }
        return null;
    }
}
