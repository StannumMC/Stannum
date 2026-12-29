package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import java.util.ArrayList;
import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static io.github.stannummc.stannum.engine.RenderTarget.method;
import static org.objectweb.asm.Opcodes.*;

final class LightTrackerModules {
    private static final String MOD = "toni.sodiumdynamiclights.SodiumDynamicLights";
    private static final String MIXIN = "toni.sodiumdynamiclights.mixin.lightsource.EntityMixin";
    private static final String TARGET = "net.minecraft.world.entity.Entity";
    private static final String PREFIX = "sodium_dynamic_lights$";
    private static final String FIELD = PREFIX + "trackedLitChunkPos";
    private static final String SET = "it/unimi/dsi/fastutil/longs/LongOpenHashSet";
    private static final String DESC = "L" + SET + ";";
    private static final String RENDERER = "(Lnet/minecraft/client/renderer/LevelRenderer;)";

    private LightTrackerModules() {}

    static MixinModule module() {
        var target = new RenderTarget(TARGET, LightTrackerModules::plan);
        return MixinModule.forMod("sdl_entity", "sodiumlights", "Sodium Dynamic Lights entities", "sodium_dynamic_lights")
                .anchors(MOD)
                .optInPatch("LightTrackerMixin", "stannum.emptyEntityLights", LightTrackerModules::compatible, target::patch)
                .build();
    }

    private static boolean compatible(BytecodeProbe probe) {
        var mod = probe.findClass(MOD);
        var mixin = probe.findClass(MIXIN);
        return mod != null && mixin != null && probe.hasClass(TARGET)
                && method(mod, "updateTrackedChunks", "(Lnet/minecraft/core/BlockPos;" + DESC + DESC + ")V",
                "90f2314609e822a24cc6c08abec880fa371b6d03f8b2993f14feae66ff1fddcb") != null
                && method(mixin, "<init>", "()V",
                "ab040395c45b9d7760600c579e3d02ddfb55fef9fbd0b69ae90597af1442d444") != null && plan(mixin) != null;
    }

    private static Runnable plan(ClassNode node) {
        if (node.fields.stream().noneMatch(f -> FIELD.equals(f.name) && DESC.equals(f.desc)
                && (f.access & (ACC_STATIC | ACC_PRIVATE)) == ACC_PRIVATE)) return null;
        var update = method(node, PREFIX + "updateDynamicLight", RENDERER + "Z",
                "1e68a06bdaf5b06ec525860a291a0b648052d5086d46c041a19ca0571fea7d1f");
        var schedule = method(node, PREFIX + "scheduleTrackedChunksRebuild", RENDERER + "V",
                "0a5b51d7597bbd5c2ba1156f2f976fc8455c83cc9d5d865b005c62674233dc9b");
        if (update == null || schedule == null) return null;
        var constructors = new ArrayList<Runnable>();
        for (var m : node.methods) {
            if (m == update || m == schedule) continue;
            boolean found = false;
            for (var op : m.instructions) {
                if (!(op instanceof FieldInsnNode f) || !f.owner.equals(node.name) || !FIELD.equals(f.name)) continue;
                if (found || !m.name.equals("<init>")) return null;
                var body = BytecodeInstructions.of(m);
                int i = java.util.Arrays.asList(body.code()).indexOf(f) - 4;
                if (!body.matches(i, List.of(variable(ALOAD, 0),
                        x -> x instanceof TypeInsnNode t && t.getOpcode() == NEW && SET.equals(t.desc),
                        opcode(DUP), member(INVOKESPECIAL, SET, "<init>", "()V"),
                        member(PUTFIELD, node.name, FIELD, DESC)))) return null;
                found = true;
                constructors.add(() -> {
                    m.instructions.set(body.code()[i + 1], new InsnNode(ACONST_NULL));
                    m.instructions.remove(body.code()[i + 2]);
                    m.instructions.remove(body.code()[i + 3]);
                });
            }
        }
        if (constructors.isEmpty()) return null;
        // The upstream update helper explicitly accepts null as the old set. Never share mutable sets.
        return () -> {
            var iterator = BytecodeInstructions.of(schedule).code()[7];
            schedule.instructions.set(iterator, new MethodInsnNode(INVOKESTATIC,
                    "io/github/stannummc/stannum/compat/TrackedLightChunks", "previous",
                    "(" + DESC + ")Lit/unimi/dsi/fastutil/longs/LongIterator;", false));
            constructors.forEach(Runnable::run);
        };
    }
}
