package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeMatch.method;
import static io.github.stannummc.stannum.engine.BytecodeMatch.original;
import static org.objectweb.asm.Opcodes.*;

final class SodiumAddonModules {
    private static final String EXTRA = "me/flashyreese/mods/sodiumextra/";
    private static final String COUNTER = EXTRA + "client/FrameCounter";
    private static final String SAMPLE = COUNTER + "$FrameSample";
    private static final String REGION = "me/srrapero720/chloride/impl/ChunkFade$Region";
    private static final String STATS = "io/github/stannummc/stannum/compat/FrameStatistics";
    private static final String RENDERER = "net/caffeinemc/mods/sodium/client/render/chunk/DefaultChunkRenderer";

    private SodiumAddonModules() {}

    static List<MixinModule> all() {
        return List.of(
                MixinModule.forMod("sodium_extra", "sodiumextra", "Sodium Extra", "sodium_extra")
                        .anchors(COUNTER.replace('/', '.'))
                        .patch("FrameSampleMixin", "stannum.frameStatistics", SodiumAddonModules::stats,
                                c -> sample(c, true))
                        .patch("FrameCounterMixin", "stannum.frameStatistics", SodiumAddonModules::stats,
                                c -> counter(c, true))
                        .patch("FogDirectionsMixin", "stannum.fogDirections", FogDirections::compatible,
                                FogDirections::patch).build(),
                MixinModule.forMod("chloride_fade", "chloride", "Chloride", "chloride")
                        .anchors(REGION.replace('/', '.'))
                        .patch("ChunkFadeRegionMixin", "stannum.chunkFadeCurve",
                                p -> p.findMod("sodium_extra") == null && supportedSodium(p)
                                        && fade(p.findClass(REGION), false), c -> fade(c, true)).build());
    }

    private static boolean supportedSodium(BytecodeProbe p) {
        var renderer = p.findClass(RENDERER);
        return renderer != null && renderer.methods.stream().anyMatch(m ->
                m.name.equals("render") && original(m, "ac719934f8a581ad9488cb00"));
    }

    private static boolean fade(ClassNode c, boolean apply) {
        if (c == null || !REGION.equals(c.name)) return false;
        var m = method(c, "fill", "([F)Z");
        if (!original(m, "4cfb1d6ea3998b79d31f4061")
                || !original(method(c, "mark", "(I)V"), "4e2d735af0f56e1a38ad71f7")
                || !original(method(c, "<init>", "()V"), "71ac6e440671458e572ad6a9")) return false;
        if (apply) {
            var a = BytecodeInstructions.of(m).code();
            var normal = new LabelNode();
            var fast = new InsnList();
            fast.add(new VarInsnNode(ALOAD, 1));
            fast.add(new VarInsnNode(ALOAD, 0));
            fast.add(new FieldInsnNode(GETFIELD, REGION, "born", "[J"));
            fast.add(new VarInsnNode(ILOAD, 2));
            fast.add(new VarInsnNode(LLOAD, 3));
            fast.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/ChunkFadeCurve",
                    "fill", "([F[JIJ)Z", false));
            fast.add(new JumpInsnNode(IFEQ, normal));
            fast.add(new InsnNode(ICONST_1));
            fast.add(new InsnNode(IRETURN));
            fast.add(normal);
            m.instructions.insertBefore(a[16], fast);
            m.maxStack = Math.max(m.maxStack, 5);
        }
        return true;
    }

    private static boolean stats(BytecodeProbe p) {
        return p.findMod("chloride") == null && supportedSodium(p)
                && sample(p.findClass(SAMPLE), false) && counter(p.findClass(COUNTER), false);
    }

    private static boolean sample(ClassNode c, boolean apply) {
        if (c == null || !SAMPLE.equals(c.name) || (c.access & ACC_FINAL) == 0
                || c.interfaces.contains(STATS + "$Sample")
                || !original(method(c, "<init>", "(JJ)V"), "f628d7a6c41c732746a96ebc")
                || !original(method(c, "timestamp", "()J"), "98ce8b978e9a348eb64d9fa0")
                || !original(method(c, "deltaNanos", "()J"), "351721f3968aaece64346eb5")) return false;
        if (apply) c.interfaces.add(STATS + "$Sample");
        return true;
    }

    private static boolean counter(ClassNode c, boolean apply) {
        if (c == null || !COUNTER.equals(c.name)) return false;
        var m = method(c, "onFrame", "()V");
        if (!original(m, "9d3f893996da8b5b394d0bc4") || (m.access & ACC_SYNCHRONIZED) == 0
                || !original(method(c, "<init>", "()V"), "8498b8bd052ae504d323ad1c")
                || !original(method(c, "computePercentileLow", "(D)D"), "0a2a7cc3b1481bdc75c1f07e")
                || !original(method(c, "computeSmoothFpsFromRecentFrames", "(J)D"), "9e6f3e58b9bd853cdec03e08")
                || !original(method(c, "lambda$onFrame$0", "(L" + SAMPLE + ";)J"), "36c1b0ab58b24dab21050ec9")
                || !original(method(c, "lambda$computePercentileLow$3", "(L" + SAMPLE + ";)Ljava/lang/Long;"),
                        "f02f5e532fee958901e2615e")
                || !original(method(c, "lambda$computeSmoothFpsFromRecentFrames$2", "(L" + SAMPLE + ";)Ljava/lang/Long;"),
                        "7478a481b9bdc574c981d6e3")
                || !original(method(c, "lambda$computeSmoothFpsFromRecentFrames$1", "(JL" + SAMPLE + ";)Z"),
                        "6ab3bc3ef7e51e7ec776c8d0")) return false;
        if (apply) {
            var a = BytecodeInstructions.of(m).code();
            var fast = new InsnList();
            var normal = new LabelNode();
            int local = m.maxLocals++;
            fast.add(new VarInsnNode(ALOAD, 0));
            fast.add(new FieldInsnNode(GETFIELD, COUNTER, "samples", "Ljava/util/Deque;"));
            fast.add(new VarInsnNode(LLOAD, 1));
            fast.add(new MethodInsnNode(INVOKESTATIC, STATS, "compute", "(Ljava/util/Deque;J)L" + STATS + ";", false));
            fast.add(new VarInsnNode(ASTORE, local));
            fast.add(new VarInsnNode(ALOAD, local));
            fast.add(new JumpInsnNode(IFNULL, normal));
            write(fast, local, "average", "cachedAverageFps");
            write(fast, local, "low", "cachedOnePercentLowFps");
            write(fast, local, "pointOneLow", "cachedPointOnePercentLowFps");
            write(fast, local, "smooth", "cachedSmoothFps");
            fast.add(new InsnNode(RETURN));
            fast.add(normal);
            m.instructions.insertBefore(a[62], fast);
        }
        return true;
    }

    private static void write(InsnList code, int local, String getter, String field) {
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new VarInsnNode(ALOAD, local));
        code.add(new MethodInsnNode(INVOKEVIRTUAL, STATS, getter, "()D", false));
        code.add(new FieldInsnNode(PUTFIELD, COUNTER, field, "D"));
    }
}
