package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeMatch.method;
import static io.github.stannummc.stannum.engine.BytecodeMatch.original;
import static org.objectweb.asm.Opcodes.*;

final class EquipmentMixinModules {
    private static final String INVENTORY = "top/theillusivec4/curios/common/capability/CurioInventoryCapability";
    private static final String STACKS = "top/theillusivec4/curios/common/inventory/CurioStacksHandler";
    private static final String DECAL = "com/bobmowzie/mowziesmobs/client/particle/ParticleDecal";
    private static final String RIBBON = "com/bobmowzie/mowziesmobs/client/particle/ParticleRibbon";
    private static final String VEC = "net/minecraft/world/phys/Vec3";

    private EquipmentMixinModules() {}

    static List<MixinModule> all() {
        return List.of(
                MixinModule.forMod("curios_slots", "curios", "Curios slot modifiers", "curios")
                        .anchors(INVENTORY.replace('/', '.'), STACKS.replace('/', '.'))
                        .serverPatch("CurioSlotMapMixin", "stannum.emptyCurioModifiers",
                                EquipmentMixinModules::curios, c -> expose(c, true))
                        .serverPatch("CurioEmptySlotsMixin", "stannum.emptyCurioModifiers",
                                EquipmentMixinModules::curios, c -> emptySlots(c, true)).build(),
                MixinModule.forMod("mowzie_decals", "mowziesmobs", "Mowzie's Mobs decals", "mowziesmobs")
                        .anchors(DECAL.replace('/', '.'))
                        .patch("DecalBoundsMixin", "stannum.decalBounds",
                                p -> bounds(p.findClass(DECAL), false), c -> bounds(c, true))
                        .patch("DecalQuadMixin", "stannum.decalQuad",
                                p -> planarMath(p.findClass("net/minecraft/world/phys/Vec2"))
                                        && quad(p.findClass(DECAL), false), c -> quad(c, true))
                        .optInPatch("RibbonDirectionsMixin", "stannum.ribbonDirections",
                                p -> vectorMath(p.findClass(VEC)) && ribbon(p.findClass(RIBBON), false),
                                c -> ribbon(c, true)).build());
    }

    private static boolean curios(BytecodeProbe p) {
        return expose(p.findClass(STACKS), false) && emptySlots(p.findClass(INVENTORY), false);
    }

    private static boolean expose(ClassNode c, boolean apply) {
        return c != null && STACKS.equals(c.name)
                && original(method(c, "getCachedModifiers", "()Ljava/util/Set;"), "c8080de1b16bc90f0cbb6ab6")
                && original(method(c, "<init>", "(Ltop/theillusivec4/curios/api/type/capability/ICuriosItemHandler;"
                        + "Ljava/lang/String;IZZZLtop/theillusivec4/curios/api/type/capability/ICurio$DropRule;)V"),
                        "cfd9c3bba47ddc68885eccb9")
                && SnapshotPatcher.expose(c, "cachedModifiers", apply);
    }

    private static boolean emptySlots(ClassNode c, boolean apply) {
        if (c == null || !INVENTORY.equals(c.name)) return false;
        var m = method(c, "clearCachedSlotModifiers", "()V");
        if (!original(m, "8d76a17cb8c47051c2f8d7c8")) return false;
        var a = BytecodeInstructions.of(m).code();
        // Only the first loop consumes the snapshot solely for isEmpty().
        if (!(a[28] instanceof JumpInsnNode empty) || empty.getOpcode() != IFNE) return false;
        if (apply) {
            var guard = new InsnList();
            guard.add(new VarInsnNode(ALOAD, 6));
            guard.add(SnapshotPatcher.check(STACKS));
            guard.add(new JumpInsnNode(IFNE, empty.label));
            m.instructions.insertBefore(a[23], guard);
        }
        return true;
    }

