package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

/**
 * Bytecode contract verifier and zero-CallbackInfo ASM patcher for GeckoLib
 * {@code software.bernie.geckolib.renderer.GeoRenderer#renderCubesOfBone}.
 */
public final class GeckoLibArenaPatcher {
    public static final String PROPERTY = "stannum.geckolibNativeArena";
    public static final String TARGET = "software.bernie.geckolib.renderer.GeoRenderer";
    public static final String MIXIN = "io.github.stannummc.stannum.mixin.geckolib.GeoRendererArenaMixin";

    private static final String TARGET_INTERNAL = TARGET.replace('.', '/');
    private static final String HELPER = "io/github/stannummc/stannum/compat/PackedGeckoLibGeometry";
    private static final String GEO_BONE_INTERNAL = "software/bernie/geckolib/cache/object/GeoBone";
    private static final String GEO_CUBE_INTERNAL = "software/bernie/geckolib/cache/object/GeoCube";
    private static final String GEO_QUAD_INTERNAL = "software/bernie/geckolib/cache/object/GeoQuad";
    private static final String GEO_VERTEX_INTERNAL = "software/bernie/geckolib/cache/object/GeoVertex";

    private static final String RENDER_CUBES_METHOD = "renderCubesOfBone";
    private static final String RENDER_CUBES_DESC =
            "(Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lsoftware/bernie/geckolib/cache/object/GeoBone;"
                    + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V";
    private static final String RENDER_CUBE_DESC =
            "(Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lsoftware/bernie/geckolib/cache/object/GeoCube;"
                    + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V";
    private static final String CREATE_VERTS_DESC =
            "(Lsoftware/bernie/geckolib/cache/object/GeoQuad;"
                    + "Lorg/joml/Matrix4f;Lorg/joml/Vector3f;"
                    + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V";
    private static final String HELPER_DESC =
            "(L" + TARGET_INTERNAL + ";"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lsoftware/bernie/geckolib/cache/object/GeoBone;"
                    + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)Z";

    private GeckoLibArenaPatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return probe.hasClass("net.caffeinemc.mods.sodium.api.vertex.format.common.ModelVertex")
                && probe.hasMethod("software.bernie.geckolib.cache.object.GeoBone", "isHidden", "()Z")
                && probe.hasMethod("software.bernie.geckolib.cache.object.GeoBone", "getCubes", "()Ljava/util/List;")
                && probe.hasMethod("software.bernie.geckolib.cache.object.GeoCube", "quads",
                        "()[L" + GEO_QUAD_INTERNAL + ";")
                && probe.hasMethod("software.bernie.geckolib.cache.object.GeoCube", "pivot",
                        "()Lnet/minecraft/world/phys/Vec3;")
                && probe.hasMethod("software.bernie.geckolib.cache.object.GeoCube", "rotation",
                        "()Lnet/minecraft/world/phys/Vec3;")
                && probe.hasMethod("software.bernie.geckolib.cache.object.GeoCube", "size",
                        "()Lnet/minecraft/world/phys/Vec3;")
                && probe.hasMethod("software.bernie.geckolib.cache.object.GeoQuad", "vertices",
                        "()[L" + GEO_VERTEX_INTERNAL + ";")
                && probe.hasMethod("software.bernie.geckolib.cache.object.GeoQuad", "normal",
                        "()Lorg/joml/Vector3f;")
                && probe.hasMethod("software.bernie.geckolib.cache.object.GeoVertex", "position",
                        "()Lorg/joml/Vector3f;")
                && probe.hasMethod("software.bernie.geckolib.cache.object.GeoVertex", "texU", "()F")
                && probe.hasMethod("software.bernie.geckolib.cache.object.GeoVertex", "texV", "()F")
                && matchesGeoRenderer(probe.findClass(TARGET));
    }

    public static boolean matchesGeoRenderer(ClassNode node) {
        if (node == null || !TARGET_INTERNAL.equals(node.name)) {
            return false;
        }
        MethodNode renderCubes = findMethod(node, RENDER_CUBES_METHOD, RENDER_CUBES_DESC);
        MethodNode renderCube = findMethod(node, "renderCube", RENDER_CUBE_DESC);
        MethodNode createVerts = findMethod(node, "createVerticesOfQuad", CREATE_VERTS_DESC);
        if (renderCubes == null || renderCube == null || createVerts == null) {
            return false;
        }
        if ((renderCubes.access & ACC_ABSTRACT) != 0 || !renderCubes.tryCatchBlocks.isEmpty()) {
            return false;
        }
        if (callsHelper(renderCubes, RENDER_CUBES_METHOD)) {
            return true;
        }
        var body = BytecodeInstructions.of(renderCubes);
        return body.matches(0, List.of(
                variable(ALOAD, 2),
                member(INVOKEVIRTUAL, GEO_BONE_INTERNAL, "isHidden", "()Z"),
                opcode(IFEQ)));
    }

    public static boolean patchGeoRenderer(ClassNode target) {
        if (!matchesGeoRenderer(target)) {
            return false;
        }
        MethodNode renderCubes = findMethod(target, RENDER_CUBES_METHOD, RENDER_CUBES_DESC);
        if (renderCubes == null) {
            return false;
        }
        if (callsHelper(renderCubes, RENDER_CUBES_METHOD)) {
            return true;
        }
        LabelNode fallback = new LabelNode();
        InsnList prefix = new InsnList();
        prefix.add(new VarInsnNode(ALOAD, 0));
        prefix.add(new VarInsnNode(ALOAD, 1));
        prefix.add(new VarInsnNode(ALOAD, 2));
        prefix.add(new VarInsnNode(ALOAD, 3));
        prefix.add(new VarInsnNode(ILOAD, 4));
        prefix.add(new VarInsnNode(ILOAD, 5));
        prefix.add(new VarInsnNode(FLOAD, 6));
        prefix.add(new VarInsnNode(FLOAD, 7));
        prefix.add(new VarInsnNode(FLOAD, 8));
        prefix.add(new VarInsnNode(FLOAD, 9));
        prefix.add(new MethodInsnNode(INVOKESTATIC, HELPER, RENDER_CUBES_METHOD, HELPER_DESC, false));
        prefix.add(new JumpInsnNode(IFEQ, fallback));
        prefix.add(new InsnNode(RETURN));
        prefix.add(fallback);
        prefix.add(new FrameNode(F_SAME, 0, null, 0, null));
        renderCubes.instructions.insert(prefix);
        renderCubes.maxStack = Math.max(renderCubes.maxStack, 10);
        return true;
    }

    private static boolean callsHelper(MethodNode method, String name) {
        if (method == null || method.instructions == null) {
            return false;
        }
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode call && HELPER.equals(call.owner) && name.equals(call.name)) {
                return true;
            }
        }
        return false;
    }

    private static MethodNode findMethod(ClassNode node, String name, String desc) {
        if (node == null || node.methods == null) {
            return null;
        }
        for (MethodNode method : node.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }
}
