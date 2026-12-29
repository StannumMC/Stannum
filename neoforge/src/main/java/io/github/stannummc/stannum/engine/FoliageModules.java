package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.RenderTarget.method;
import static org.objectweb.asm.Opcodes.*;

final class FoliageModules {
    private static final String BASE = "com.teamtea.eclipticseasons.";
    private static final String HELPER = "io/github/stannummc/stannum/compat/FoliageBlend";

    private FoliageModules() {}

    static MixinModule sereneSeasons() {
        var colors = new RenderTarget("sereneseasons.season.SeasonColorHandlers", node -> {
            if (!RenderWorkModules.body(node, "resolveColors,<clinit>",
                    "7997f7baa3abf5d21c9af29f042a68d62c4c6d8427b25bc7021851bbbbbc478e")) return null;
            var resolve = node.methods.stream().filter(m -> m.name.equals("resolveColors")).findFirst().orElseThrow();
            return () -> {
                var ops = BytecodeInstructions.of(resolve).code();
                resolve.instructions.remove(ops[86]);
                resolve.instructions.set(ops[87], new MethodInsnNode(INVOKESTATIC, HELPER, "overrides",
                        "(Lcom/google/common/collect/Multimap;Ljava/lang/Object;)Ljava/util/Iterator;", false));
            };
        });
        return MixinModule.forMod("sereneseasons_resolver", "sereneseasons", "Serene Seasons foliage", "sereneseasons")
                .anchors(colors.owner())
                .optInPatch("EmptyColorOverridesMixin", "stannum.emptyColorOverrides", colors::matches, colors::patch)
                .build();
    }

    static MixinModule ecliptic() {
        var emb = provider(false);
        var sodium = provider(true);
        return MixinModule.forMod("ecliptic_blend", "eclipticseasons", "Ecliptic Seasons foliage", "eclipticseasons")
                .anchors(emb.owner(), sodium.owner())
                .optInPatch("EmbeddiumLeafBlendMixin", "stannum.eclipticLeafBlend",
                        p -> compatible(p, false) && emb.matches(p), emb::patch)
                .optInPatch("SodiumLeafBlendMixin", "stannum.eclipticLeafBlend",
                        p -> compatible(p, true) && sodium.matches(p), sodium::patch)
                .build();
    }

    private static boolean compatible(BytecodeProbe p, boolean sodium) {
        String emb = "org.embeddedt.embeddium.impl.model.quad.ModelQuadView";
        String sod = "net.caffeinemc.mods.sodium.client.model.quad.ModelQuadView";
        if (!p.hasMethod(sodium ? sod : emb, sodium ? "sodium$getColorIndex" : "getColorIndex", "()I")
                || p.hasClass(sodium ? emb : sod)) return false;
        var colors = p.findClass(BASE + "common.util.ColorMixHelper");
        return colors != null && method(colors, "mix2d", "(IIIIFF)I",
                "d78ae07c6e26393ab158bb6dfcaca28c74ef6e4594ca04a3ca967d1041093166") != null
                && method(colors, "mixChannel", "(IIIIIIIII)I",
                "5e33394cb395680fc9db55280e66694ff1beb30663bdeec6c30b4a89868904dd") != null
                && method(colors, "mixByte", "(IIII)I",
                "2c12efbca3dec400bbf7b6273a4514f0c80442eecfaabf16d2201f93a74aff5a") != null
                && method(colors, "normalizedFloatToByte", "(F)I",
                "aad939e6898dab82c95a721b9f3aaa06a1fc725668fac6f45841832e0b365581") != null;
    }

    private static RenderTarget provider(boolean sodium) {
        String root = sodium ? "net/caffeinemc/mods/sodium/client" : "org/embeddedt/embeddium/impl";
        String level = sodium ? root + "/world/LevelSlice" : "org/embeddedt/embeddium/api/render/chunk/EmbeddiumBlockAndTintGetter";
        String desc = "(L" + level + ";Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos$MutableBlockPos;"
                + "L" + root + "/model/quad/ModelQuadView;Lnet/minecraft/world/level/block/state/BlockState;I)I";
        String provider = sodium ? "sodium.Sodium" : "embeddium.Embeddium";
        return new RenderTarget(BASE + "compat." + provider + "BlenderColorProvider", node -> {
            var vertex = method(node, "getVertexColor", desc, sodium
                    ? "f16f0b3d6af291a045d1e8af048781c6c4075350fb055fd4bee777ca4070884a"
                    : "688330a04fa9d60e86e0d02da5ce961146ef1469a63901cafe8b8dd075c748d5");
            if (vertex == null) return null;
            return () -> ((MethodInsnNode) BytecodeInstructions.of(vertex).code()[119]).owner = HELPER;
        });
    }
}
