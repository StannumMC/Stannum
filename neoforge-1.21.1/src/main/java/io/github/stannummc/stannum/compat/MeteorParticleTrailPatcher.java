package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import org.objectweb.asm.tree.*;

import static org.objectweb.asm.Opcodes.*;

/** Bypass only the OctoLib RETURN callback when its live particle registry is empty. */
public final class MeteorParticleTrailPatcher {
    private static final String REGISTRY = "it/hurts/octostudios/octolib/module/particle/trail/ParticleTrailRegistry";
    private static final String CIR = "org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable";

    private MeteorParticleTrailPatcher() {}

    public static void patch(ClassNode owner) {
        for (var m : owner.methods) {
            if (!"createParticle".equals(m.name) || !m.desc.equals("(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)"
                    + "Lnet/minecraft/client/particle/Particle;")) continue;
            var body = BytecodeInstructions.of(m);
            var code = body.code();
            for (int i = code.length - 1; i >= 19; i--) {
                if (!(code[i] instanceof MethodInsnNode call) || !call.owner.equals(owner.name)
                        || !call.name.endsWith("$injectTrail") || i + 1 == code.length || code[i + 1].getOpcode() != ARETURN
                        || !octoHandler(owner, call)) continue;
                int start = i - 18;
                if (code[start].getOpcode() != DUP || !(code[start + 1] instanceof VarInsnNode slot)
                        || slot.getOpcode() != ASTORE || slot.var < 14
                        || !(code[start + 2] instanceof TypeInsnNode type) || type.getOpcode() != NEW || !CIR.equals(type.desc)
                        || code[start + 3].getOpcode() != DUP || !(code[start + 4] instanceof LdcInsnNode id)
                        || !"createParticle".equals(id.cst) || code[start + 5].getOpcode() != ICONST_0
                        || !BytecodeInstructions.variable(ALOAD, slot.var).test(code[start + 6])
                        || !BytecodeInstructions.member(INVOKESPECIAL, CIR, "<init>", "(Ljava/lang/String;ZLjava/lang/Object;)V").test(code[start + 7])
                        || !BytecodeInstructions.variable(ASTORE, slot.var).test(code[start + 8])
                        || !BytecodeInstructions.variable(ALOAD, 0).test(code[start + 9])
                        || !BytecodeInstructions.variable(ALOAD, 1).test(code[start + 10])
                        || !BytecodeInstructions.variable(ALOAD, slot.var).test(code[i - 1])) continue;
                boolean match = true;
                for (int arg = 0; arg < 6; arg++) {
                    if (!BytecodeInstructions.variable(DLOAD, 2 + arg * 2).test(code[start + 11 + arg])) match = false;
                }
                if (!match) continue;
                var guard = new InsnList();
                var resume = new LabelNode();
                guard.add(new FieldInsnNode(GETSTATIC, REGISTRY, "classProviders", "Ljava/util/Map;"));
                guard.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/Map", "isEmpty", "()Z", true));
                guard.add(new JumpInsnNode(IFNE, resume));
                m.instructions.insertBefore(code[start], guard);
                m.instructions.insert(call, resume);
            }
        }
    }

    private static boolean octoHandler(ClassNode owner, MethodInsnNode call) {
        for (var method : owner.methods) {
            if (method.name.equals(call.name) && method.desc.equals(call.desc)) {
                return "it.hurts.octostudios.octolib.mixin.ParticleEngineMixin".equals(BytecodeInstructions.mergedOwner(method));
            }
        }
        return false;
    }
}
