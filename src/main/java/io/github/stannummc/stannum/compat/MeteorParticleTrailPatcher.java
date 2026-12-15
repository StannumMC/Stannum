package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Atomic {@code postApply} ASM patcher on {@code net.minecraft.client.particle.ParticleEngine}
 * that prepends a zero-allocation fast-skip guard to {@code meteor_shower}'s merged
 * {@code ParticleEngineMixin.createParticle} handler when no particle trail keys are configured.
 */
public final class MeteorParticleTrailPatcher {
    private static final String PARTICLE_ENGINE = "net.minecraft.client.particle.ParticleEngine";
    private static final String METEOR_PARTICLE_MIXIN =
            "net.exmo.meteor_shower.mixin.trails.particle.ParticleEngineMixin";
    private static final String TRAIL_CONFIG_OWNER = "net/exmo/meteor_shower/config/TrailConfig";
    private static final String OCTO_RENDER_MANAGER_OWNER =
            "it/hurts/octostudios/octolib/modules/particles/OctoRenderManager";
    private static final String COMPAT_OWNER = "io/github/stannummc/stannum/compat/MeteorShowerTrailCompat";
    private static final String SKIP_METHOD = "shouldSkipParticleTrailLookup";
    private static final String SKIP_DESC = "()Z";

    private MeteorParticleTrailPatcher() {}

    public static boolean isCompatible(BytecodeProbe probe) {
        if (probe == null || !MeteorShowerTrailCompat.ENABLED) {
            return false;
        }
        try {
            if (!probe.hasClass(PARTICLE_ENGINE)
                    || !probe.hasClass(METEOR_PARTICLE_MIXIN)
                    || !probe.hasClass("it.hurts.octostudios.octolib.modules.particles.OctoRenderManager")) {
                return false;
            }
            if (!MeteorShowerTrailCompat.matchesConfigManagerContract(probe)) {
                return false;
            }
            String desc = "(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD"
                    + "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V";
            boolean readsConfig = probe.methodCalls(METEOR_PARTICLE_MIXIN, "createParticle", desc,
                    "net.exmo.meteor_shower.config.TrailConfig", "getEntityTrails", "()Ljava/util/Map;")
                    || probe.methodCalls(METEOR_PARTICLE_MIXIN, "createParticle", desc,
                    "net.exmo.meteor_shower.config.TrailConfig", "getParticleTrails", "()Ljava/util/Map;");
            return readsConfig && probe.methodCalls(METEOR_PARTICLE_MIXIN, "createParticle", desc,
                    "it.hurts.octostudios.octolib.modules.particles.OctoRenderManager",
                    "registerProvider", "(Lit/hurts/octostudios/octolib/modules/particles/RenderProvider;)V");
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("meteorShowerParticleTrailSkip",
                    "MeteorParticleTrailPatcher.isCompatible", failure);
            return false;
        }
    }

    public static boolean patch(ClassNode targetClass) {
        if (!MeteorShowerTrailCompat.ENABLED || targetClass == null || targetClass.methods == null) {
            return false;
        }
        try {
            MethodNode candidate = null;
            for (MethodNode method : targetClass.methods) {
                if (!isMeteorCreateParticleHandler(method)) {
                    continue;
                }
                if (candidate != null) {
                    // Ambiguous multiple matching handlers — do not mutate anything.
                    return false;
                }
                candidate = method;
            }
            if (candidate == null || alreadyPatched(candidate)) {
                return false;
            }

            InsnList guard = new InsnList();
            LabelNode continueLabel = new LabelNode();
            guard.add(new MethodInsnNode(Opcodes.INVOKESTATIC, COMPAT_OWNER, SKIP_METHOD, SKIP_DESC, false));
            guard.add(new JumpInsnNode(Opcodes.IFEQ, continueLabel));
            guard.add(new InsnNode(Opcodes.RETURN));
            guard.add(continueLabel);
            candidate.instructions.insert(guard);
            return true;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("meteorShowerParticleTrailSkip",
                    "MeteorParticleTrailPatcher.patch", failure);
            return false;
        }
    }

    private static boolean isMeteorCreateParticleHandler(MethodNode method) {
        if (method == null || method.name == null || method.desc == null || method.instructions == null) {
            return false;
        }
        if (!method.name.contains("createParticle") || !method.desc.endsWith(")V")) {
            return false;
        }
        if (!method.desc.contains("Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;")) {
            return false;
        }
        boolean callsTrailConfig = false;
        boolean callsOctoRegister = false;
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode call) {
                if (TRAIL_CONFIG_OWNER.equals(call.owner)
                        && ("getEntityTrails".equals(call.name) || "getParticleTrails".equals(call.name))
                        && "()Ljava/util/Map;".equals(call.desc)) {
                    callsTrailConfig = true;
                } else if (OCTO_RENDER_MANAGER_OWNER.equals(call.owner)
                        && "registerProvider".equals(call.name)) {
                    callsOctoRegister = true;
                }
            }
        }
        return callsTrailConfig && callsOctoRegister;
    }

    private static boolean alreadyPatched(MethodNode method) {
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode call
                    && COMPAT_OWNER.equals(call.owner)
                    && SKIP_METHOD.equals(call.name)) {
                return true;
            }
        }
        return false;
    }
}
