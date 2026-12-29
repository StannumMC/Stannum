package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.RenderTarget.method;
import static org.objectweb.asm.Opcodes.*;

final class UniformListenerModules {
    private static final String UNIFORM = "net.irisshaders.iris.gl.uniform.";
    private static final String NOTIFIER = "net/irisshaders/iris/gl/state/ValueUpdateNotifier";
    private static final String DESC = "L" + NOTIFIER + ";";
    private static final String SLOT = "stannum$intListener";
    private static final String CALLBACK = "Ljava/lang/Runnable;";

    private UniformListenerModules() {}

    static MixinModule module(String mod) {
        var value = new RenderTarget(UNIFORM + "IntUniform", UniformListenerModules::resolve);
        return MixinModule.forMod(mod + "_listeners", "oculus", "Shader integer uniform listeners", mod)
                .anchors(value.owner())
                .optInPatch("IntUniformListenerMixin", "stannum.irisIntListener", p -> value.matches(p)
                        && owners(p), value::patch)
                .build();
    }

    private static boolean owners(BytecodeProbe probe) {
        var programs = probe.findClass("net.irisshaders.iris.layer.GbufferPrograms");
        var base = probe.findClass(UNIFORM + "Uniform");
        if (programs == null || base == null || base.fields.stream().noneMatch(f -> f.name.equals("notifier")
                && f.desc.equals(DESC) && (f.access & (ACC_STATIC | ACC_FINAL)) == ACC_FINAL)
                || method(base, "<init>", "(I" + DESC + ")V",
                "60c78c5847c1af5e32385119c912af0813828800e525ca79da22626911066d7e") == null
                || method(programs, "runPhaseChangeNotifier", "()V",
                "1ea27367516b99d4cdb085627466a6fcc43a89f614f23217e84b1f45940c6d7d") == null
                || method(programs, "runFallbackEntityListener", "()V",
                "ac82b11e4ee68ea889363e56bc0d1cda8136eff4f19a4bbc790269f3b1f5d160") == null
                || method(programs, "lambda$static$0", "(" + CALLBACK + ")V",
                "8cedf79affe0988b695af285511567742ed65f54e715895f348604433a840eb4") == null
                || method(programs, "lambda$static$1", "(" + CALLBACK + ")V",
                "b38db9324ffe0161bb4a39d4672896536df9ebaa397bed7bfaeb8c6babe7322d") == null) return false;
        for (var m : programs.methods) {
            if (!"<clinit>".equals(m.name)) continue;
            var code = BytecodeInstructions.of(m).code();
            if (code.length != 5) return false;
            for (int i = 0; i < 2; i++) {
                String name = i == 0 ? "phaseChangeNotifier" : "fallbackEntityNotifier";
                if (!lambda(code[i * 2], programs.name, "lambda$static$" + i, H_INVOKESTATIC, "(" + CALLBACK + ")V")
                        || !member(PUTSTATIC, "net/irisshaders/iris/gl/state/StateUpdateNotifiers", name, DESC)
                        .test(code[i * 2 + 1])) return false;
            }
            return true;
        }
        return false;
    }

    private static boolean lambda(AbstractInsnNode op, String owner, String target, int tag, String descriptor) {
        return op instanceof InvokeDynamicInsnNode call && call.bsm.equals(BytecodeInstructions.LAMBDA_METAFACTORY)
                && call.bsmArgs.length == 3 && call.bsmArgs[1] instanceof Handle h && h.getOwner().equals(owner)
                && h.getName().equals(target) && h.getTag() == tag && h.getDesc().equals(descriptor);
    }

    private static Runnable resolve(ClassNode node) {
        if (node.fields.stream().anyMatch(f -> f.name.equals(SLOT) || f.name.equals("notifier"))
                || node.methods.stream().anyMatch(m -> m.name.equals(SLOT))
                || method(node, "updateValue", "()V", "c4b93fd2e1e55956b3e701155c63cf537ebf69df8a6ebc0adc4979d63e54de3b") == null
                || method(node, "<init>", "(ILjava/util/function/IntSupplier;" + DESC + ")V",
                "0d4966a787407f2b5885dc95e158c5623a05dfb164b3be9fe82795a995d0466d") == null) return null;
        for (var update : node.methods) {
            if (!"update".equals(update.name) || !"()V".equals(update.desc) || !update.tryCatchBlocks.isEmpty()) continue;
            var view = BytecodeInstructions.of(update);
            var code = view.code();
            if (code.length != 11 || !view.jumpsTo(4, 10) || code[4].getOpcode() != IFNULL
                    || !member(INVOKEVIRTUAL, node.name, "updateValue", "()V").test(code[1])
                    || !member(GETFIELD, node.name, "notifier", DESC).test(code[3])
                    || !member(GETFIELD, node.name, "notifier", DESC).test(code[6])
                    || !lambda(code[8], node.name, "updateValue", H_INVOKEVIRTUAL, "()V")
                    || !member(INVOKEINTERFACE, NOTIFIER, "setListener", "(" + CALLBACK + ")V").test(code[9])) return null;
            for (int i : new int[]{0, 2, 5, 7}) if (!BytecodeInstructions.variable(ALOAD, 0).test(code[i])) return null;
            return () -> {
                node.fields.add(new FieldNode(ACC_PRIVATE | ACC_SYNTHETIC, SLOT, CALLBACK, null, null));
                var method = listener(node.name, code[8]);
                node.methods.add(method);
                update.instructions.set(code[8], new MethodInsnNode(INVOKESPECIAL, node.name, SLOT, method.desc, false));
            };
        }
        return null;
    }

    private static MethodNode listener(String owner, AbstractInsnNode factory) {
        var method = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC, SLOT, "()" + CALLBACK, null, null);
        var out = method.instructions;
        var external = new LabelNode();
        var create = new LabelNode();
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new FieldInsnNode(GETFIELD, owner, "notifier", DESC));
        out.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/oculus/UniformListenerOwner",
                "internal", "(" + DESC + ")Z", false));
        out.add(new JumpInsnNode(IFEQ, external));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new FieldInsnNode(GETFIELD, owner, SLOT, CALLBACK));
        out.add(new JumpInsnNode(IFNULL, create));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new FieldInsnNode(GETFIELD, owner, SLOT, CALLBACK));
        out.add(new InsnNode(ARETURN));
        out.add(create);
        out.add(new FrameNode(F_SAME, 0, null, 0, null));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(factory.clone(null));
        out.add(new InsnNode(DUP_X1));
        out.add(new FieldInsnNode(PUTFIELD, owner, SLOT, CALLBACK));
        out.add(new InsnNode(ARETURN));
        out.add(external);
        out.add(new FrameNode(F_SAME, 0, null, 0, null));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(factory.clone(null));
        out.add(new InsnNode(ARETURN));
        method.maxLocals = 1;
        method.maxStack = 3;
        return method;
    }
}
