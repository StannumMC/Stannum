package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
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
 * Bytecode contract verifier and zero-CallbackInfo ASM patcher for LLibrary / Mowzie's Mobs
 * {@code AdvancedModelRenderer}, {@code AdvancedModelRenderer$ModelBox}, and {@code BasicModelRenderer}.
 */
public final class AdvancedModelBoxArenaPatcher {
    public static final String PROPERTY = "stannum.llibraryFastBoxes";
    public static final String MODEL_BOX_TARGET =
            "com.ilexiconn.llibrary.client.model.tools.AdvancedModelRenderer$ModelBox";
    public static final String ADVANCED_RENDERER_TARGET =
            "com.ilexiconn.llibrary.client.model.tools.AdvancedModelRenderer";
    public static final String BASIC_RENDERER_TARGET =
            "com.ilexiconn.llibrary.client.model.tools.BasicModelRenderer";

    public static final String MODEL_BOX_MIXIN =
            "io.github.stannummc.stannum.mixin.mowziesmobs.LlibraryModelBoxMixin";
    public static final String ADVANCED_RENDERER_MIXIN =
            "io.github.stannummc.stannum.mixin.mowziesmobs.LlibraryAdvancedModelRendererMixin";
    public static final String BASIC_RENDERER_MIXIN =
            "io.github.stannummc.stannum.mixin.mowziesmobs.LlibraryBasicModelRendererMixin";

    private static final String MODEL_BOX_INTERNAL = MODEL_BOX_TARGET.replace('.', '/');
    private static final String ADVANCED_INTERNAL = ADVANCED_RENDERER_TARGET.replace('.', '/');
    private static final String BASIC_INTERNAL = BASIC_RENDERER_TARGET.replace('.', '/');
    private static final String HELPER = "io/github/stannummc/stannum/compat/PackedLlibraryGeometry";
    private static final String HOLDER = HELPER + "$Holder";
    private static final String GEOMETRY_FIELD = "stannum$geometry";

    private static final String BOX_INIT_DESC = "(IIFFFFFFFFFZFF)V";
    private static final String BOX_RENDER_DESC =
            "(Lorg/joml/Matrix4f;Lorg/joml/Matrix3f;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V";
    private static final String DO_RENDER_DESC =
            "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V";
    private static final String TRANSLATE_ROTATE_DESC = "(Lcom/mojang/blaze3d/vertex/PoseStack;)V";
    private static final String OBJECT_LIST_DESC = "Lit/unimi/dsi/fastutil/objects/ObjectList;";

    private AdvancedModelBoxArenaPatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        return probe != null
                && probe.hasClass("net.caffeinemc.mods.sodium.api.vertex.format.common.ModelVertex")
                && matchesModelBox(probe.findClass(MODEL_BOX_TARGET))
                && matchesAdvancedRenderer(probe.findClass(ADVANCED_RENDERER_TARGET))
                && matchesBasicRenderer(probe.findClass(BASIC_RENDERER_TARGET));
    }

    public static boolean matchesModelBox(ClassNode boxNode) {
        if (boxNode == null || !MODEL_BOX_INTERNAL.equals(boxNode.name)) {
            return false;
        }
        if (!hasField(boxNode, "posX1", "F")
                || !hasField(boxNode, "posY1", "F")
                || !hasField(boxNode, "posZ1", "F")) {
            return false;
        }
        MethodNode init = findMethod(boxNode, "<init>", BOX_INIT_DESC);
        MethodNode render = findMethod(boxNode, "render", BOX_RENDER_DESC);
        if (init == null || render == null || !init.tryCatchBlocks.isEmpty() || !render.tryCatchBlocks.isEmpty()) {
            return false;
        }
        if (singleReturn(init) == null) {
            return false;
        }
        // Verify constructor does not overwrite parameter slots 1, 2, 6..14 (only 3, 4, 5 are mutated).
        for (AbstractInsnNode insn = init.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof VarInsnNode varInsn) {
                int op = varInsn.getOpcode();
                if ((op == ISTORE || op == FSTORE)
                        && (varInsn.var == 1 || varInsn.var == 2 || (varInsn.var >= 6 && varInsn.var <= 14))) {
                    return false;
                }
            }
        }
        // Confirm posX1/posY1/posZ1 are populated from original params 3/4/5 before mutation.
        var body = BytecodeInstructions.of(init);
        return body.matches(2, List.of(
                variable(ALOAD, 0), variable(FLOAD, 3), member(PUTFIELD, MODEL_BOX_INTERNAL, "posX1", "F"),
                variable(ALOAD, 0), variable(FLOAD, 4), member(PUTFIELD, MODEL_BOX_INTERNAL, "posY1", "F"),
                variable(ALOAD, 0), variable(FLOAD, 5), member(PUTFIELD, MODEL_BOX_INTERNAL, "posZ1", "F")));
    }

    public static boolean matchesAdvancedRenderer(ClassNode advNode) {
        if (advNode == null || !ADVANCED_INTERNAL.equals(advNode.name)) {
            return false;
        }
        if (!hasField(advNode, "cubeList", OBJECT_LIST_DESC)
                || !hasField(advNode, "mat4Override", "Lorg/joml/Matrix4f;")
                || !hasField(advNode, "mat3Override", "Lorg/joml/Matrix3f;")) {
            return false;
        }
        MethodNode doRender = findMethod(advNode, "doRender", DO_RENDER_DESC);
        return resolveDoRenderHook(doRender) != null;
    }

    public static boolean matchesBasicRenderer(ClassNode basicNode) {
        if (basicNode == null || !BASIC_INTERNAL.equals(basicNode.name)) {
            return false;
        }
        if (!hasField(basicNode, "rotationPointX", "F")
                || !hasField(basicNode, "rotationPointY", "F")
                || !hasField(basicNode, "rotationPointZ", "F")
                || !hasField(basicNode, "rotateAngleX", "F")
                || !hasField(basicNode, "rotateAngleY", "F")
                || !hasField(basicNode, "rotateAngleZ", "F")) {
            return false;
        }
        MethodNode tr = findMethod(basicNode, "translateRotate", TRANSLATE_ROTATE_DESC);
        return isExpectedTranslateRotate(tr);
    }

    public static boolean patchModelBox(ClassNode target) {
        if (!matchesModelBox(target)) {
            return false;
        }
        if (hasField(target, GEOMETRY_FIELD, "[F")) {
            return true;
        }
        MethodNode init = findMethod(target, "<init>", BOX_INIT_DESC);
        MethodNode render = findMethod(target, "render", BOX_RENDER_DESC);
        AbstractInsnNode initReturn = singleReturn(init);
        if (init == null || render == null || initReturn == null) {
            return false;
        }

        if (!target.interfaces.contains(HOLDER)) {
            target.interfaces.add(HOLDER);
        }
        target.fields.add(new FieldNode(ACC_PRIVATE | ACC_SYNTHETIC, GEOMETRY_FIELD, "[F", null, null));

        // Pack box at <init> RETURN reading posX1/posY1/posZ1 + preserved parameter slots.
        InsnList packInsn = new InsnList();
        packInsn.add(new VarInsnNode(ALOAD, 0));
        packInsn.add(new VarInsnNode(ILOAD, 1));
        packInsn.add(new VarInsnNode(ILOAD, 2));
        packInsn.add(new VarInsnNode(ALOAD, 0));
        packInsn.add(new FieldInsnNode(GETFIELD, target.name, "posX1", "F"));
        packInsn.add(new VarInsnNode(ALOAD, 0));
        packInsn.add(new FieldInsnNode(GETFIELD, target.name, "posY1", "F"));
        packInsn.add(new VarInsnNode(ALOAD, 0));
        packInsn.add(new FieldInsnNode(GETFIELD, target.name, "posZ1", "F"));
        packInsn.add(new VarInsnNode(FLOAD, 6));
        packInsn.add(new VarInsnNode(FLOAD, 7));
        packInsn.add(new VarInsnNode(FLOAD, 8));
        packInsn.add(new VarInsnNode(FLOAD, 9));
        packInsn.add(new VarInsnNode(FLOAD, 10));
        packInsn.add(new VarInsnNode(FLOAD, 11));
        packInsn.add(new VarInsnNode(ILOAD, 12));
        packInsn.add(new VarInsnNode(FLOAD, 13));
        packInsn.add(new VarInsnNode(FLOAD, 14));
        packInsn.add(new MethodInsnNode(INVOKESTATIC, HELPER, "packBox", "(IIFFFFFFFFFZFF)[F", false));
        packInsn.add(new FieldInsnNode(PUTFIELD, target.name, GEOMETRY_FIELD, "[F"));
        init.instructions.insertBefore(initReturn, packInsn);
        init.maxStack = Math.max(init.maxStack, 16);

        // Implement PackedLlibraryGeometry.Holder methods.
        MethodNode getter = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, "stannum$packedGeometry", "()[F", null, null);
        getter.instructions.add(new VarInsnNode(ALOAD, 0));
        getter.instructions.add(new FieldInsnNode(GETFIELD, target.name, GEOMETRY_FIELD, "[F"));
        getter.instructions.add(new InsnNode(ARETURN));
        getter.maxStack = 1;
        getter.maxLocals = 1;
        target.methods.add(getter);

        MethodNode exactCheck = new MethodNode(
                ACC_PUBLIC | ACC_SYNTHETIC, "stannum$isStandardModelBox", "()Z", null, null);
        LabelNode notStandard = new LabelNode();
        exactCheck.instructions.add(new VarInsnNode(ALOAD, 0));
        exactCheck.instructions.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass",
                "()Ljava/lang/Class;", false));
        exactCheck.instructions.add(new LdcInsnNode(Type.getObjectType(target.name)));
        exactCheck.instructions.add(new JumpInsnNode(IF_ACMPNE, notStandard));
        exactCheck.instructions.add(new InsnNode(ICONST_1));
        exactCheck.instructions.add(new InsnNode(IRETURN));
        exactCheck.instructions.add(notStandard);
        exactCheck.instructions.add(new FrameNode(F_SAME, 0, null, 0, null));
        exactCheck.instructions.add(new InsnNode(ICONST_0));
        exactCheck.instructions.add(new InsnNode(IRETURN));
        exactCheck.maxStack = 2;
        exactCheck.maxLocals = 1;
        target.methods.add(exactCheck);

        // Standalone ModelBox.render fast prefix (guards against subclasses via getClass() == ModelBox.class).
        LabelNode fallback = new LabelNode();
        InsnList prefix = new InsnList();
        prefix.add(new VarInsnNode(ALOAD, 0));
        prefix.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
        prefix.add(new LdcInsnNode(Type.getObjectType(target.name)));
        prefix.add(new JumpInsnNode(IF_ACMPNE, fallback));
        prefix.add(new VarInsnNode(ALOAD, 0));
        prefix.add(new FieldInsnNode(GETFIELD, target.name, GEOMETRY_FIELD, "[F"));
        prefix.add(new VarInsnNode(ALOAD, 1));
        prefix.add(new VarInsnNode(ALOAD, 2));
        prefix.add(new VarInsnNode(ALOAD, 3));
        prefix.add(new VarInsnNode(ILOAD, 4));
        prefix.add(new VarInsnNode(ILOAD, 5));
        prefix.add(new VarInsnNode(FLOAD, 6));
        prefix.add(new VarInsnNode(FLOAD, 7));
        prefix.add(new VarInsnNode(FLOAD, 8));
        prefix.add(new VarInsnNode(FLOAD, 9));
        prefix.add(new MethodInsnNode(INVOKESTATIC, HELPER, "renderSingleBox",
                "([FLorg/joml/Matrix4f;Lorg/joml/Matrix3f;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)Z", false));
        prefix.add(new JumpInsnNode(IFEQ, fallback));
        prefix.add(new InsnNode(RETURN));
        prefix.add(fallback);
        prefix.add(new FrameNode(F_SAME, 0, null, 0, null));
        render.instructions.insert(prefix);
        render.maxStack = Math.max(render.maxStack, 10);
        return true;
    }

    public static boolean patchAdvancedRenderer(ClassNode target) {
        MethodNode doRender = findMethod(target, "doRender", DO_RENDER_DESC);
        if (callsHelper(doRender, "renderCubes")) {
            return true;
        }
        if (!matchesAdvancedRenderer(target)) {
            return false;
        }
        DoRenderHook hook = resolveDoRenderHook(doRender);
        if (doRender == null || hook == null) {
            return false;
        }
        LabelNode fallback = new LabelNode();
        InsnList call = new InsnList();
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "cubeList", OBJECT_LIST_DESC));
        call.add(new VarInsnNode(ALOAD, hook.mat4Slot));
        call.add(new VarInsnNode(ALOAD, hook.mat3Slot));
        call.add(new VarInsnNode(ALOAD, 2));
        call.add(new VarInsnNode(ILOAD, 3));
        call.add(new VarInsnNode(ILOAD, 4));
        call.add(new VarInsnNode(FLOAD, 5));
        call.add(new VarInsnNode(FLOAD, 6));
        call.add(new VarInsnNode(FLOAD, 7));
        call.add(new VarInsnNode(FLOAD, 8));
        call.add(new MethodInsnNode(INVOKESTATIC, HELPER, "renderCubes",
                "(" + OBJECT_LIST_DESC
                        + "Lorg/joml/Matrix4f;Lorg/joml/Matrix3f;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)Z",
                false));
        call.add(new JumpInsnNode(IFEQ, fallback));
        call.add(new InsnNode(RETURN));
        call.add(fallback);
        call.add(new FrameNode(F_SAME, 0, null, 0, null));
        doRender.instructions.insertBefore(hook.cubeListLoad, call);
        doRender.maxStack = Math.max(doRender.maxStack, 10);
        return true;
    }

    public static boolean patchBasicRenderer(ClassNode target) {
        MethodNode tr = findMethod(target, "translateRotate", TRANSLATE_ROTATE_DESC);
        if (callsHelper(tr, "translateRotateFast")) {
            return true;
        }
        if (!matchesBasicRenderer(target)) {
            return false;
        }
        if (tr == null) {
            return false;
        }
        LabelNode fallback = new LabelNode();
        InsnList prefix = new InsnList();
        prefix.add(new FieldInsnNode(GETSTATIC, HELPER, "ENABLED", "Z"));
        prefix.add(new JumpInsnNode(IFEQ, fallback));
        prefix.add(new VarInsnNode(ALOAD, 1));
        prefix.add(new VarInsnNode(ALOAD, 0));
        prefix.add(new FieldInsnNode(GETFIELD, target.name, "rotationPointX", "F"));
        prefix.add(new VarInsnNode(ALOAD, 0));
        prefix.add(new FieldInsnNode(GETFIELD, target.name, "rotationPointY", "F"));
        prefix.add(new VarInsnNode(ALOAD, 0));
        prefix.add(new FieldInsnNode(GETFIELD, target.name, "rotationPointZ", "F"));
        prefix.add(new VarInsnNode(ALOAD, 0));
        prefix.add(new FieldInsnNode(GETFIELD, target.name, "rotateAngleX", "F"));
        prefix.add(new VarInsnNode(ALOAD, 0));
        prefix.add(new FieldInsnNode(GETFIELD, target.name, "rotateAngleY", "F"));
        prefix.add(new VarInsnNode(ALOAD, 0));
        prefix.add(new FieldInsnNode(GETFIELD, target.name, "rotateAngleZ", "F"));
        prefix.add(new MethodInsnNode(INVOKESTATIC, HELPER, "translateRotateFast",
                "(Lcom/mojang/blaze3d/vertex/PoseStack;FFFFFF)V", false));
        prefix.add(new InsnNode(RETURN));
        prefix.add(fallback);
        prefix.add(new FrameNode(F_SAME, 0, null, 0, null));
        tr.instructions.insert(prefix);
        tr.maxStack = Math.max(tr.maxStack, 8);
        return true;
    }

    private record DoRenderHook(AbstractInsnNode cubeListLoad, int mat4Slot, int mat3Slot) {}

    private static DoRenderHook resolveDoRenderHook(MethodNode method) {
        if (method == null || !method.tryCatchBlocks.isEmpty()) {
            return null;
        }
        var body = BytecodeInstructions.of(method);
        var code = body.code();
        if (code.length < 18) {
            return null;
        }
        // Match:
        // 0: ALOAD 1; INVOKEVIRTUAL Pose.m_252922_()Matrix4f; ASTORE mat4
        // 3: ALOAD 1; INVOKEVIRTUAL Pose.m_252943_()Matrix3f; ASTORE mat3
        if (!body.matches(0, List.of(
                variable(ALOAD, 1),
                member(INVOKEVIRTUAL, "com/mojang/blaze3d/vertex/PoseStack$Pose", "m_252922_", "()Lorg/joml/Matrix4f;"),
                opcode(ASTORE),
                variable(ALOAD, 1),
                member(INVOKEVIRTUAL, "com/mojang/blaze3d/vertex/PoseStack$Pose", "m_252943_", "()Lorg/joml/Matrix3f;"),
                opcode(ASTORE)))) {
            return null;
        }
        int mat4Slot = ((VarInsnNode) code[2]).var;
        int mat3Slot = ((VarInsnNode) code[5]).var;
        // Match mat3Override and mat4Override basic blocks right before cubeList.iterator().
        if (!body.matches(6, List.of(
                        variable(ALOAD, 0),
                        member(GETFIELD, ADVANCED_INTERNAL, "mat3Override", "Lorg/joml/Matrix3f;"),
                        opcode(IFNULL)))
                || !body.jumpsTo(8, 12)
                || !body.matches(9, List.of(
                        variable(ALOAD, 0),
                        member(GETFIELD, ADVANCED_INTERNAL, "mat3Override", "Lorg/joml/Matrix3f;"),
                        variable(ASTORE, mat3Slot)))
                || !body.matches(12, List.of(
                        variable(ALOAD, 0),
                        member(GETFIELD, ADVANCED_INTERNAL, "mat4Override", "Lorg/joml/Matrix4f;"),
                        opcode(IFNULL)))
                || !body.jumpsTo(14, 18)
                || !body.matches(15, List.of(
                        variable(ALOAD, 0),
                        member(GETFIELD, ADVANCED_INTERNAL, "mat4Override", "Lorg/joml/Matrix4f;"),
                        variable(ASTORE, mat4Slot)))
                || !body.matches(18, List.of(
                        variable(ALOAD, 0),
                        member(GETFIELD, ADVANCED_INTERNAL, "cubeList", OBJECT_LIST_DESC)))) {
            return null;
        }
        return new DoRenderHook(code[18], mat4Slot, mat3Slot);
    }

    private static boolean isExpectedTranslateRotate(MethodNode method) {
        if (method == null || !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        var body = BytecodeInstructions.of(method);
        var code = body.code();
        if (code.length < 25) {
            return false;
        }
        boolean hasTranslate = false;
        int axisRotations = 0;
        for (AbstractInsnNode insn : code) {
            if (member(INVOKEVIRTUAL, "com/mojang/blaze3d/vertex/PoseStack", "m_85837_", "(DDD)V").test(insn)) {
                hasTranslate = true;
            } else if (member(INVOKEINTERFACE, "com/mojang/math/Axis", "m_252961_", "(F)Lorg/joml/Quaternionf;").test(insn)) {
                axisRotations++;
            }
        }
        return hasTranslate && axisRotations == 3;
    }

    private static boolean callsHelper(MethodNode method, String helperMethodName) {
        if (method == null || method.instructions == null) {
            return false;
        }
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode call
                    && HELPER.equals(call.owner)
                    && helperMethodName.equals(call.name)) {
                return true;
            }
        }
        return false;
    }

    private static AbstractInsnNode singleReturn(MethodNode method) {
        AbstractInsnNode found = null;
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn.getOpcode() == RETURN) {
                if (found != null) {
                    return null;
                }
                found = insn;
            }
        }
        return found;
    }

    private static boolean hasField(ClassNode node, String name, String desc) {
        if (node.fields == null) {
            return false;
        }
        for (FieldNode f : node.fields) {
            if (name.equals(f.name) && desc.equals(f.desc)) {
                return true;
            }
        }
        return false;
    }

    private static MethodNode findMethod(ClassNode node, String name, String desc) {
        if (node == null || node.methods == null) {
            return null;
        }
        for (MethodNode m : node.methods) {
            if (name.equals(m.name) && desc.equals(m.desc)) {
                return m;
            }
        }
        return null;
    }
}
