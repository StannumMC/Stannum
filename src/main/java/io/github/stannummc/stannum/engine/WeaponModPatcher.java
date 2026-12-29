package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class WeaponModPatcher {
    static final String WEAPON = "net.soulsweaponry.util.WeaponUtil";
    private static final String LIST = "net/minecraftforge/fml/loading/LoadingModList";
    private static final String CACHE = "io/github/stannummc/stannum/compat/CombatModPresence";

    private WeaponModPatcher() {}

    static boolean compatible(BytecodeProbe p) {
        if (!edit(p.findClass(WEAPON), false)) return false;
        var list = p.findClass(LIST);
        if (!original(method(list, "<init>", "(Ljava/util/List;Ljava/util/List;)V"), "5b07e37c4a6c35847e46bda3")
                || !original(method(list, "getModFileById",
                "(Ljava/lang/String;)Lnet/minecraftforge/fml/loading/moddiscovery/ModFileInfo;"), "a970248d8b80cfc52d1b25c4")
                || !original(method(p.findClass("net.minecraftforge.fml.loading.FMLLoader"), "getLoadingModList",
                "()L" + LIST + ";"), "c6e2dd4c2b87aa00674bfed9")) return false;
        return list.fields.stream().anyMatch(f -> f.name.equals("fileById") && f.desc.equals("Ljava/util/Map;")
                && (f.access & (ACC_PRIVATE | ACC_FINAL)) == (ACC_PRIVATE | ACC_FINAL));
    }

    static boolean edit(ClassNode node, boolean apply) {
        var m = method(node, "isModLoaded", "(Ljava/lang/String;)Z");
        if (!original(m, "85e4f95cd7ecb50333d67c5a")
                || !original(method(node, "isFightModLoaded", "()Z"), "6e206b889f3c5e323d0909df")) return false;
        if (!apply) return true;
        var code = of(m).code();
        var fast = new MethodNode();
        Label original = new Label(), miss = new Label(), absent = new Label(), publish = new Label();
        fast.visitInsn(DUP);
        fast.visitJumpInsn(IFNULL, original);
        fast.visitInsn(DUP);
        fast.visitMethodInsn(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false);
        fast.visitLdcInsn(Type.getObjectType(LIST));
        fast.visitJumpInsn(IF_ACMPNE, original);
        fast.visitVarInsn(ASTORE, 1);
        fast.visitVarInsn(ALOAD, 1);
        fast.visitVarInsn(ALOAD, 0);
        fast.visitMethodInsn(INVOKESTATIC, CACHE, "lookup", "(Ljava/lang/Object;Ljava/lang/String;)I", false);
        fast.visitInsn(DUP);
        fast.visitJumpInsn(IFLT, miss);
        fast.visitInsn(IRETURN);
        fast.visitLabel(miss);
        fast.visitInsn(POP);
        fast.visitVarInsn(ALOAD, 1);
        fast.visitVarInsn(ALOAD, 0);
        fast.instructions.add(code[2].clone(null));
        fast.visitJumpInsn(IFNULL, absent);
        fast.visitInsn(ICONST_1);
        fast.visitJumpInsn(GOTO, publish);
        fast.visitLabel(absent);
        fast.visitInsn(ICONST_0);
        fast.visitLabel(publish);
        fast.visitVarInsn(ALOAD, 1);
        fast.visitVarInsn(ALOAD, 0);
        fast.visitMethodInsn(INVOKESTATIC, CACHE, "publish", "(ZLjava/lang/Object;Ljava/lang/String;)Z", false);
        fast.visitInsn(IRETURN);
        fast.visitLabel(original);
        m.instructions.insert(code[0], fast.instructions);
        m.maxLocals = Math.max(2, m.maxLocals);
        m.maxStack = Math.max(3, m.maxStack);
        return true;
    }
}
