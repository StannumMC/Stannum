package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

final class RedundantCapabilityInitPatcher {
    static final String ITEM_ENERGY = "com.lothrazar.library.cap.item.EnergyCapabilityItemStack";
    static final String STORED_ENERGY = "com.lothrazar.library.cap.item.CapabilityProviderEnergyStack";
    private static final String STORAGE = "com/lothrazar/library/cap/CustomEnergyStorage";
    private static final String OPTIONAL = "net/minecraftforge/common/util/LazyOptional";
    private static final String OPTIONAL_DESC = "L" + OPTIONAL + ";";
    private static final String SUPPLIER = "Lnet/minecraftforge/common/util/NonNullSupplier;";
    private static final String ITEM_CTOR = "(Lnet/minecraft/world/item/ItemStack;I)V";
    private static final String STORED_CTOR = "(I)V";

    private RedundantCapabilityInitPatcher() {}

    static boolean matches(BytecodeProbe probe) {
        return probe.resolveMethod(ITEM_ENERGY, "<init>", ITEM_CTOR,
                        method -> matchesBody(ITEM_ENERGY.replace('.', '/'), method, true)) != null
                || probe.resolveMethod(STORED_ENERGY, "<init>", STORED_CTOR,
                        method -> matchesBody(STORED_ENERGY.replace('.', '/'), method, false)) != null;
    }

    static boolean patch(ClassNode target) {
        boolean item = ITEM_ENERGY.replace('.', '/').equals(target.name);
        if (!item && !STORED_ENERGY.replace('.', '/').equals(target.name)) return false;
        for (MethodNode method : target.methods) {
            if (!"<init>".equals(method.name) || !(item ? ITEM_CTOR : STORED_CTOR).equals(method.desc)
                    || !matchesBody(target.name, method, item)) continue;
            var code = BytecodeInstructions.of(method).code();
            FieldInsnNode field = (FieldInsnNode) code[6];
            if (target.fields.stream().noneMatch(f -> f.name.equals(field.name) && OPTIONAL_DESC.equals(f.desc)
                    && (f.access & (ACC_PRIVATE | ACC_STATIC | ACC_VOLATILE)) == ACC_PRIVATE)) return false;
            for (int i = 2; i <= 6; i++) method.instructions.remove(code[i]);
            return true;
        }
        return false;
    }

    private static boolean matchesBody(String owner, MethodNode method, boolean item) {
        if (!method.tryCatchBlocks.isEmpty()) return false;
        var body = BytecodeInstructions.of(method);
        var code = body.code();
        int second = item ? 13 : 14;
        var store = member(PUTFIELD, owner, item ? "energy" : "energyCap", OPTIONAL_DESC);
        var create = member(INVOKESTATIC, OPTIONAL, "of", "(" + SUPPLIER + ")" + OPTIONAL_DESC);
        var loadThis = variable(ALOAD, 0);
        Predicate<org.objectweb.asm.tree.AbstractInsnNode> supplier = node ->
                node instanceof InvokeDynamicInsnNode dynamic && "get".equals(dynamic.name)
                        && ("(L" + owner + ";)" + SUPPLIER).equals(dynamic.desc)
                        && "java/lang/invoke/LambdaMetafactory".equals(dynamic.bsm.getOwner())
                        && "metafactory".equals(dynamic.bsm.getName());
        return code.length == second + 6
                && body.matches(0, List.of(loadThis, member(INVOKESPECIAL, "java/lang/Object", "<init>", "()V"),
                        loadThis, loadThis, supplier, create, store))
                && (item ? body.matches(7, List.of(loadThis, variable(ILOAD, 2), member(PUTFIELD, owner, "max", "I"),
                        loadThis, variable(ALOAD, 1), member(PUTFIELD, owner, "stack", "Lnet/minecraft/world/item/ItemStack;")))
                        : body.matches(7, List.of(loadThis,
                                node -> node instanceof TypeInsnNode type && type.getOpcode() == NEW && STORAGE.equals(type.desc),
                                opcode(DUP), variable(ILOAD, 1), variable(ILOAD, 1),
                                member(INVOKESPECIAL, STORAGE, "<init>", "(II)V"),
                                member(PUTFIELD, owner, "energy", "L" + STORAGE + ";"))))
                && body.matches(second, List.of(loadThis, loadThis, supplier, create, store, opcode(RETURN)));
    }
}
