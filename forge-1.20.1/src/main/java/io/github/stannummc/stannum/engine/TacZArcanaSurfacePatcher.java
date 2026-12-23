package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

final class TacZArcanaSurfacePatcher {
    static final String CUBE_MIXIN = "io.github.stannummc.stannum.mixin.tacz.TacZCubeGeometryMixin";
    static final String PART_MIXIN = "io.github.stannummc.stannum.mixin.tacz.TacZPartPoseMixin";

    private static final String ARCANA_CLIENT = "group/taczexpands/client/";
    private static final String ARCANA_CUBE = "group.taczexpands.client.mixin.MixinSurfaceCube";
    private static final String ARCANA_PART = "group.taczexpands.client.mixin.MixinSurfacePart";
    private static final String POLYGONS = "[Lcom/tacz/guns/client/model/bedrock/BedrockPolygon;";
    private static final String SURFACE_MAP = "Ljava/util/Map;";
    private static final String PART_ACCESS = "io/github/stannummc/stannum/resources/PackedTacZGeometry$SurfaceCompile";
    private static final String PART_GUARD = "stannum$requiresSurfaceCompile";

    private TacZArcanaSurfacePatcher() {}

    static boolean patchCube(ClassNode target) {
        if (!target.interfaces.contains(ARCANA_CLIENT + "accessor/IAccessorSurfaceCube")) return false;
        for (MethodNode guard : target.methods) {
            if (!guard.name.endsWith("stannum$useOriginalPolygons") || !"(Z)Z".equals(guard.desc)
                    || !CUBE_MIXIN.equals(mergedOwner(guard))) continue;
            var body = BytecodeInstructions.of(guard);
            if (body.code().length != 2 || !body.matches(0, List.of(opcode(ICONST_0), opcode(IRETURN)))) return false;
            String surfaceField = surfaceField(target);
            guard.instructions.clear();
            if (surfaceField == null) {
                guard.instructions.add(new InsnNode(ICONST_1));
            } else {
                guard.instructions.add(new VarInsnNode(ALOAD, 0));
                guard.instructions.add(new FieldInsnNode(GETFIELD, target.name, surfaceField, SURFACE_MAP));
                guard.instructions.add(new MethodInsnNode(INVOKESTATIC, "java/util/Objects", "nonNull",
                        "(Ljava/lang/Object;)Z", false));
                guard.instructions.add(new VarInsnNode(ILOAD, 1));
                guard.instructions.add(new InsnNode(IOR));
            }
            guard.instructions.add(new InsnNode(IRETURN));
            guard.localVariables = null;
            guard.maxStack = 2;
            return true;
        }
        return false;
    }

    private static String surfaceField(ClassNode target) {
        for (MethodNode binder : target.methods) {
            if (!"sRgm2iTr".equals(binder.name) || !"(Ljava/util/List;)V".equals(binder.desc)
                    || !ARCANA_CUBE.equals(mergedOwner(binder))) continue;
            boolean readsPolygons = false;
            String fieldName = null;
            for (var node : binder.instructions) {
                if (!(node instanceof FieldInsnNode field) || !target.name.equals(field.owner)) continue;
                if (field.getOpcode() == GETFIELD && "polygons".equals(field.name) && POLYGONS.equals(field.desc)) {
                    readsPolygons = true;
                }
                if (field.getOpcode() == PUTFIELD && SURFACE_MAP.equals(field.desc)) {
                    if (fieldName != null && !fieldName.equals(field.name)) return null;
                    fieldName = field.name;
                }
            }
            return readsPolygons ? fieldName : null;
        }
        return null;
    }

    static boolean patchPart(ClassNode target) {
        if (!target.interfaces.contains(ARCANA_CLIENT + "accessor/IAccessorSurfacePart")
                || target.interfaces.contains(PART_ACCESS)) return false;
        MethodNode guard = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, PART_GUARD, "()Z", null, null);
        MethodNode original = target.methods.stream()
                .filter(m -> "YSkp67xv".equals(m.name) && "()Z".equals(m.desc) && ARCANA_PART.equals(mergedOwner(m)))
                .findFirst().orElse(null);
        var body = original == null ? null : BytecodeInstructions.of(original);
        if (body != null && body.code().length == 3 && body.matches(0, List.of(variable(ALOAD, 0),
                n -> n instanceof FieldInsnNode field && field.getOpcode() == GETFIELD
                        && target.name.equals(field.owner) && "Z".equals(field.desc),
                opcode(IRETURN)))) {
            guard.instructions.add(new VarInsnNode(ALOAD, 0));
            guard.instructions.add(new MethodInsnNode(INVOKEVIRTUAL, target.name, original.name, original.desc, false));
        } else {
            guard.instructions.add(new InsnNode(ICONST_1));
        }
        guard.instructions.add(new InsnNode(IRETURN));
        guard.maxStack = 1;
        guard.maxLocals = 1;
        target.methods.add(guard);
        target.interfaces.add(PART_ACCESS);
        return true;
    }
}
