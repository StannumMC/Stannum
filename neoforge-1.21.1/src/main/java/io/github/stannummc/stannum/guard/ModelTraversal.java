package io.github.stannummc.stannum.guard;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;

/** Only the exact getAllParts().forEach(ModelPart::resetPose) sequence is eligible. */
final class ModelTraversal {
    private static final String PART = "net/minecraft/client/model/geom/ModelPart";
    private static final Handle RESET = new Handle(Opcodes.H_INVOKEVIRTUAL, PART, "resetPose", "()V", false);

    private ModelTraversal() {}

    static int patch(ClassNode node) {
        int changed = 0;
        for (var method : node.methods) {
            var insns = method.instructions;
            for (var cursor = insns.getFirst(); cursor != null; cursor = cursor.getNext()) {
                if (!(cursor instanceof MethodInsnNode parts) || parts.getOpcode() != Opcodes.INVOKEVIRTUAL
                        || !PART.equals(parts.owner) || !"getAllParts".equals(parts.name)
                        || !"()Ljava/util/stream/Stream;".equals(parts.desc)
                        || !(parts.getNext() instanceof InvokeDynamicInsnNode action)
                        || !"accept".equals(action.name) || !"()Ljava/util/function/Consumer;".equals(action.desc)
                        || !"java/lang/invoke/LambdaMetafactory".equals(action.bsm.getOwner())
                        || !"metafactory".equals(action.bsm.getName()) || action.bsmArgs.length != 3
                        || !RESET.equals(action.bsmArgs[1])
                        || !(action.getNext() instanceof MethodInsnNode consume)
                        || consume.getOpcode() != Opcodes.INVOKEINTERFACE
                        || !"java/util/stream/Stream".equals(consume.owner) || !"forEach".equals(consume.name)
                        || !"(Ljava/util/function/Consumer;)V".equals(consume.desc)) continue;
                var call = new MethodInsnNode(Opcodes.INVOKESTATIC,
                        "io/github/stannummc/stannum/compat/ModelPoseReset", "reset", "(L" + PART + ";)V", true);
                insns.set(parts, call);
                insns.remove(action);
                insns.remove(consume);
                cursor = call;
                changed++;
            }
        }
        return changed;
    }
}
