package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

/**
 * ASM {@code postApply} patcher for Target 3b ({@link com.mojang.blaze3d.vertex.PoseStack}
 * bounded per-instance {@code Pose} pooling — eliminates 6.9%–10.2% Render thread allocation storm):
 * <ul>
 *   <li><b>Embeddium path</b> (when Embeddium's priority-900 {@code MatrixStackMixin} has already merged
 *       {@code cache} + {@code cacheEnabled} into {@code PoseStack}): changes {@code cacheEnabled > 0}
 *       ({@code IFLE}) to {@code cacheEnabled >= 0} ({@code IFLT}) in both {@code m_85836_} ({@code pushPose})
 *       and {@code m_85849_} ({@code popPose}), enabling per-instance pooling by default while keeping
 *       explicit negative opt-out intact, AND caps {@code cache.size() < 64} in {@code popPose} so no
 *       {@code PoseStack} ever retains unbounded entries.</li>
 *   <li><b>Vanilla path</b> (without Embeddium): adds a lazily-allocated bounded
 *       {@code PoseStack.Pose[64]} free-list per {@code PoseStack} instance, strictly copying
 *       {@code Matrix4f}/{@code Matrix3f} via {@code set(...)} on {@code pushPose} and nulling out
 *       slots on reuse.</li>
 * </ul>
 *
 * <p>Kill-switch: {@code -Dstannum.poseStackPool=false}.
 */
