package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.mergedOwner;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.ALOAD;
import static org.objectweb.asm.Opcodes.INVOKEINTERFACE;
import static org.objectweb.asm.Opcodes.INVOKESTATIC;
import static org.objectweb.asm.Opcodes.INVOKEVIRTUAL;

public final class WhitelistLogPatcher {
    public static final String PROPERTY = "stannum.embeddiumPlusWhitelistLog";
    public static final String UPSTREAM = "me.srrapero720.embeddiumplus.mixins.impl.entitydistance.TileEntityTypeMixin";
    private static final String NAME = "embPlus$isWhitelisted";
    private static final String LOGGER = "org/apache/logging/log4j/Logger";
    private static final String DEBUG = "(Lorg/apache/logging/log4j/Marker;Ljava/lang/String;Ljava/lang/Object;)V";

    private WhitelistLogPatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        ClassNode node = probe.findClass(UPSTREAM);
        return node != null && node.methods.stream()
                .anyMatch(method -> NAME.equals(method.name) && "()Z".equals(method.desc) && findLog(method) != null);
    }

    public static boolean patch(ClassNode target) {
        for (var method : target.methods) {
            if (!NAME.equals(method.name) || !"()Z".equals(method.desc) || !UPSTREAM.equals(mergedOwner(method))) {
                continue;
            }
            MethodInsnNode call = findLog(method);
            if (call != null) {
                method.instructions.set(call, new MethodInsnNode(INVOKESTATIC,
                        "io/github/stannummc/stannum/compat/DeferredRenderLog", "debug", "(L" + LOGGER + ";" + DEBUG.substring(1), false));
                return true;
            }
        }
        return false;
    }

    private static MethodInsnNode findLog(MethodNode method) {
        var body = BytecodeInstructions.of(method);
        List<Predicate<AbstractInsnNode>> sequence = List.of(
                node -> node instanceof LdcInsnNode text && "Whitelist checked for {}".equals(text.cst),
                variable(ALOAD, 1),
                member(INVOKEVIRTUAL, "net/minecraft/resources/ResourceLocation", "toString", "()Ljava/lang/String;"),
                member(INVOKEINTERFACE, LOGGER, "debug", DEBUG));
        MethodInsnNode found = null;
        for (int i = 0; i + sequence.size() <= body.code().length; i++) {
            if (body.matches(i, sequence)) {
                if (found != null) return null;
                found = (MethodInsnNode) body.code()[i + 3];
            }
        }
        return found;
    }
}
