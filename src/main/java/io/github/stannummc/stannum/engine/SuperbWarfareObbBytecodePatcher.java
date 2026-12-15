package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

/**
 * Post-apply ASM patcher invoked exclusively when {@code superbwarfare} is active and
 * {@code SuperbWarfareObbWorldQueryMixin} (priority 2000) finishes applying after Superb Warfare's
 * {@code LevelMixin} and {@code ProjectileUtilMixin} (priority 1000).
 *
 * Rewrites Superb Warfare's synthetic {@code @Inject} handler methods on {@code Level} and
 * {@code ProjectileUtil} so OBB queries consult {@code SuperbWarfareEntityIndex} instead of scanning
 * every entity in the world on every projectile tick and every {@code GameRenderer.pick} frame.
 */
public final class SuperbWarfareObbBytecodePatcher {
    private static final String INDEX_OWNER = "io/github/stannummc/stannum/compat/superbwarfare/SuperbWarfareEntityIndex";
    private static final String SBW_PREFIX = "com/atsuishio/superbwarfare/";
    private static final String OBB_ENTITY_INTERNAL = "com/atsuishio/superbwarfare/entity/OBBEntity";

    private SuperbWarfareObbBytecodePatcher() {}

    public static int patchPostApply(String targetClassName, ClassNode targetClass) {
        if (targetClass == null || targetClass.methods == null) {
            return 0;
        }
        if ("net.minecraft.world.level.Level".equals(targetClassName)) {
            return patchLevelObbHandlers(targetClass);
        }
        if ("net.minecraft.world.entity.projectile.ProjectileUtil".equals(targetClassName)) {
            return patchProjectileUtilObbHandlers(targetClass);
        }
        return 0;
    }

    private static int patchLevelObbHandlers(ClassNode levelNode) {
        int patched = 0;
        for (MethodNode method : levelNode.methods) {
            if (!referencesSuperbWarfareOrObbLambda(levelNode, method)) {
                continue;
            }
            for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode getGetter
                        && getGetter.getOpcode() == Opcodes.INVOKEVIRTUAL
                        && "m_142646_".equals(getGetter.name)
                        && "()Lnet/minecraft/world/level/entity/LevelEntityGetter;".equals(getGetter.desc)) {
                    AbstractInsnNode next = getGetter.getNext();
                    if (next instanceof MethodInsnNode getAll
                            && getAll.getOpcode() == Opcodes.INVOKEINTERFACE
                            && "net/minecraft/world/level/entity/LevelEntityGetter".equals(getAll.owner)
                            && "m_142273_".equals(getAll.name)
                            && "()Ljava/lang/Iterable;".equals(getAll.desc)) {
                        MethodInsnNode replacement = new MethodInsnNode(
                                Opcodes.INVOKESTATIC,
                                INDEX_OWNER,
                                "getObbEntities",
                                "(Lnet/minecraft/world/level/Level;)Ljava/lang/Iterable;",
                                false);
                        method.instructions.set(getGetter, replacement);
                        method.instructions.remove(getAll);
                        patched++;
                        break;
                    }
                }
            }
        }
        return patched;
    }

    private static int patchProjectileUtilObbHandlers(ClassNode projectileUtilNode) {
        int patched = 0;
        for (MethodNode method : projectileUtilNode.methods) {
            if (!referencesSuperbWarfareDirect(method)) {
                continue;
            }
            for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode call
                        && call.getOpcode() == Opcodes.INVOKEVIRTUAL
                        && "net/minecraft/world/level/Level".equals(call.owner)
                        && "m_6249_".equals(call.name)
                        && "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;".equals(call.desc)) {
                    MethodInsnNode replacement = new MethodInsnNode(
                            Opcodes.INVOKESTATIC,
                            INDEX_OWNER,
                            "getMatchingObbEntities",
                            "(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;",
                            false);
                    method.instructions.set(call, replacement);
                    patched++;
                }
            }
        }
        return patched;
    }

    private static boolean referencesSuperbWarfareOrObbLambda(ClassNode ownerNode, MethodNode method) {
        if (referencesSuperbWarfareDirect(method)) {
            return true;
        }
        if (method.instructions == null) {
            return false;
        }
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof InvokeDynamicInsnNode indy && indy.bsmArgs != null) {
                for (Object arg : indy.bsmArgs) {
                    if (arg instanceof Handle handle && handle.getOwner().equals(ownerNode.name)) {
                        MethodNode target = findMethod(ownerNode, handle.getName(), handle.getDesc());
                        if (target != null && referencesSuperbWarfareDirect(target)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static MethodNode findMethod(ClassNode node, String name, String desc) {
        for (MethodNode m : node.methods) {
            if (m.name.equals(name) && m.desc.equals(desc)) {
                return m;
            }
        }
        return null;
    }

    private static boolean referencesSuperbWarfareDirect(MethodNode method) {
        if (method.instructions == null) {
            return false;
        }
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode call && call.owner.startsWith(SBW_PREFIX)) {
                return true;
            }
            if (insn instanceof TypeInsnNode typeInsn
                    && (typeInsn.desc.equals(OBB_ENTITY_INTERNAL) || typeInsn.desc.startsWith(SBW_PREFIX))) {
                return true;
            }
        }
        return false;
    }
}