    private static boolean bounds(ClassNode c, boolean apply) {
        if (c == null || !DECAL.equals(c.name)) return false;
        var m = method(c, "render", "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V");
        if (!original(m, "dc75e34fe3222f10ae9e3c0e")
                || !original(method(c, "max", "([D)Ljava/util/OptionalDouble;"), "ef49a2d58f114501c0931eff")) {
            return false;
        }
        if (apply) {
            var a = BytecodeInstructions.of(m).code();
            // Preserve the four corner reads in order, including signed zero and NaN semantics.
            var fold = new InsnList();
            for (int i = 214; i <= 229; i += 5) {
                fold.add(a[i].clone(null));
                fold.add(a[i + 1].clone(null));
                if (i != 214) fold.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Math", "max", "(DD)D", false));
            }
            m.instructions.insertBefore(a[210], fold);
            for (int i = 210; i <= 234; i++) m.instructions.remove(a[i]);
        }
        return true;
    }

    private static boolean planarMath(ClassNode c) {
        String vec = "Lnet/minecraft/world/phys/Vec2;";
        return original(method(c, "<init>", "(FF)V"), "b324158b79ad6c5850f59efe")
                && original(method(c, "negated", "()" + vec), "d445ac58e69ce6218110792e")
                && original(method(c, "add", "(" + vec + ")" + vec), "30bd05a96a9fda745d8d3e98");
    }

