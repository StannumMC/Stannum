package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.guard.PortContracts;
import org.objectweb.asm.tree.*;

import java.util.List;
import static org.objectweb.asm.Opcodes.*;

final class RenderWorkModules {
    private RenderWorkModules() {}

    static List<MixinModule> all() {
        var mesh = EmbeddiumMeshWork.module("org.embeddedt.embeddium.impl.render.chunk.sorting.TranslucentQuadAnalyzer",
                "org.embeddedt.embeddium.impl.world", true);
        return List.of(mesh.build(), RenderProgramWork.uniforms("iris"), RenderProgramWork.animation(), ambientSounds(),
                ContraptionLightWork.module(true), FlywheelFrameModules.flywheel(), physics(), immediatelyFast(),
                ChunkSamplingModules.fusion(), ChunkSamplingModules.sodium(), ChunkSamplingModules.entityCulling(),
                ComboModules.betterCombat(), RenderGraphModules.module("iris"), CloudSampleModules.module(),
                WorldIconModules.module(), HudTextModules.neat(), HudTextModules.jade(), LightTrackerModules.module(),
                FrameQuadModules.framedBlocks(), FrameQuadModules.culling(), UniformListenerModules.module("iris"),
                DebugTextModules.module(), PlayerAngleModules.module(), ParticlePoseModules.leaves(),
                ParticlePoseModules.rain(), FoliageModules.sereneSeasons(), FoliageModules.ecliptic(), SoundPhysicsModules.module(),
                TickerRemovalModules.module(), TransitionModules.gecko(), TransitionModules.journeyMap(), WaypointModules.module(),
                StaticLightModules.module(), ZoomModules.module(), TextureLookupModules.module(),
                KeyframeModules.module(), LightCellModules.module(), SegmentListModules.module(), SkinLayerModules.module(),
                HudGeometry.appleSkin(), LightUpdateWork.module(true));
    }

    static boolean body(ClassNode node, String methods, String expected) {
        return expected.equals(PortContracts.fingerprint(new PortContracts.Contract(node.name, methods, ""), node));
    }

    private static MixinModule physics() {
        var fire = new RenderTarget("net.diebuddies.physics.smoke.fire.MobFireRenderCollector",
                RenderWorkModules::fireCollector);
        return MixinModule.forMod("physicsmod_fire", "physicsmod", "Physics Mod mob fire", "physicsmod")
                .anchors(fire.owner())
                .patch("MobFireSlotMixin", "stannum.mobFireSlot", fire::matches, fire::patch)
                .build();
    }

    private static Runnable fireCollector(ClassNode node) {
        if (node.fields.stream().noneMatch(f -> "CONTEXT".equals(f.name) && f.desc.equals("Ljava/lang/ThreadLocal;")
                && (f.access & (ACC_PRIVATE | ACC_STATIC | ACC_FINAL)) == (ACC_PRIVATE | ACC_STATIC | ACC_FINAL))) return null;
        var discard = RenderTarget.method(node, "discard", "()V",
                "9dd863d8b5bc6409e54023272b0abffb052dcaa2f8c73dedc7bb85ef187ea86f");
        var finish = RenderTarget.method(node, "finish", "()V",
                "180bbd5f341868ad9ecddedc3a2207d283cfab1892d5e2a271658932373a18bc");
        if (discard == null || finish == null || RenderTarget.method(node, "<clinit>", "()V",
                "ccf9c65094eaaa3752bbe2ab939c6e8db6b6870c8dd981108b5162cd4cc0d549") == null) return null;
        return () -> {
            // A plain ThreadLocal has a null initial value. Release the context at all three original sites.
            for (var method : List.of(discard, finish)) {
                for (var op : method.instructions.toArray()) {
                    if (op instanceof MethodInsnNode call && call.owner.equals("java/lang/ThreadLocal")
                            && call.name.equals("remove")) {
                        method.instructions.insertBefore(call, new InsnNode(ACONST_NULL));
                        call.name = "set";
                        call.desc = "(Ljava/lang/Object;)V";
                    }
                }
                method.maxStack = Math.max(method.maxStack, 2);
            }
        };
    }

    private static MixinModule immediatelyFast() {
        var order = new RenderTarget("net.raphimc.immediatelyfast.feature.core.BatchableBufferSource", node -> {
            var method = RenderTarget.method(node, "getLayerOrder", "(Lnet/minecraft/client/renderer/RenderType;)I",
                    "4c4824dc5d58ecc826e3eee9eda14c69d463fd11f0efe46274074ada83237452");
            if (method == null) return null;
            return () -> {
                var code = BytecodeInstructions.of(method).code();
                method.instructions.remove(code[48]);
                method.instructions.remove(code[49]);
                method.instructions.set(code[50], new MethodInsnNode(INVOKESTATIC,
                        "io/github/stannummc/stannum/compat/WolfTextureOrder", "matches",
                        "(Lnet/minecraft/resources/ResourceLocation;)Z", false));
            };
        });
        return MixinModule.forMod("immediatelyfast_order", "immediatelyfast", "ImmediatelyFast layer order", "immediatelyfast")
                .anchors(order.owner())
                .patch("WolfTextureOrderMixin", "stannum.wolfTextureOrder", p -> order.matches(p)
                        && MixinModules.matchesBody(p, "net.minecraft.resources.ResourceLocation", "getNamespace,getPath,toString",
                        "453a66390b2baa5db0e357107c5677fe2061b33b6b421ef0488f485239b6f51c"), order::patch)
                .build();
    }

    private static MixinModule ambientSounds() {
        var scan = new RenderTarget("team.creative.ambientsounds.environment.pocket.AirPocketScanner",
                RenderWorkModules::directions);
        return MixinModule.forMod("ambientsounds", "ambientsounds", "AmbientSounds", "ambientsounds")
                .anchors(scan.owner())
                .patch("PocketDirectionMixin", "stannum.pocketDirection", p ->
                        p.findMod("creativecore") != null && scan.matches(p), scan::patch)
                .build();
    }

    private static Runnable directions(ClassNode node) {
        var scan = RenderTarget.method(node, "scan", "(Lnet/minecraft/world/level/Level;IL" + node.name
                + "$BlockPosInspection;)V", "0d6ecba12a23138cead8bc4678e09e68ba9f35addae9b237cd64152218576296");
        if (scan == null) return null;
        return () -> {
            // Leave the length guard and threshold in place. The private values array cannot escape.
            var code = BytecodeInstructions.of(scan).code();
            scan.instructions.remove(code[170]);
            scan.instructions.set(code[172], new MethodInsnNode(INVOKESTATIC,
                    "io/github/stannummc/stannum/compat/PocketDirection", "at", "(I)Lnet/minecraft/core/Direction;", false));
        };
    }
}
