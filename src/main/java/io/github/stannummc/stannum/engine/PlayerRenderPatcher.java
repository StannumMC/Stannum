package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static io.github.stannummc.stannum.engine.GameplayGuards.exact;
import static io.github.stannummc.stannum.engine.GameplayMixinModules.type;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class PlayerRenderPatcher {
    static final String ARMOR = "lain.mods.cos.impl.client.PlayerRenderHandler";
    static final String PLAYER = "dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer";
    static final String RANK = "mods.flammpfeil.slashblade.client.renderer.gui.RankRenderer";
    private static final String EVENT = "(Lnet/minecraftforge/client/event/";
    private static final String INPUTS = "(Lnet/minecraft/core/NonNullList;ILnet/minecraft/world/item/ItemStack;)";
    private static final String VECTOR = "Ldev/kosmx/playerAnim/core/util/Vec3f;";
    private static final String GIFT = "cn.star.a_belated_gift.mixin.client.MixinRankRenderer";
    private static final String POST = EVENT + "RenderGuiOverlayEvent$Post;";
    private static final String CALLBACK = "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    private static final String RENDER = "stannum$renderRank";
    private static final String READY = "stannum$rankCallbackReady";

    private PlayerRenderPatcher() {}

    static boolean armor(ClassNode node, boolean apply) {
        var pre = method(node, "handlePreRenderPlayer_High", EVENT + "RenderPlayerEvent$Pre;)V");
        var hand = method(node, "handleRenderHand_High", EVENT + "RenderHandEvent;)V");
        var arm = method(node, "handleRenderArm_High", EVENT + "RenderArmEvent;)V");
        if (!original(pre, "ff4c7029a8cc652563202b2f") || !original(hand, "a599507f3bced5e8a96231a7")
                || !original(arm, "d656baca2a74c47c63865f3c")
                || !original(method(node, "restoreItems", "(Ljava/util/Deque;)V"), "bbc8689502ab7103f7faa77d")
                || !original(method(node, "lambda$handlePreRenderPlayer_High$0", INPUTS + "V"), "25c07e701ee1167c3a077c95")
                || !original(method(node, "lambda$handleRenderHand_High$1", INPUTS + "V"), "919f8a3fface44162dc3ec52")
                || !original(method(node, "lambda$handleRenderArm_High$2", INPUTS + "V"), "900658ef08e3784b83248cc6")) return false;
        if (!apply) return true;
        for (var m : List.of(pre, hand, arm)) {
            var make = of(m).code()[33];
            var lease = new MethodNode();
            Label original = new Label(), ready = new Label();
            lease.visitMethodInsn(INVOKESTATIC, "com/mojang/blaze3d/systems/RenderSystem", "isOnRenderThread", "()Z", false);
            lease.visitJumpInsn(IFEQ, original);
            lease.visitMethodInsn(INVOKESTATIC, "io/github/stannummc/stannum/compat/CosmeticRestore", "borrow",
                    INPUTS + "Ljava/lang/Runnable;", false);
            lease.visitJumpInsn(GOTO, ready);
            lease.visitLabel(original);
            lease.instructions.add(make.clone(null));
            lease.visitLabel(ready);
            m.instructions.insertBefore(make, lease.instructions);
            m.instructions.remove(make);
            m.maxStack++;
        }
        return true;
    }

    static boolean rotationCompatible(BytecodeProbe p) {
        var vectors = p.findClass("dev.kosmx.playerAnim.core.util.Vector3");
        return rotation(p.findClass(PLAYER), false)
                && original(method(p.findClass(PLAYER + "$BodyPart"), "getBodyRotation", "(" + VECTOR + ")" + VECTOR),
                "4e3f499445ea52934ad9cf77")
                && original(method(p.findClass("dev.kosmx.playerAnim.core.util.Vec3f"), "<init>", "(FFF)V"), "2f9f2ed7594e169e59e94433")
                && original(method(vectors, "getX", "()Ljava/lang/Number;"), "7a267e720cb9a011e02be4fc")
                && original(method(vectors, "getY", "()Ljava/lang/Number;"), "7d5171f3b083431eae7f27ac")
                && original(method(vectors, "getZ", "()Ljava/lang/Number;"), "5ff2060523a5940f495c2f35");
    }

    static boolean rotation(ClassNode node, boolean apply) {
        var m = method(node, "get3DTransform", "(Ljava/lang/String;Ldev/kosmx/playerAnim/api/TransformType;F" + VECTOR + ")" + VECTOR);
        if (!original(m, "86a5606a0727fe50a8f44c1e")) return false;
        if (!apply) return true;
        var copy = of(m).code()[23];
        var fast = new MethodNode();
        var slow = new Label();
        exact(fast, 5, node.name + "$BodyPart", slow);
        // Empty body parts return their input reference. Preserve the outer copy in that case.
        fast.visitVarInsn(ALOAD, 6);
        fast.visitVarInsn(ALOAD, 4);
        fast.visitJumpInsn(IF_ACMPEQ, slow);
        fast.visitVarInsn(ALOAD, 6);
        fast.visitInsn(ARETURN);
        fast.visitLabel(slow);
        m.instructions.insertBefore(copy, fast.instructions);
        return true;
    }

    static boolean rankCompatible(BytecodeProbe p) {
        return original(method(p.findClass(RANK), "renderTick", POST + ")V"), "2a036cda3e5861a6fd86c22b")
                && original(method(p.findClass(GIFT), "abg$renderBatched", POST + "L" + CALLBACK + ";)V"),
                "355476a6b8e73f04c7cde018");
    }

    static boolean rank(ClassNode node) {
        var m = method(node, "renderTick", POST + ")V");
        if (m == null || !m.tryCatchBlocks.isEmpty() || method(node, RENDER, m.desc) != null
                || node.fields.stream().anyMatch(f -> f.name.equals(READY))) return false;
        var b = of(m);
        var code = b.code();
        if (code.length != 44 || !(code[9] instanceof MethodInsnNode call) || !call.name.endsWith("$abg$renderBatched")
                || !b.matches(0, List.of(type(NEW, CALLBACK), opcode(DUP),
                n -> n instanceof LdcInsnNode ldc && "renderTick".equals(ldc.cst), opcode(ICONST_1),
                member(INVOKESPECIAL, CALLBACK, "<init>", "(Ljava/lang/String;Z)V"),
                variable(ASTORE, 6), variable(ALOAD, 0), variable(ALOAD, 1), variable(ALOAD, 6),
                member(INVOKESPECIAL, node.name, call.name, POST + "L" + CALLBACK + ";)V"), variable(ALOAD, 6),
                member(INVOKEVIRTUAL, CALLBACK, "isCancelled", "()Z"), opcode(IFEQ)))
                || !b.jumpsTo(12, 14) || code[13].getOpcode() != RETURN) return false;
        var handler = method(node, call.name, call.desc);
        if (handler == null || !GIFT.equals(mergedOwner(handler)) || handler.tryCatchBlocks.size() != 2
                || (handler.access & (ACC_STATIC | ACC_PRIVATE | ACC_SYNCHRONIZED)) != ACC_PRIVATE) return false;
        var h = of(handler);
        if (h.code().length != 194 || !h.matches(0, List.of(variable(ALOAD, 2),
                member(INVOKEVIRTUAL, CALLBACK, "cancel", "()V"))) || h.boundaries().get(0)) return false;
        for (int i = 2; i < h.code().length; i++) {
            if (h.code()[i] instanceof VarInsnNode var && var.var == 2) return false;
        }
        // Only the mixin suffix varies with the mod list. Verify the complete body and both
        // cleanup ranges of the merged handler before removing the private copy's first call.
        var render = new MethodNode(handler.access, "handler$bge000$abg$renderBatched", handler.desc, null, null);
        handler.accept(render);
        if (!original(render, "309e07fc671b917ad5713afa")) return false;
        render.access = ACC_PRIVATE | ACC_SYNTHETIC;
        render.name = RENDER;
        render.desc = m.desc;
        render.visibleAnnotations = render.invisibleAnnotations = null;
        render.visibleParameterAnnotations = render.invisibleParameterAnnotations = null;
        render.parameters = null;
        render.localVariables = null;
        for (var instruction : render.instructions.toArray()) {
            if (instruction instanceof FrameNode) render.instructions.remove(instruction);
        }
        var copied = of(render).code();
        render.instructions.remove(copied[0]);
        render.instructions.remove(copied[1]);
        node.methods.add(render);
        node.fields.add(new FieldNode(ACC_PRIVATE | ACC_STATIC | ACC_VOLATILE | ACC_SYNTHETIC, READY, "Z", null, null));
        var fast = new MethodNode();
        var initial = new Label();
        fast.visitFieldInsn(GETSTATIC, node.name, READY, "Z");
        fast.visitJumpInsn(IFEQ, initial);
        fast.visitVarInsn(ALOAD, 0);
        fast.visitVarInsn(ALOAD, 1);
        fast.visitMethodInsn(INVOKESPECIAL, node.name, RENDER, m.desc, false);
        fast.visitInsn(RETURN);
        fast.visitLabel(initial);
        m.instructions.insert(fast.instructions);
        m.instructions.insertBefore(code[13], new InsnNode(ICONST_1));
        m.instructions.insertBefore(code[13], new FieldInsnNode(PUTSTATIC, node.name, READY, "Z"));
        return true;
    }
}
