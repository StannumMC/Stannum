package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.RenderTarget.method;
import static io.github.stannummc.stannum.engine.RenderWorkModules.body;
import static org.objectweb.asm.Opcodes.*;

final class HudTextModules {
    private static final String COMPAT = "io/github/stannummc/stannum/compat/";
    private static final String ALIGN = "snownee/jade/api/ui/IElement$Align";

    private HudTextModules() {}

    static MixinModule neat() {
        var text = new RenderTarget("vazkii.neat.HealthBarRenderer", HudTextModules::health);
        return MixinModule.forMod("neat_health", "neat", "Neat health labels", "neat")
                .anchors(text.owner())
                .optInPatch("HealthPatternMixin", "stannum.healthPattern", text::matches, text::patch)
                .build();
    }

    private static Runnable health(ClassNode node) {
        int start;
        if (body(node, "hookRender", "6c345a0274b2d7e31c0282e7a297c1d45826a4f053a90e216944291cd4d385fd")) start = 516;
        else if (body(node, "hookRender", "c208749f1edba60e17358d086e1f19583ecf4f1b31439491b6b90b6e2492090b")) start = 506;
        else return null;
        var hook = node.methods.stream().filter(m -> m.name.equals("hookRender")).findFirst().orElseThrow();
        var code = BytecodeInstructions.of(hook).code();
        if (!(code[start] instanceof TypeInsnNode type) || !"java/text/DecimalFormat".equals(type.desc)) return null;
        return () -> {
            hook.instructions.remove(code[start]);
            hook.instructions.remove(code[start + 1]);
            hook.instructions.set(code[start + 4], new MethodInsnNode(INVOKESTATIC, COMPAT + "HealthPattern",
                    "create", "(Ljava/lang/String;)Ljava/text/DecimalFormat;", false));
        };
    }

    static MixinModule jade() {
        var line = new RenderTarget("snownee.jade.impl.Tooltip$Line", HudTextModules::aligned);
        var border = HudGeometry.border();
        return MixinModule.forMod("jade_alignment", "jade", "Jade tooltip alignment", "jade")
                .anchors(line.owner())
                .patch("BorderColorsMixin", "stannum.jadeBorderColors", border::matches, border::patch)
                .optInPatch("EmptyAlignmentMixin", "stannum.jadeEmptyGroups", p -> {
                    var alignment = p.findClass(ALIGN.replace('/', '.'));
                    return alignment != null && method(alignment, "<clinit>", "()V",
                            "146435c9d4c1a8ea5b3d3e9d2190d07596c727e8f511d56bcd83f1d384027927") != null && line.matches(p);
                }, line::patch)
                .build();
    }

    private static Runnable aligned(ClassNode node) {
        if (!body(node, "renderAligned,alignedElements", "a830901480780e95e8f354465fbc08420cee8ee887da3c8567e8b9e377241c4d")
                || method(node, "sort", "()V", "75d411ff90bdb485a7095b9111ace2678b6ebbf807e73c23878034376471ce0a") == null
                || method(node, "<init>", "()V", "012b347841eebb5f0ac5c0eebd834f58a19c9a1717d76c0a3f5947fda5a09abb") == null) return null;
        var render = node.methods.stream().filter(m -> m.name.equals("renderAligned")).findFirst().orElseThrow();
        return () -> {
            var original = new LabelNode();
            var check = new InsnList();
            check.add(new VarInsnNode(ALOAD, 0));
            check.add(new LdcInsnNode(Type.getObjectType(node.name)));
            check.add(new VarInsnNode(ALOAD, 0));
            check.add(new FieldInsnNode(GETFIELD, node.name, "sorted", "Z"));
            check.add(new VarInsnNode(ALOAD, 0));
            check.add(new FieldInsnNode(GETFIELD, node.name, "elements", "Ljava/util/List;"));
            check.add(new VarInsnNode(ALOAD, 0));
            check.add(new FieldInsnNode(GETFIELD, node.name, "starts", "[I"));
            check.add(new VarInsnNode(ALOAD, 6));
            check.add(new MethodInsnNode(INVOKESTATIC, COMPAT + "TooltipAlignment", "empty",
                    "(Ljava/lang/Object;Ljava/lang/Class;ZLjava/util/List;[ILjava/lang/Enum;)Z", false));
            check.add(new JumpInsnNode(IFEQ, original));
            check.add(new InsnNode(RETURN));
            check.add(original);
            check.add(RenderTarget.frame(render, node.name, "net/minecraft/client/gui/GuiGraphics", FLOAT, FLOAT, FLOAT, FLOAT, ALIGN));
            render.instructions.insert(check);
            render.maxStack = Math.max(6, render.maxStack);
        };
    }
}
