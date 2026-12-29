package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static org.objectweb.asm.Opcodes.*;

final class CloudSampleModules {
    private static final String BASE = "com.qendolin.betterclouds.clouds.ChunkedGenerator";
    private static final String LIST = "Lit/unimi/dsi/fastutil/objects/ObjectArrayList;";
    private static final String BOX = "Lnet/minecraft/world/phys/AABB;";
    private static final String HELPER = "io/github/stannummc/stannum/compat/CloudSampleBounds";

    private CloudSampleModules() {}

    static MixinModule module() {
        var points = new RenderTarget(BASE + "$Task", CloudSampleModules::generate);
        return MixinModule.forMod("betterclouds_samples", "betterclouds", "Better Clouds samples", "betterclouds")
                .anchors(points.owner())
                .patch("CloudSampleMixin", "stannum.cloudSampleBounds", p -> points.matches(p)
                        && p.hasMethod(BASE + "$SamplePoints", "<init>", "(" + BOX + LIST + ")V")
                        && vanillaBounds(p.findClass("net.minecraft.world.phys.AABB")), points::patch)
                .build();
    }

    private static boolean vanillaBounds(ClassNode box) {
        return box != null && RenderTarget.method(box, "<init>", "(DDDDDD)V",
                "957afcfed1afcab70917ef313b70ff01966afde86648c91064903fff74a79708") != null
                && RenderTarget.method(box, "minmax", "(" + BOX + ")" + BOX,
                "2ab16de249213cfd8abb6c1f7dc2016b38ede846ccc65827b8329eb970f4c4b1") != null;
    }

    private static Runnable generate(ClassNode node) {
        var method = RenderTarget.method(node, "genSamplePoints", "(IIIIIIF)L" + BASE.replace('.', '/') + "$SamplePoints;",
                "4740ed07c2cfba8a68f08504178450c1a8f659cbe917862ab640d0182b169f5b");
        if (method == null) return null;
        return () -> {
            var ops = BytecodeInstructions.of(method).code();
            var code = method.instructions;
            code.set(ops[28], new InsnNode(ICONST_0));
            // No point escapes until the sample record is built. Remove only the per-point minmax diamond.
            for (AbstractInsnNode cur = ops[188], next; cur != ops[196]; cur = next) {
                next = cur.getNext();
                code.remove(cur);
            }
            code.set(ops[198], new MethodInsnNode(INVOKESTATIC, HELPER, "add", "(" + LIST + BOX + ")V", false));
            code.remove(ops[199]);
            code.insertBefore(ops[217], new VarInsnNode(ALOAD, 13));
            code.set(ops[217], new MethodInsnNode(INVOKESTATIC, HELPER, "bounds", "(" + LIST + ")" + BOX, false));
        };
    }
}
