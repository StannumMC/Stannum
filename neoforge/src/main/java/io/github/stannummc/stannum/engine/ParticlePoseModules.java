package io.github.stannummc.stannum.engine;

import java.util.List;
import static io.github.stannummc.stannum.engine.RenderTarget.method;

final class ParticlePoseModules {
    private static final String ARGS = "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F";

    private ParticlePoseModules() {}

    static MixinModule leaves() {
        String particle = "de.cheaterpaul.fallingleaves.util.FallingLeafParticle";
        String key = "stannum.groundedLeafPose";
        return MixinModule.forMod("fallingleaves_pose", "fallingleaves", "Falling Leaves ground rotation", "fallingleaves")
                .anchors(particle)
                .optInGroup(List.of("GroundedLeafMixin"), List.of(key), key, p -> {
                    var node = p.findClass(particle);
                    return node != null && (method(node, "render", ARGS + ")V",
                            "52b7dbadf41f862efa4eeb049865113fe4ccb77ae3af6cc89cf2c308b58dbfe1") != null
                            || method(node, "render", ARGS + ")V",
                            "98e1d33c1bca3c8a20fe047a5c8929b9edb520fb767f4f557a521be79942e760") != null);
                }).build();
    }

    static MixinModule rain() {
        String particle = "pigcart.particlerain.particle.CustomParticle";
        String key = "stannum.rainInclination";
        return MixinModule.forMod("particlerain_angle", "particlerain", "Particle Rain inclination", "particlerain")
                .anchors(particle)
                .optInGroup(List.of("VelocityAngleMixin"), List.of(key), key, p -> {
                    var node = p.findClass(particle);
                    String render = ARGS + "Lorg/joml/Vector3f;)V";
                    return node != null && method(node, "velocityAngle", "(Lorg/joml/Vector3f;)F",
                            "c76a61b66903688eb7fc6393a1529528b0bf0544260240d0dc113b5fe7dc7072") != null
                            && (method(node, "renderVelocityQuad", render,
                            "d48b153326ac0e642f2d514894e36491ed60d4abbc2269da6f8cb4cad213b090") != null
                            || method(node, "renderVelocityQuad", render,
                            "43bc5a8f1c268700d5f071d3a82c3202cf0887cc42068d6d5ed4242f59cfc583") != null);
                }).build();
    }
}
