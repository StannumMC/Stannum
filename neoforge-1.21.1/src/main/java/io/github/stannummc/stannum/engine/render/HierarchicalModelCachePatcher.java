package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

/**
 * ASM {@code postApply} patcher for {@code HierarchicalModel.getAnyDescendantWithName(String)}
 * ({@code getAnyDescendantWithName}), redirecting it to
 * {@code HierarchicalModelCacheCompat.getAnyDescendantWithName(HierarchicalModel, String)}
 * with zero {@code CallbackInfoReturnable} allocation and exact evaluation/NPE/DFS parity.
 *
 * <p>Kill-switch: {@code -Dstannum.hierarchicalModelCache=false}.
 */
public final class HierarchicalModelCachePatcher {
    public static final String PROPERTY = "stannum.hierarchicalModelCache";
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));

    public static final String HIERARCHICAL_MODEL = "net.minecraft.client.model.HierarchicalModel";
    public static final String MODEL_PART = "net.minecraft.client.model.geom.ModelPart";

    private static final String HIERARCHICAL_INTERNAL = HIERARCHICAL_MODEL.replace('.', '/');
    private static final String MODEL_PART_INTERNAL = MODEL_PART.replace('.', '/');
    private static final String COMPAT_INTERNAL = "io/github/stannummc/stannum/compat/HierarchicalModelCacheCompat";
    private static final String METHOD_NAME = "getAnyDescendantWithName";
    private static final String METHOD_DESC = "(Ljava/lang/String;)Ljava/util/Optional;";

    private HierarchicalModelCachePatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        return probe.hasField(MODEL_PART, "children", "Ljava/util/Map;")
                && probe.hasMethod(MODEL_PART, "getAllParts", "()Ljava/util/stream/Stream;")
                && probe.hasMethod(MODEL_PART, "hasChild", "(Ljava/lang/String;)Z")
                && probe.hasMethod(MODEL_PART, "getChild", "(Ljava/lang/String;)L" + MODEL_PART_INTERNAL + ";")
                && probe.hasMethod(HIERARCHICAL_MODEL, "root", "()L" + MODEL_PART_INTERNAL + ";")
                && probe.resolveMethod(HIERARCHICAL_MODEL, METHOD_NAME, METHOD_DESC,
                HierarchicalModelCachePatcher::matchesOriginal) != null;
    }

    public static boolean patch(ClassNode target) {
        try {
            if (target == null || !HIERARCHICAL_INTERNAL.equals(target.name) || !ENABLED) {
                return false;
            }
            for (MethodNode method : target.methods) {
                if (!METHOD_NAME.equals(method.name) || !METHOD_DESC.equals(method.desc)) {
                    continue;
                }
                if (!matchesOriginal(method)) {
                    return false;
                }
                InsnList replacement = new InsnList();
                replacement.add(new VarInsnNode(ALOAD, 0));
                replacement.add(new VarInsnNode(ALOAD, 1));
                replacement.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INTERNAL,
                        "getAnyDescendantWithName",
                        "(L" + HIERARCHICAL_INTERNAL + ";Ljava/lang/String;)Ljava/util/Optional;",
                        false));
                replacement.add(new InsnNode(ARETURN));

                method.instructions.clear();
                method.instructions.add(replacement);
                if (method.tryCatchBlocks != null) {
                    method.tryCatchBlocks.clear();
                }
                if (method.localVariables != null) {
                    method.localVariables.clear();
                }
                method.maxStack = 2;
                method.maxLocals = 2;
                return true;
            }
            return false;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("HierarchicalModelCachePatcher", HIERARCHICAL_MODEL, failure);
            return false;
        }
    }

    private static boolean matchesOriginal(MethodNode method) {
        if ((method.access & (ACC_STATIC | ACC_ABSTRACT | ACC_NATIVE)) != 0
                || !METHOD_DESC.equals(method.desc)) {
            return false;
        }
        if (method.tryCatchBlocks != null && !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        if (body.code().length != 19) {
            return false;
        }
        return body.matches(0, List.of(
                variable(ALOAD, 1),
                node -> node instanceof LdcInsnNode ldc && "root".equals(ldc.cst),
                member(INVOKEVIRTUAL, "java/lang/String", "equals", "(Ljava/lang/Object;)Z"),
                opcode(IFEQ)))
                && body.jumpsTo(3, 8)
                && body.matches(4, List.of(
                variable(ALOAD, 0),
                member(INVOKEVIRTUAL, HIERARCHICAL_INTERNAL, "root", "()L" + MODEL_PART_INTERNAL + ";"),
                member(INVOKESTATIC, "java/util/Optional", "of", "(Ljava/lang/Object;)Ljava/util/Optional;"),
                node -> node.getOpcode() == ARETURN || node.getOpcode() == GOTO && body.jumpsTo(7, 18)))
                && body.matches(8, List.of(
                variable(ALOAD, 0),
                member(INVOKEVIRTUAL, HIERARCHICAL_INTERNAL, "root", "()L" + MODEL_PART_INTERNAL + ";"),
                member(INVOKEVIRTUAL, MODEL_PART_INTERNAL, "getAllParts", "()Ljava/util/stream/Stream;"),
                variable(ALOAD, 1),
                opcode(INVOKEDYNAMIC),
                member(INVOKEINTERFACE, "java/util/stream/Stream", "filter",
                        "(Ljava/util/function/Predicate;)Ljava/util/stream/Stream;"),
                member(INVOKEINTERFACE, "java/util/stream/Stream", "findFirst", "()Ljava/util/Optional;"),
                variable(ALOAD, 1),
                opcode(INVOKEDYNAMIC),
                member(INVOKEVIRTUAL, "java/util/Optional", "map",
                        "(Ljava/util/function/Function;)Ljava/util/Optional;")))
                && body.code()[18].getOpcode() == ARETURN;
    }
}
