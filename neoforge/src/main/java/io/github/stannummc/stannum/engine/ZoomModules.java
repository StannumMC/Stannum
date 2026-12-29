package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;
import static io.github.stannummc.stannum.engine.RenderTarget.method;
import static org.objectweb.asm.Opcodes.*;

final class ZoomModules {
    private static final String ROOT = "com.github.exopandora.shouldersurfing.client.";
    private static final String OWNER = ROOT + "world.phys.ObjectPicker";
    private static final String CLIPPER = "io/github/stannummc/stannum/compat/ZoomClipper";

    private ZoomModules() {}

    static MixinModule module() {
        var pick = new RenderTarget(OWNER, ZoomModules::picker);
        var zoom = new RenderTarget(ROOT + "ShoulderSurfingCamera", ZoomModules::maxZoom);
        String switchKey = "stannum.zoomMiss";
        return MixinModule.forMod("shouldersurfing_zoom", "shouldersurfing", "Shoulder Surfing zoom rays", "shouldersurfing")
                .anchors(OWNER)
                .optInPatch("ZoomPickerMixin", switchKey, p -> pick.matches(p) && zoom.matches(p) && vanilla(p), pick::patch)
                .optInPatch("ZoomDistanceMixin", switchKey, p -> pick.matches(p) && zoom.matches(p) && vanilla(p), zoom::patch)
                .build();
    }

    private static boolean vanilla(BytecodeProbe p) {
        return MixinModules.matchesBody(p, "net.minecraft.world.level.ClipContext", "getFrom,getTo",
                "3ecbcba0b0bb3bb6a0e7d688734993941f467fa70948698e02a365cd8217577a")
                && MixinModules.matchesBody(p, "net.minecraft.world.level.BlockGetter", "traverseBlocks",
                "4ce8d401e6259fe11d390a6aee50f353f46ae5bf83b6ee24f4983cd748d97a6a")
                && MixinModules.matchesBody(p, "net.minecraft.world.phys.BlockHitResult", "getType,miss",
                "b971fc8513010187f1aded30997f3a779d42304842bd1f1b3486bfe1ac7c9055");
    }

    private static Runnable picker(ClassNode node) {
        if (node.interfaces.contains(CLIPPER) || node.methods.stream().anyMatch(m -> m.name.equals("stannum$zoomClip"))
                || !RenderWorkModules.body(node, "clip,lambda$clip$1,lambda$clip$0",
                "ed3ec4f3f0c9067e434b385806b82a82159e8c690283fef4727c61462e862e6e")) return null;
        var clip = node.methods.stream().filter(m -> m.name.equals("clip")).findFirst().orElseThrow();
        return () -> {
            var copy = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, "stannum$zoomClip", clip.desc, null, null);
            clip.accept(copy);
            // Leave the original per-block BiFunction and the complete traverseBlocks invocation intact.
            var factory = BytecodeInstructions.of(copy).code()[8];
            copy.instructions.set(factory, new MethodInsnNode(INVOKESTATIC, CLIPPER, "missFactory",
                    "()Ljava/util/function/Function;", true));
            node.methods.add(copy);
            node.interfaces.add(CLIPPER);
        };
    }

    private static Runnable maxZoom(ClassNode node) {
        var max = method(node, "maxZoom", "(Lnet/minecraft/client/Camera;Lnet/minecraft/world/entity/Entity;"
                + "Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/phys/Vec3;F)D",
                "f81543679ff2180da8dda053f81bfdc0e7e5698bece2e38916bb881765b40712");
        if (max == null) return null;
        return () -> {
            var clip = (MethodInsnNode) BytecodeInstructions.of(max).code()[133];
            max.instructions.set(clip, new MethodInsnNode(INVOKESTATIC, CLIPPER, "distance",
                    "(L" + clip.owner + ";" + clip.desc.substring(1), true));
        };
    }
}
