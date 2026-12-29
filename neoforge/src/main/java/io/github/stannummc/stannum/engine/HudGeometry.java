package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.RenderTarget.method;
import static org.objectweb.asm.Opcodes.*;

/** Keep blit, opacity callbacks and shared-buffer flushes in their original order. */
final class HudGeometry {
    private static final String POINT = "squeek/appleskin/util/IntPoint";
    private static final String BORDER_COLOR = "stannum$borderColor";

    private HudGeometry() {}

    static MixinModule appleSkin() {
        var icons = new RenderTarget("squeek.appleskin.client.HUDOverlayHandler", HudGeometry::icons);
        return MixinModule.forMod("appleskin_icons", "appleskin", "AppleSkin saturation offsets", "appleskin")
                .anchors(icons.owner())
                .optInPatch("OverflowIconsMixin", "stannum.overflowIcons", p -> {
                    var point = p.findClass(POINT.replace('/', '.'));
                    return point != null && "java/lang/Object".equals(point.superName)
                            && point.methods.stream().noneMatch(m -> m.name.equals("<clinit>"))
                            && method(point, "<init>", "()V",
                            "38e1165a806faa20f1465a52bcfdf9c02cf5008405493009e7cac135b4faa173") != null
                            && point.fields.stream().filter(f -> ("x".equals(f.name) || "y".equals(f.name))
                            && f.desc.equals("I") && (f.access & (ACC_STATIC | ACC_VOLATILE)) == 0).count() == 2
                            && icons.matches(p);
                }, icons::patch)
                .build();
    }

    private static Runnable icons(ClassNode owner) {
        var pulse = method(owner, "drawSaturationOverlay",
                "(FFLnet/minecraft/world/entity/player/Player;Lnet/minecraft/client/gui/GuiGraphics;IIFI)V",
                "8bc6dc254a6b807b3430d5f15b7cb5301666f52c39be5f292edc52a06e85dc2d");
        if (pulse == null) return null;
        return () -> {
            var copy = RenderLocals.expanded(owner, pulse);
            var code = BytecodeInstructions.of(copy).code();
            var uv = new LabelNode();
            var empty = new InsnList();
            // A short offset list means (0,0), not a missing icon. The in-bounds null test stays intact.
            empty.add(new InsnNode(ACONST_NULL));
            empty.add(new VarInsnNode(ASTORE, 14));
            empty.add(new VarInsnNode(ILOAD, 4));
            empty.add(new VarInsnNode(ISTORE, 15));
            empty.add(new VarInsnNode(ILOAD, 5));
            empty.add(new VarInsnNode(ISTORE, 16));
            empty.add(new JumpInsnNode(GOTO, uv));
            copy.instructions.insertBefore(code[58], empty);
            for (int i = 58; i <= 60; i++) copy.instructions.remove(code[i]);
            copy.instructions.insertBefore(code[75], uv);
            copy.instructions.insert(uv, new FrameNode(F_NEW, 17, new Object[]{
                    FLOAT, FLOAT, "net/minecraft/world/entity/player/Player", "net/minecraft/client/gui/GuiGraphics",
                    INTEGER, INTEGER, FLOAT, INTEGER, FLOAT, INTEGER, INTEGER, INTEGER, "java/util/Vector", INTEGER,
                    POINT, INTEGER, INTEGER}, 0, null));
            owner.methods.set(owner.methods.indexOf(pulse), copy);
        };
    }

    static RenderTarget border() {
        return new RenderTarget("snownee.jade.api.ui.BoxStyle$GradientBorder", owner -> {
            var render = method(owner, "render",
                    "(Lnet/minecraft/client/gui/GuiGraphics;Lsnownee/jade/impl/ui/StyledElement;FFFFF)V",
                    "fbd8ffb6e7f006ecdbe80867843c7c1a00425de4b85c03416ac024f3b7ad701d");
            if (render == null || owner.methods.stream().anyMatch(m -> m.name.equals(BORDER_COLOR))) return null;
            return () -> scalarColors(owner, render);
        });
    }

    private static void scalarColors(ClassNode owner, MethodNode render) {
        var copy = RenderLocals.expanded(owner, render);
        var code = BytecodeInstructions.of(copy).code();
        var single = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, BORDER_COLOR,
                "(L" + owner.name + ";IF)I", null, null);
        // The sentinel leaves the corresponding zero-initialized array slot untouched. Keep both
        // field reads for normal colors, including the order relative to all four applyAlpha calls.
        var clear = new LabelNode();
        var out = single.instructions;
        for (int step = 0; step < 2; step++) {
            out.add(new VarInsnNode(ALOAD, 0));
            out.add(code[99].clone(null));
            out.add(new VarInsnNode(ILOAD, 1));
            out.add(new InsnNode(IALOAD));
            if (step == 0) {
                out.add(new InsnNode(ICONST_M1));
                out.add(new JumpInsnNode(IF_ICMPEQ, clear));
            }
        }
        out.add(new VarInsnNode(FLOAD, 2));
        out.add(code[111].clone(null));
        out.add(new InsnNode(IRETURN));
        out.add(clear);
        out.add(new FrameNode(F_SAME, 0, null, 0, null));
        out.add(new InsnNode(ICONST_0));
        out.add(new InsnNode(IRETURN));
        single.maxStack = 2;
        single.maxLocals = 3;
        int first = copy.maxLocals;
        copy.maxLocals += 4;
        var work = new InsnList();
        for (int index = 0; index < 4; index++) {
            work.add(new VarInsnNode(ALOAD, 0));
            work.add(new InsnNode(ICONST_0 + index));
            work.add(new VarInsnNode(FLOAD, 7));
            work.add(new MethodInsnNode(INVOKESTATIC, owner.name, BORDER_COLOR, single.desc, false));
            work.add(new VarInsnNode(ISTORE, first + index));
        }
        var in = copy.instructions;
        in.insertBefore(code[90], work);
        for (var op = code[90]; op != code[115]; ) {
            var next = op.getNext();
            if (op.getOpcode() >= 0 || op instanceof FrameNode) in.remove(op);
            op = next;
        }
        if (copy.localVariables != null) copy.localVariables.removeIf(v -> v.index == 9 || v.index == 10);
        for (int i : List.of(131, 134, 159, 162, 173, 176, 192, 195)) {
            in.set(code[i], new VarInsnNode(ILOAD, first + code[i + 1].getOpcode() - ICONST_0));
            in.remove(code[i + 1]);
            in.remove(code[i + 2]);
        }
        owner.methods.set(owner.methods.indexOf(render), copy);
        owner.methods.add(single);
    }
}
