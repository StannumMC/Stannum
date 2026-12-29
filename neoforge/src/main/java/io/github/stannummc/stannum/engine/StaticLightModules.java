package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import java.util.List;
import static io.github.stannummc.stannum.engine.RenderTarget.method;
import static org.objectweb.asm.Opcodes.*;

final class StaticLightModules {
    private static final String BASE = "net.mehvahdjukaar.polytone.content.shaders.light.";
    private static final String RECORD = BASE + "BlockLightSource$LitBlockRecord";
    private static final String OPTION = "stannum.nearestBlockLights";
    private static final String ARGS = "(Ljava/util/List;ILjava/util/function/ToDoubleFunction;";
    private static final String CHOOSE = "stannum$nearestBlockLights";

    private StaticLightModules() {}

    static MixinModule module() {
        var source = new RenderTarget(BASE + "BlockLightSource", StaticLightModules::blocks);
        return MixinModule.forMod("polytone_blocks", "polytone", "Polytone block lights", "polytone")
                .anchors(source.owner())
                .optInGroup(List.of("StaticLightPositionMixin"), List.of(OPTION), OPTION,
                        p -> source.matches(p) && setup(p))
                .optInPatch("NearestBlockLightsMixin", OPTION, p -> source.matches(p) && setup(p), source::patch)
                .build();
    }

    private static boolean setup(BytecodeProbe p) {
        var record = p.findClass(RECORD);
        var lights = p.findClass(BASE + "LightSource");
        return record != null && (record.access & ACC_FINAL) != 0
                && record.fields.stream().anyMatch(f -> f.name.equals("pos") && f.desc.equals("Lnet/minecraft/core/BlockPos;")
                && (f.access & (ACC_FINAL | ACC_STATIC)) == ACC_FINAL)
                && method(record, "pos", "()Lnet/minecraft/core/BlockPos;",
                "f108dd27a28c178557ce51f65e5112a6b63a1e24b3834259f5327ef32b3086c7") != null && lights != null
                && method(lights, "keepNearest", ARGS + ")V",
                "acabb45f73b9117613894d1e8b23a3f26273afa095103cbe33715287def55288") != null
                && MixinModules.matchesBody(p, "net.minecraft.core.BlockPos", "getCenter",
                "ea84e34816e54a15d40c88cd66f0a6d9c2984eeffdf2287befaac436cce87027")
                && MixinModules.matchesBody(p, "net.minecraft.world.phys.Vec3", "distanceToSqr",
                "3641b89d7b5254e1a82df6104cba88f1da7cf0a56e317ff2d6c2a63094829546");
    }

    private static Runnable blocks(ClassNode node) {
        if (!RenderWorkModules.body(node, "tick,lambda$tick$0",
                "3e7feb574b22706cc3703d5dfb91354141e37e9ab4d7a706aebf4030e03241c3")
                || node.methods.stream().anyMatch(m -> m.name.equals(CHOOSE))) return null;
        var tick = node.methods.stream().filter(m -> m.name.equals("tick")).findFirst().orElseThrow();
        return () -> {
            var call = (MethodInsnNode) BytecodeInstructions.of(tick).code()[43];
            var method = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, CHOOSE,
                    ARGS + "Lnet/minecraft/world/phys/Vec3;)V", null, null);
            var code = method.instructions;
            var original = new LabelNode();
            code.add(new VarInsnNode(ALOAD, 0));
            code.add(new VarInsnNode(ILOAD, 1));
            code.add(new VarInsnNode(ALOAD, 2));
            code.add(new VarInsnNode(ALOAD, 3));
            code.add(new LdcInsnNode(Type.getObjectType(RECORD.replace('.', '/'))));
            code.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/StaticLightRanks", "select",
                    ARGS + "Lnet/minecraft/world/phys/Vec3;Ljava/lang/Class;)Z", false));
            code.add(new JumpInsnNode(IFEQ, original));
            code.add(new InsnNode(RETURN));
            code.add(original);
            code.add(new FrameNode(F_SAME, 0, null, 0, null));
            code.add(new VarInsnNode(ALOAD, 0));
            code.add(new VarInsnNode(ILOAD, 1));
            code.add(new VarInsnNode(ALOAD, 2));
            code.add(call.clone(null));
            code.add(new InsnNode(RETURN));
            method.maxLocals = 4;
            method.maxStack = 5;
            node.methods.add(method);
            tick.instructions.insertBefore(call, new VarInsnNode(ALOAD, 2));
            call.name = CHOOSE;
            call.desc = method.desc;
            tick.maxStack = Math.max(4, tick.maxStack);
        };
    }
}
