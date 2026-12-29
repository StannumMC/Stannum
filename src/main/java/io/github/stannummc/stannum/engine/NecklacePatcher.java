package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class NecklacePatcher {
    static final String COMPAT = "io.github.thatpreston.mermod.forge.compat.CuriosCompat";
    private static final String HOOK = "io/github/stannummc/stannum/compat/NecklaceResult";
    private static final String GET_ITEM = "stannum$necklaceItem";
    private static final String ITEM = "Lnet/minecraft/world/item/Item;";
    private static final String STACK = "Lnet/minecraft/world/item/ItemStack;";
    private static final String REFERENCE = "(Ljava/util/concurrent/atomic/AtomicReference;";
    private static final String CURIOS = "top.theillusivec4.curios.api.";

    private NecklacePatcher() {}

    static boolean compatible(BytecodeProbe p) {
        return lookup(p.findClass(COMPAT), false)
                && optional(p.findClass("net.minecraftforge.common.util.LazyOptional"), false)
                && original(method(p.findClass(CURIOS + "CuriosApi"), "getCuriosInventory",
                "(Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraftforge/common/util/LazyOptional;"), "fc9bbe83974d4071941e0887")
                && original(method(p.findClass(CURIOS + "SlotResult"), "stack", "()" + STACK), "72b0b16ac077546b5c09f910")
                && p.hasMethod(CURIOS + "type.capability.ICuriosItemHandler", "findFirstCurio", "(" + ITEM + ")Ljava/util/Optional;");
    }

    static boolean optional(ClassNode node, boolean apply) {
        String marker = HOOK + "$Synchronous";
        if (!original(method(node, "ifPresent", "(Lnet/minecraftforge/common/util/NonNullConsumer;)V"), "a509cbe96540e19a958f4585")
                || node.methods.stream().anyMatch(m -> m.name.equals("<init>") && (m.access & ACC_PRIVATE) == 0)
                || node.interfaces.contains(marker)) return false;
        if (apply) node.interfaces.add(marker);
        return true;
    }

    static boolean lookup(ClassNode node, boolean apply) {
        var get = method(node, "getNecklace", "(Lnet/minecraft/world/entity/player/Player;)" + STACK);
        var search = method(node, "lambda$getNecklace$1", REFERENCE + "Ltop/theillusivec4/curios/api/type/capability/ICuriosItemHandler;)V");
        if (!original(get, "235c46fe9a86d8a1ef728ecf") || !original(search, "b1a5b19233c7c2fdce7ce3c0")
                || !original(method(node, "lambda$getNecklace$0", REFERENCE + "Ltop/theillusivec4/curios/api/SlotResult;)V"),
                "331eb5fd3392aba98431ddf7") || method(node, GET_ITEM, "()" + ITEM) != null) return false;
        if (!apply) return true;
        // A non-capturing Supplier keeps the optional registry access inside its original class.
        var item = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, GET_ITEM, "()" + ITEM, null, null);
        var find = of(search).code();
        for (int i = 1; i <= 3; i++) item.instructions.add(find[i].clone(null));
        item.visitInsn(ARETURN);
        item.visitMaxs(1, 0);
        node.methods.add(item);

        var code = of(get).code();
        var fast = new MethodNode();
        var normal = new Label();
        fast.visitFieldInsn(GETSTATIC, HOOK, "VERIFIED", "Z");
        fast.visitJumpInsn(IFEQ, normal);
        fast.visitTypeInsn(NEW, HOOK);
        fast.visitInsn(DUP);
        fast.instructions.add(code[2].clone(null));
        fast.visitInvokeDynamicInsn("get", "()Ljava/util/function/Supplier;", LAMBDA_METAFACTORY,
                Type.getMethodType("()Ljava/lang/Object;"), new Handle(H_INVOKESTATIC, node.name, GET_ITEM, item.desc, false),
                Type.getMethodType(item.desc));
        fast.visitMethodInsn(INVOKESPECIAL, HOOK, "<init>", "(" + STACK + "Ljava/util/function/Supplier;)V", false);
        for (int i : new int[]{4, 5, 6, 7, 9, 10}) fast.instructions.add(code[i].clone(null));
        fast.visitFieldInsn(GETFIELD, HOOK, "stack", STACK);
        fast.visitInsn(ARETURN);
        fast.visitLabel(normal);
        get.instructions.insert(fast.instructions);
        get.maxStack = Math.max(4, get.maxStack);
        return true;
    }
}