    private static boolean quad(ClassNode c, boolean apply) {
        if (c == null || !DECAL.equals(c.name)) return false;
        String head = "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;";
        String vec = "Lnet/minecraft/world/phys/Vec2;";
        String vertex = head + "F".repeat(9) + "I)V";
        var m = method(c, "renderBlockDecal", head + "Lnet/minecraft/world/level/LevelReader;"
                + "Lnet/minecraft/core/BlockPos;DDD" + "F".repeat(11) + "I)V");
        if (!original(m, "96882f80f2157193107d792e")
                || !original(method(c, "rotateVec2", "(" + vec + "F)" + vec), "ce7a8ab8222e7318fd34dcd4")
                || !original(method(c, "decalVertex", vertex), "bb7956a2948978a390d07742")) return false;
        if (!apply) return true;

        // Clip first, then draw through the original vertex method so each call still reads the camera.
        var a = BytecodeInstructions.of(m).code();
        var code = new InsnList();
        var normal = new LabelNode();
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new VarInsnNode(ALOAD, 1));
        for (String field : new String[]{"x", "y"}) {
            code.add(new VarInsnNode(ALOAD, 22));
            code.add(new FieldInsnNode(GETFIELD, "net/minecraft/world/phys/Vec2", field, "F"));
        }
        for (int slot : new int[]{38, 39, 40, 41, 42, 10, 11, 12, 13, 14, 26, 17, 18, 19, 20}) {
            code.add(new VarInsnNode(FLOAD, slot));
        }
        code.add(new VarInsnNode(ILOAD, 21));
        String helper = "io/github/stannummc/stannum/compat/DecalQuad";
        String draw = "L" + helper + "$Vertex;";
        Type signature = Type.getMethodType(vertex);
        code.add(new InvokeDynamicInsnNode("draw", "()" + draw, BytecodeInstructions.LAMBDA_METAFACTORY,
                signature, new Handle(H_INVOKESTATIC, DECAL, "decalVertex", vertex, false), signature));
        code.add(new MethodInsnNode(INVOKESTATIC, helper, "draw", head + "F".repeat(17) + "I" + draw + ")Z", false));
        code.add(new JumpInsnNode(IFEQ, normal));
        code.add(new InsnNode(RETURN));
        code.add(normal);
        m.instructions.insertBefore(a[161], code);
        m.maxStack = Math.max(21, m.maxStack);
        return true;
    }

    private static boolean vectorMath(ClassNode c) {
        return original(method(c, "scale", "(D)L" + VEC + ";"), "ac60a193452241b11339a659")
                && original(method(c, "multiply", "(DDD)L" + VEC + ";"), "38089f0169412f53b7ae0bc4")
                && original(method(c, "<init>", "(DDD)V"), "b7c4c17314e36b20f137b087");
    }

    private static boolean ribbon(ClassNode c, boolean apply) {
        if (c == null || !RIBBON.equals(c.name)) return false;
        var m = method(c, "render", "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V");
        if (!original(m, "aae080691fd837ca85b0f2cf")) return false;
        if (!apply) return true;
        var a = BytecodeInstructions.of(m).code();
        var code = m.instructions;
        int saved = m.maxLocals;
        m.maxLocals += 7;
        var init = new InsnList();
        init.add(new InsnNode(ACONST_NULL));
        init.add(new VarInsnNode(ASTORE, saved));
        for (int k = 1; k < 7; k += 2) {
            init.add(new InsnNode(DCONST_0));
            init.add(new VarInsnNode(DSTORE, saved + k));
        }
        code.insert(init);
        // Keep the previous direction as scalars until the next segment, including across holes.
        code.insert(a[410], saveDirection(saved));
        code.insert(a[568], saveDirection(saved));
        var ordinary = new LabelNode();
        var ready = new LabelNode();
        var negative = new InsnList();
        negative.add(new VarInsnNode(ALOAD, saved));
        negative.add(new JumpInsnNode(IFNULL, ordinary));
        negative.add(new VarInsnNode(ALOAD, saved));
        negative.add(a[416].clone(null));
        negative.add(a[417].clone(null));
        negative.add(new JumpInsnNode(GOTO, ready));
        negative.add(ordinary);
        negative.add(new InsnNode(ACONST_NULL));
        negative.add(ready);
        code.insertBefore(a[415], negative);
        for (int i = 415; i <= 417; i++) code.remove(a[i]);
        code.set(a[421], new InsnNode(ACONST_NULL));
        for (int i = 0; i < 6; i++) {
            int index = (i < 3 ? 484 : 506) + 5 * (i % 3);
            var read = new InsnList();
            int coord = saved + 1 + 2 * (i % 3);
            if (i < 3) {
                // A Vec3 subclass may alter scale(-1) or return null. Keep those reads in order.
                var direct = new LabelNode();
                var end = new LabelNode();
                read.add(new VarInsnNode(ALOAD, saved));
                read.add(new JumpInsnNode(IFNULL, direct));
                for (int j = 0; j < 4; j++) read.add(a[index + j].clone(null));
                read.add(new JumpInsnNode(GOTO, end));
                read.add(direct);
                read.add(new VarInsnNode(DLOAD, coord));
                read.add(new LdcInsnNode(-1.0D));
                read.add(new InsnNode(DMUL));
                read.add(end);
            } else {
                read.add(new VarInsnNode(DLOAD, coord));
            }
            code.insertBefore(a[index], read);
            for (int j = 0; j < 4; j++) code.remove(a[index + j]);
        }
        m.maxStack += 3;
        return true;
    }

    private static InsnList saveDirection(int saved) {
        var result = new InsnList();
        var custom = new LabelNode();
        result.add(new VarInsnNode(ALOAD, 15));
        result.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
        result.add(new LdcInsnNode(Type.getObjectType(VEC)));
        result.add(new JumpInsnNode(IF_ACMPNE, custom));
        result.add(new InsnNode(ACONST_NULL));
        result.add(new VarInsnNode(ASTORE, saved));
        var copy = new LabelNode();
        result.add(new JumpInsnNode(GOTO, copy));
        result.add(custom);
        result.add(new VarInsnNode(ALOAD, 15));
        result.add(new VarInsnNode(ASTORE, saved));
        result.add(copy);
        int slot = saved + 1;
        for (String axis : new String[]{"x", "y", "z"}) {
            result.add(new VarInsnNode(ALOAD, 15));
            result.add(new FieldInsnNode(GETFIELD, VEC, axis, "D"));
            result.add(new VarInsnNode(DSTORE, slot));
            slot += 2;
        }
        return result;
    }
}