public final class PoseStackPoolPatcher {
    public static final String PROPERTY = "stannum.poseStackPool";
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));
    public static final int MAX_POOL_SIZE = 64;
    public static final String POSE_STACK = "com.mojang.blaze3d.vertex.PoseStack";

    private static final String POSE_STACK_INTERNAL = POSE_STACK.replace('.', '/');
    private static final String RENDER_SYSTEM = "com.mojang.blaze3d.systems.RenderSystem";
    private static final String MODEL_VIEW_DESC = "()L" + POSE_STACK_INTERNAL + ";";
    private static final String POSE_INTERNAL = "com/mojang/blaze3d/vertex/PoseStack$Pose";
    private static final String POSE_DESC = "L" + POSE_INTERNAL + ";";
    private static final String POSE_ARRAY_DESC = "[" + POSE_DESC;

    private static final String POOL_FIELD = "stannum$posePool";
    private static final String POOL_TOP_FIELD = "stannum$posePoolTop";

    private PoseStackPoolPatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        return probe.hasField(POSE_STACK, "f_85834_", "Ljava/util/Deque;")
                && probe.hasMethod(RENDER_SYSTEM, "getModelViewStack", MODEL_VIEW_DESC)
                && probe.hasMethod(POSE_STACK, "m_85836_", "()V")
                && probe.hasMethod(POSE_STACK, "m_85849_", "()V")
                && probe.hasMethod(POSE_INTERNAL.replace('/', '.'), "m_252922_", "()Lorg/joml/Matrix4f;")
                && probe.hasMethod(POSE_INTERNAL.replace('/', '.'), "m_252943_", "()Lorg/joml/Matrix3f;");
    }

    /**
     * Patches {@code PoseStack.m_85836_} ({@code pushPose}) and {@code m_85849_} ({@code popPose})
     * for bounded per-instance pooling (max 64 entries).
     */
    public static boolean patch(ClassNode target) {
        try {
            if (target == null || !POSE_STACK_INTERNAL.equals(target.name) || !ENABLED) {
                return false;
            }
            MethodNode push = findMethod(target, "m_85836_", "()V");
            MethodNode pop = findMethod(target, "m_85849_", "()V");
            if (push == null || pop == null) {
                return false;
            }
            // Prefer Embeddium's MatrixStackMixin layout if present (avoids duplicating PoseStack cache deque).
            if (tryPatchEmbeddiumPoseStack(target, push, pop)) {
                return true;
            }
            return tryPatchVanillaPoseStack(target, push, pop);
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("PoseStackPoolPatcher", POSE_STACK, failure);
            return false;
        }
    }

    // L2 Library restores the camera from a popped pose after pushing again.
    // Keep that pose out of the free list so the next push cannot overwrite it.
    private static void skipModelViewStack(InsnList code, LabelNode done) {
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new MethodInsnNode(INVOKESTATIC, RENDER_SYSTEM.replace('.', '/'), "getModelViewStack", MODEL_VIEW_DESC, false));
        code.add(new JumpInsnNode(IF_ACMPEQ, done));
    }

    private static boolean tryPatchEmbeddiumPoseStack(ClassNode target, MethodNode push, MethodNode pop) {
        // Detect Embeddium MatrixStackMixin.m_85849_() exact body:
        //   0: aload_0; getfield f_85834_; invokeinterface removeLast; checkcast Pose; astore_1
        //   5: aload_0; getfield <flagField>:I; ifle <ret>
        //   8: aload_0; getfield <cacheField>:Deque; aload_1; invokeinterface addLast
        //  12: return
        BytecodeInstructions popBody = BytecodeInstructions.of(pop);
        AbstractInsnNode[] popCode = popBody.code();
        if (popCode.length != 13) {
            return false;
        }
        if (!popBody.matches(0, List.of(
                variable(ALOAD, 0),
                member(GETFIELD, POSE_STACK_INTERNAL, "f_85834_", "Ljava/util/Deque;"),
                member(INVOKEINTERFACE, "java/util/Deque", "removeLast", "()Ljava/lang/Object;"),
                node -> node instanceof TypeInsnNode t && t.getOpcode() == CHECKCAST && POSE_INTERNAL.equals(t.desc),
                variable(ASTORE, 1),
                variable(ALOAD, 0)))) {
            return false;
        }
        if (!(popCode[6] instanceof FieldInsnNode flagRead)
                || flagRead.getOpcode() != GETFIELD
                || !POSE_STACK_INTERNAL.equals(flagRead.owner)
                || !"I".equals(flagRead.desc)
                || !(popCode[7] instanceof JumpInsnNode popGate)
                || popGate.getOpcode() != IFLE
                || !popBody.jumpsTo(7, 12)
                || !variable(ALOAD, 0).test(popCode[8])
                || !(popCode[9] instanceof FieldInsnNode cacheRead)
                || cacheRead.getOpcode() != GETFIELD
                || !POSE_STACK_INTERNAL.equals(cacheRead.owner)
                || !"Ljava/util/Deque;".equals(cacheRead.desc)
                || !variable(ALOAD, 1).test(popCode[10])
                || !member(INVOKEINTERFACE, "java/util/Deque", "addLast", "(Ljava/lang/Object;)V").test(popCode[11])
                || popCode[12].getOpcode() != RETURN) {
            return false;
        }

        String flagField = flagRead.name;
        String cacheField = cacheRead.name;

        // Verify matching gate in pushPose (m_85836_()):
        //   aload_0; getfield <flagField>:I; ifle <alloc>; aload_0; getfield <cacheField>:Deque; isEmpty; ifne <alloc>
        BytecodeInstructions pushBody = BytecodeInstructions.of(push);
        AbstractInsnNode[] pushCode = pushBody.code();
        int pushGateIdx = -1;
        for (int i = 0; i <= pushCode.length - 7; i++) {
            if (pushBody.matches(i, List.of(
                    variable(ALOAD, 0),
                    member(GETFIELD, POSE_STACK_INTERNAL, flagField, "I"),
                    opcode(IFLE)))
                    && pushBody.matches(i + 3, List.of(
                    variable(ALOAD, 0),
                    member(GETFIELD, POSE_STACK_INTERNAL, cacheField, "Ljava/util/Deque;"),
                    member(INVOKEINTERFACE, "java/util/Deque", "isEmpty", "()Z"),
                    opcode(IFNE)))
                    && ((JumpInsnNode) pushCode[i + 2]).label == ((JumpInsnNode) pushCode[i + 6]).label) {
                if (pushGateIdx >= 0) {
                    return false;
                }
                pushGateIdx = i + 2;
            }
        }
        if (pushGateIdx < 0) {
            return false;
        }

        // 1) In pushPose: IFLE (cacheEnabled <= 0) -> IFLT (cacheEnabled < 0)
        JumpInsnNode pushGate = (JumpInsnNode) pushCode[pushGateIdx];
        pushGate.setOpcode(IFLT);

        // 2) In popPose: IFLE -> IFLT AND enforce bounded cache cap (< 64) before cache.addLast(pose)
        popGate.setOpcode(IFLT);
        InsnList capCheck = new InsnList();
        skipModelViewStack(capCheck, popGate.label);
        capCheck.add(new VarInsnNode(ALOAD, 0));
        capCheck.add(new FieldInsnNode(GETFIELD, POSE_STACK_INTERNAL, cacheField, "Ljava/util/Deque;"));
        capCheck.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/Deque", "size", "()I", true));
        capCheck.add(new IntInsnNode(BIPUSH, MAX_POOL_SIZE));
        capCheck.add(new JumpInsnNode(IF_ICMPGE, popGate.label));
        pop.instructions.insertBefore(popCode[8], capCheck);
        stripFrames(pop);
        pop.maxStack = Math.max(pop.maxStack, 2);
        return true;
    }

    private static boolean tryPatchVanillaPoseStack(ClassNode target, MethodNode push, MethodNode pop) {
        if (hasField(target, POOL_FIELD) || hasField(target, POOL_TOP_FIELD)) {
            return false;
        }
        // Verify vanilla popPose: aload_0; getfield f_85834_; invokeinterface removeLast; pop; return
        BytecodeInstructions popBody = BytecodeInstructions.of(pop);
        AbstractInsnNode[] popCode = popBody.code();
        if (popCode.length != 5 || !popBody.matches(0, List.of(
                variable(ALOAD, 0),
                member(GETFIELD, POSE_STACK_INTERNAL, "f_85834_", "Ljava/util/Deque;"),
                member(INVOKEINTERFACE, "java/util/Deque", "removeLast", "()Ljava/lang/Object;"),
                opcode(POP),
                opcode(RETURN)))) {
            return false;
        }

        // Verify vanilla pushPose allocates PoseStack$Pose from f_85834_.getLast() and calls f_85834_.addLast(...)
        BytecodeInstructions pushBody = BytecodeInstructions.of(push);
        AbstractInsnNode[] pushCode = pushBody.code();
        boolean hasGetLast = false;
        boolean hasNewPose = false;
        boolean hasAddLast = false;
        for (AbstractInsnNode node : pushCode) {
            if (member(INVOKEINTERFACE, "java/util/Deque", "getLast", "()Ljava/lang/Object;").test(node)) {
                hasGetLast = true;
            } else if (node instanceof TypeInsnNode t && t.getOpcode() == NEW && POSE_INTERNAL.equals(t.desc)) {
                hasNewPose = true;
            } else if (member(INVOKEINTERFACE, "java/util/Deque", "addLast", "(Ljava/lang/Object;)V").test(node)) {
                hasAddLast = true;
            }
        }
        if (!hasGetLast || !hasNewPose || !hasAddLast) {
            return false;
        }

        // Add bounded per-PoseStack free-list fields
        target.fields.add(new FieldNode(ACC_PRIVATE | ACC_SYNTHETIC, POOL_FIELD, POSE_ARRAY_DESC, null, null));
        target.fields.add(new FieldNode(ACC_PRIVATE | ACC_SYNTHETIC, POOL_TOP_FIELD, "I", null, null));

        // Rewrite pushPose (m_85836_()):
        //   Pose prev = this.f_85834_.getLast();
        //   int top = this.stannum$posePoolTop;
        //   Pose entry;
        //   if (top > 0) {
        //       this.stannum$posePoolTop = --top;
        //       Pose[] pool = this.stannum$posePool;
        //       entry = pool[top];
        //       pool[top] = null;
        //       entry.m_252922_().set(prev.m_252922_());
        //       entry.m_252943_().set(prev.m_252943_());
        //   } else {
        //       entry = new Pose(new Matrix4f(prev.m_252922_()), new Matrix3f(prev.m_252943_()));
        //   }
        //   this.f_85834_.addLast(entry);
        InsnList newPush = new InsnList();
        LabelNode allocNew = new LabelNode();
        LabelNode pushEntry = new LabelNode();

        newPush.add(new VarInsnNode(ALOAD, 0));
        newPush.add(new FieldInsnNode(GETFIELD, POSE_STACK_INTERNAL, "f_85834_", "Ljava/util/Deque;"));
        newPush.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/Deque", "getLast", "()Ljava/lang/Object;", true));
        newPush.add(new TypeInsnNode(CHECKCAST, POSE_INTERNAL));
        newPush.add(new VarInsnNode(ASTORE, 1)); // prev

        newPush.add(new VarInsnNode(ALOAD, 0));
        newPush.add(new FieldInsnNode(GETFIELD, POSE_STACK_INTERNAL, POOL_TOP_FIELD, "I"));
        newPush.add(new VarInsnNode(ISTORE, 2)); // top
        newPush.add(new VarInsnNode(ILOAD, 2));
        newPush.add(new JumpInsnNode(IFLE, allocNew));

        newPush.add(new VarInsnNode(ILOAD, 2));
        newPush.add(new InsnNode(ICONST_1));
        newPush.add(new InsnNode(ISUB));
        newPush.add(new VarInsnNode(ISTORE, 2));
        newPush.add(new VarInsnNode(ALOAD, 0));
        newPush.add(new VarInsnNode(ILOAD, 2));
        newPush.add(new FieldInsnNode(PUTFIELD, POSE_STACK_INTERNAL, POOL_TOP_FIELD, "I"));

        newPush.add(new VarInsnNode(ALOAD, 0));
        newPush.add(new FieldInsnNode(GETFIELD, POSE_STACK_INTERNAL, POOL_FIELD, POSE_ARRAY_DESC));
        newPush.add(new VarInsnNode(ASTORE, 4)); // pool
        newPush.add(new VarInsnNode(ALOAD, 4));
        newPush.add(new VarInsnNode(ILOAD, 2));
        newPush.add(new InsnNode(AALOAD));
        newPush.add(new VarInsnNode(ASTORE, 3)); // entry
        newPush.add(new VarInsnNode(ALOAD, 4));
        newPush.add(new VarInsnNode(ILOAD, 2));
        newPush.add(new InsnNode(ACONST_NULL));
        newPush.add(new InsnNode(AASTORE));

        newPush.add(new VarInsnNode(ALOAD, 3));
        newPush.add(new MethodInsnNode(INVOKEVIRTUAL, POSE_INTERNAL, "m_252922_", "()Lorg/joml/Matrix4f;", false));
        newPush.add(new VarInsnNode(ALOAD, 1));
        newPush.add(new MethodInsnNode(INVOKEVIRTUAL, POSE_INTERNAL, "m_252922_", "()Lorg/joml/Matrix4f;", false));
        newPush.add(new MethodInsnNode(INVOKEVIRTUAL, "org/joml/Matrix4f", "set",
                "(Lorg/joml/Matrix4fc;)Lorg/joml/Matrix4f;", false));
        newPush.add(new InsnNode(POP));

        newPush.add(new VarInsnNode(ALOAD, 3));
        newPush.add(new MethodInsnNode(INVOKEVIRTUAL, POSE_INTERNAL, "m_252943_", "()Lorg/joml/Matrix3f;", false));
        newPush.add(new VarInsnNode(ALOAD, 1));
        newPush.add(new MethodInsnNode(INVOKEVIRTUAL, POSE_INTERNAL, "m_252943_", "()Lorg/joml/Matrix3f;", false));
        newPush.add(new MethodInsnNode(INVOKEVIRTUAL, "org/joml/Matrix3f", "set",
                "(Lorg/joml/Matrix3fc;)Lorg/joml/Matrix3f;", false));
        newPush.add(new InsnNode(POP));
        newPush.add(new JumpInsnNode(GOTO, pushEntry));

        newPush.add(allocNew);
        newPush.add(new TypeInsnNode(NEW, POSE_INTERNAL));
        newPush.add(new InsnNode(DUP));
        newPush.add(new TypeInsnNode(NEW, "org/joml/Matrix4f"));
        newPush.add(new InsnNode(DUP));
        newPush.add(new VarInsnNode(ALOAD, 1));
        newPush.add(new MethodInsnNode(INVOKEVIRTUAL, POSE_INTERNAL, "m_252922_", "()Lorg/joml/Matrix4f;", false));
        newPush.add(new MethodInsnNode(INVOKESPECIAL, "org/joml/Matrix4f", "<init>", "(Lorg/joml/Matrix4fc;)V", false));
        newPush.add(new TypeInsnNode(NEW, "org/joml/Matrix3f"));
        newPush.add(new InsnNode(DUP));
        newPush.add(new VarInsnNode(ALOAD, 1));
        newPush.add(new MethodInsnNode(INVOKEVIRTUAL, POSE_INTERNAL, "m_252943_", "()Lorg/joml/Matrix3f;", false));
        newPush.add(new MethodInsnNode(INVOKESPECIAL, "org/joml/Matrix3f", "<init>", "(Lorg/joml/Matrix3fc;)V", false));
        newPush.add(new MethodInsnNode(INVOKESPECIAL, POSE_INTERNAL, "<init>",
                "(Lorg/joml/Matrix4f;Lorg/joml/Matrix3f;)V", false));
        newPush.add(new VarInsnNode(ASTORE, 3));

        newPush.add(pushEntry);
        newPush.add(new VarInsnNode(ALOAD, 0));
        newPush.add(new FieldInsnNode(GETFIELD, POSE_STACK_INTERNAL, "f_85834_", "Ljava/util/Deque;"));
        newPush.add(new VarInsnNode(ALOAD, 3));
        newPush.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/Deque", "addLast", "(Ljava/lang/Object;)V", true));
        newPush.add(new InsnNode(RETURN));

        push.instructions.clear();
        push.instructions.add(newPush);
        if (push.localVariables != null) {
            push.localVariables.clear();
        }
        push.maxStack = 6;
        push.maxLocals = 5;

        // Rewrite popPose (m_85849_()):
        //   Pose pose = (Pose) this.f_85834_.removeLast();
        //   int top = this.stannum$posePoolTop;
        //   if (top < 64) {
        //       Pose[] pool = this.stannum$posePool;
        //       if (pool == null) {
        //           pool = PoseStackPoolCompat.allocatePool();
        //           this.stannum$posePool = pool;
        //       }
        //       pool[top] = pose;
        //       this.stannum$posePoolTop = top + 1;
        //   }
        InsnList newPop = new InsnList();
        LabelNode hasPool = new LabelNode();
        LabelNode done = new LabelNode();

        newPop.add(new VarInsnNode(ALOAD, 0));
        newPop.add(new FieldInsnNode(GETFIELD, POSE_STACK_INTERNAL, "f_85834_", "Ljava/util/Deque;"));
        newPop.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/Deque", "removeLast", "()Ljava/lang/Object;", true));
        newPop.add(new TypeInsnNode(CHECKCAST, POSE_INTERNAL));
        newPop.add(new VarInsnNode(ASTORE, 1)); // pose
        skipModelViewStack(newPop, done);

        newPop.add(new VarInsnNode(ALOAD, 0));
        newPop.add(new FieldInsnNode(GETFIELD, POSE_STACK_INTERNAL, POOL_TOP_FIELD, "I"));
        newPop.add(new VarInsnNode(ISTORE, 2)); // top
        newPop.add(new VarInsnNode(ILOAD, 2));
        newPop.add(new IntInsnNode(BIPUSH, MAX_POOL_SIZE));
        newPop.add(new JumpInsnNode(IF_ICMPGE, done));

        newPop.add(new VarInsnNode(ALOAD, 0));
        newPop.add(new FieldInsnNode(GETFIELD, POSE_STACK_INTERNAL, POOL_FIELD, POSE_ARRAY_DESC));
        newPop.add(new VarInsnNode(ASTORE, 3)); // pool
        newPop.add(new VarInsnNode(ALOAD, 3));
        newPop.add(new JumpInsnNode(IFNONNULL, hasPool));
        newPop.add(new IntInsnNode(BIPUSH, MAX_POOL_SIZE));
        newPop.add(new TypeInsnNode(ANEWARRAY, POSE_INTERNAL));
        newPop.add(new VarInsnNode(ASTORE, 3));
        newPop.add(new VarInsnNode(ALOAD, 0));
        newPop.add(new VarInsnNode(ALOAD, 3));
        newPop.add(new FieldInsnNode(PUTFIELD, POSE_STACK_INTERNAL, POOL_FIELD, POSE_ARRAY_DESC));

        newPop.add(hasPool);
        newPop.add(new VarInsnNode(ALOAD, 3));
        newPop.add(new VarInsnNode(ILOAD, 2));
        newPop.add(new VarInsnNode(ALOAD, 1));
        newPop.add(new InsnNode(AASTORE));
        newPop.add(new VarInsnNode(ALOAD, 0));
        newPop.add(new VarInsnNode(ILOAD, 2));
        newPop.add(new InsnNode(ICONST_1));
        newPop.add(new InsnNode(IADD));
        newPop.add(new FieldInsnNode(PUTFIELD, POSE_STACK_INTERNAL, POOL_TOP_FIELD, "I"));

        newPop.add(done);
        newPop.add(new InsnNode(RETURN));

        pop.instructions.clear();
        pop.instructions.add(newPop);
        if (pop.localVariables != null) {
            pop.localVariables.clear();
        }
        pop.maxStack = 3;
        pop.maxLocals = 4;
        return true;
    }

    private static boolean hasField(ClassNode target, String name) {
        if (target.fields == null) {
            return false;
        }
        for (FieldNode f : target.fields) {
            if (name.equals(f.name)) {
                return true;
            }
        }
        return false;
    }

    private static void stripFrames(MethodNode method) {
        for (AbstractInsnNode node = method.instructions.getFirst(); node != null; ) {
            AbstractInsnNode next = node.getNext();
            if (node instanceof FrameNode) {
                method.instructions.remove(node);
            }
            node = next;
        }
    }

    private static MethodNode findMethod(ClassNode owner, String name, String desc) {
        if (owner.methods == null) {
            return null;
        }
        for (MethodNode method : owner.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }
}
