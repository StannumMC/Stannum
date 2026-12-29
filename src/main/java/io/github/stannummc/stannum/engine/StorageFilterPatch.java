package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageFilterPatch {
    private StorageFilterPatch() {}

    private static final String BASE = "com/lothrazar/storagenetwork/";
    private static final String FORGE = BASE + "capability/handler/";
    private static final String NEO = BASE + "api/capabilities/";
    static final String FORGE_FILTER = (FORGE + "FilterItemStackHandler").replace('/', '.');
    static final String NEO_FILTER = (NEO + "FilterItemStackHandler").replace('/', '.');
    private static final String STACK = "net/minecraft/world/item/ItemStack";
    private static final String TEST = "(L" + STACK + ";)Z";
    private static final String LIST = "()Ljava/util/List;";
    private static final String FACTORY = "(L" + STACK + ";ZZ)V";

    private static String matcher(boolean neo) {
        return neo ? NEO + "ItemStackMatcherDefault" : FORGE + "ItemStackMatcher";
    }

    static boolean supported(BytecodeProbe probe, String owner) {
        boolean neo = owner.equals(NEO_FILTER);
        var matcher = probe.findClass(matcher(neo).replace('/', '.'));
        return original(method(matcher, "<init>", FACTORY),
                        neo ? "05145c60f4639953ff3ad02b" : "21ab717cdc2d92e547416f6f")
                && original(method(matcher, "getStack", "()L" + STACK + ";"),
                        neo ? "0776c639643ba4fc0d71b726" : "e42e49142b83af0456abe507")
                && original(method(matcher, "match", TEST),
                        neo ? "f50fd2feb542f4b2ec836362" : "b88fed3e8890c89d61c07c76")
                && original(method(probe.findClass("com.lothrazar.library.cap.ItemStackHandlerEx"), "getStacks", LIST),
                        "74f7eecb74b1e4dc3a06a58d")
                && MATCHERS.matches(probe, owner);
    }

    static final Edit MATCHERS = (target, apply) -> {
        boolean neo = target.name.equals(NEO_FILTER.replace('.', '/'));
        String api = neo ? NEO + "ItemStackMatcher" : BASE + "api/IItemStackMatcher";
        String predicate = "(L" + STACK + ";L" + api + ";)Z";
        var exact = method(target, "exactStackAlreadyInList", TEST);
        var filtered = method(target, "isStackFiltered", TEST);
        var count = method(target, "getStackCount", "(L" + STACK + ";)I");
        if (!"com/lothrazar/library/cap/ItemStackHandlerEx".equals(target.superName)
                || method(target, "getStacks", LIST) != null
                || !original(method(target, "getStackMatchers", LIST),
                        neo ? "2fae73e23b95c78e75a1b610" : "c93d9d29bebad2ca6263e3fa")
                || !original(method(target, "lambda$getStackMatchers$0", "(L" + STACK + ";)L" + matcher(neo) + ";"),
                        neo ? "b5c8255860350782be9e6c82" : "b993381471146ebb7d55e66b")
                || !original(method(target, "lambda$isStackFiltered$2", predicate),
                        neo ? "52dec45ec899f287891e1345" : "5e8633093aeec61d52f359e7")
                || !original(method(target, "lambda$isStackFiltered$3", predicate),
                        neo ? "0322cc64d2ad582307f6b158" : "6863462c232920dbc7cd8421")
                || !original(method(target, "lambda$exactStackAlreadyInList$1", predicate),
                        neo ? "dc51a9df620d94f71bb4d6b6" : "e90840c5f4a098755b118358")
                || !original(exact, neo ? "52b637e560db6d1498320635" : "6be6cd2c0f396ca36797eebd")
                || !original(filtered, neo ? "e264e87cae20fc01f7311f23" : "ddc6291a10e9cc6706ae18ec")
                || !original(count, neo ? "f7207425604399cf4c57dabc" : "f3f09105e9e990ea576e9911")) return false;
        if (apply) {
            addLoop(target.name, matcher(neo), exact, false, false);
            addLoop(target.name, matcher(neo), filtered, true, false);
            addLoop(target.name, matcher(neo), count, false, true);
        }
        return true;
    };

    // Read the mode before getStacks(), tags and nbt after it. A match callback may replace
    // any slot or either flag, so never reread them during this walk.
    private static void addLoop(String owner, String matcher, MethodNode method, boolean filtered, boolean count) {
        var code = BytecodeInstructions.of(method).code();
        var fallback = new LabelNode();
        var next = new LabelNode();
        var end = new LabelNode();
        var path = new MethodNode();
        var slow = fallback.getLabel();
        path.visitVarInsn(ALOAD, 0);
        path.visitMethodInsn(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false);
        path.visitLdcInsn(Type.getObjectType(owner));
        path.visitJumpInsn(IF_ACMPNE, slow);
        if (filtered) loadFlag(path, owner, "isAllowList", 2);
        path.visitVarInsn(ALOAD, 0);
        path.visitMethodInsn(INVOKEVIRTUAL, owner, "getStacks", LIST, false);
        path.visitMethodInsn(INVOKEINTERFACE, "java/util/List", "iterator", "()Ljava/util/Iterator;", true);
        path.visitVarInsn(ASTORE, 3);
        if (!count) {
            loadFlag(path, owner, "tags", 4);
            loadFlag(path, owner, "nbt", 5);
        }
        path.visitLabel(next.getLabel());
        path.visitVarInsn(ALOAD, 3);
        path.visitMethodInsn(INVOKEINTERFACE, "java/util/Iterator", "hasNext", "()Z", true);
        path.visitJumpInsn(IFEQ, end.getLabel());
        path.visitVarInsn(ALOAD, 3);
        path.visitMethodInsn(INVOKEINTERFACE, "java/util/Iterator", "next", "()Ljava/lang/Object;", true);
        path.visitTypeInsn(CHECKCAST, STACK);
        path.visitVarInsn(ASTORE, 6);
        if (count) {
            path.visitVarInsn(ALOAD, 1);
            path.visitVarInsn(ALOAD, 6);
            code[16].accept(path); // Forge canItemStacksStack or Neo isSameItemSameComponents
            path.visitJumpInsn(IFEQ, next.getLabel());
            path.visitVarInsn(ALOAD, 6);
            code[21].accept(path);
        } else {
            path.visitTypeInsn(NEW, matcher);
            path.visitInsn(DUP);
            path.visitVarInsn(ALOAD, 6);
            path.visitVarInsn(ILOAD, 4);
            path.visitVarInsn(ILOAD, 5);
            path.visitMethodInsn(INVOKESPECIAL, matcher, "<init>", FACTORY, false);
            path.visitVarInsn(ALOAD, 1);
            path.visitMethodInsn(INVOKEVIRTUAL, matcher, "match", TEST, false);
            path.visitJumpInsn(IFEQ, next.getLabel());
            path.visitInsn(ICONST_1);
            if (filtered) {
                path.visitVarInsn(ILOAD, 2);
                path.visitInsn(IXOR);
            }
        }
        path.visitInsn(IRETURN);
        path.visitLabel(end.getLabel());
        if (filtered) path.visitVarInsn(ILOAD, 2);
        else path.visitInsn(ICONST_0);
        path.visitInsn(IRETURN);
        path.visitLabel(slow);
        method.instructions.insert(path.instructions);
        method.maxLocals = Math.max(7, method.maxLocals);
        method.maxStack = Math.max(5, method.maxStack);
    }

    private static void loadFlag(MethodNode path, String owner, String flag, int slot) {
        path.visitVarInsn(ALOAD, 0);
        path.visitFieldInsn(GETFIELD, owner, flag, "Z");
        path.visitVarInsn(ISTORE, slot);
    }
}
