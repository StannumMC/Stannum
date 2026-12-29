package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageCellPatches {
    private StorageCellPatches() {}

    private static final String CHAIN = "gripe/_90/megacells/misc/CompressionChain";
    private static final String VARIANT = "gripe/_90/megacells/misc/CompressionService$Variant";
    private static final String KEY = "Lappeng/api/stacks/AEItemKey;";
    private static final String BIG = "Ljava/math/BigInteger;";
    private static final String NAME = CHAIN.replace('/', '.');

    static MixinModule module() {
        return MixinModule.forMod("megacells", "megacells", "MEGA Cells", "megacells")
                .anchors(NAME)
                .serverPatch("CompressionSnapshotMixin", "stannum.compressionSnapshot",
                        p -> supported(p) && SNAPSHOT.matches(p, NAME), n -> SNAPSHOT.edit(n, true))
                .serverPatch("CompressionLookupMixin", "stannum.compressionLookup",
                        p -> supported(p) && LOOKUP.matches(p, NAME), n -> LOOKUP.edit(n, true))
                .build();
    }

    private static boolean supported(BytecodeProbe p) {
        var v = p.findClass(VARIANT.replace('/', '.'));
        return p.hasMethod("appeng.api.stacks.AEItemKey", "equals", "(Ljava/lang/Object;)Z")
                && v != null && (v.access & ACC_RECORD) != 0
                && original(method(v, "<init>", "(" + KEY + "B)V"), "939a229850a937c4595b997c")
                && original(method(v, "item", "()" + KEY), "63fc782a2ae1a268a996fb69")
                && original(method(v, "factor", "()B"), "dd76fee1401703d14861090b")
                && original(method(p.findClass("gripe._90.megacells.item.cell.BulkCellInventory"),
                        "getAvailableStacks", "(Lappeng/api/stacks/KeyCounter;)V"), "ce6cae38b2597ed44c095791");
    }

    private static boolean plainList(ClassNode n) {
        return "it/unimi/dsi/fastutil/objects/ObjectArrayList".equals(n.superName)
                && method(n, "size", "()I") == null && method(n, "get", "(I)Ljava/lang/Object;") == null
                && method(n, "stream", "()Ljava/util/stream/Stream;") == null;
    }

    static final Edit SNAPSHOT = (target, apply) -> {
        var swap = method(target, "lastMultiplierSwapped", "()L" + CHAIN + ";");
        if (!plainList(target) || !original(swap, "b95687cbfd086e995f0ca667")
                || !original(method(target, "<init>", "()V"), "7079e0bce9623026ef1e9221")
                || !original(method(target, "add", "(" + KEY + "B)V"), "5197fc171c4a0fe91e17acec")) return false;
        if (apply) {
            // Each add still constructs a fresh Variant, including the last item (identity matters).
            var path = new MethodNode();
            var fallback = new Label();
            path.visitVarInsn(ALOAD, 0);
            path.visitLdcInsn(Type.getObjectType(CHAIN));
            path.visitLdcInsn(Type.getObjectType(VARIANT));
            path.visitMethodInsn(INVOKESTATIC, "io/github/stannummc/stannum/compat/storage/CellChain",
                    "nativeVariants", "(Ljava/util/List;Ljava/lang/Class;Ljava/lang/Class;)Z", false);
            path.visitJumpInsn(IFEQ, fallback);
            path.visitTypeInsn(NEW, CHAIN);
            path.visitInsn(DUP);
            path.visitMethodInsn(INVOKESPECIAL, CHAIN, "<init>", "()V", false);
            path.visitVarInsn(ASTORE, 1);
            path.visitVarInsn(ALOAD, 0);
            path.visitMethodInsn(INVOKEVIRTUAL, CHAIN, "size", "()I", false);
            path.visitVarInsn(ISTORE, 2);
            path.visitInsn(ICONST_0);
            path.visitVarInsn(ISTORE, 3);
            var again = new Label();
            var end = new Label();
            path.visitLabel(again);
            path.visitVarInsn(ILOAD, 3);
            path.visitVarInsn(ILOAD, 2);
            path.visitJumpInsn(IF_ICMPGE, end);
            path.visitVarInsn(ALOAD, 1);
            path.visitVarInsn(ALOAD, 0);
            path.visitVarInsn(ILOAD, 3);
            loadVariant(path);
            path.visitMethodInsn(INVOKEVIRTUAL, VARIANT, "item", "()" + KEY, false);
            path.visitIincInsn(3, 1);
            path.visitVarInsn(ALOAD, 0);
            path.visitVarInsn(ILOAD, 3);
            path.visitVarInsn(ILOAD, 2);
            path.visitInsn(IREM);
            loadVariant(path);
            path.visitMethodInsn(INVOKEVIRTUAL, VARIANT, "factor", "()B", false);
            path.visitMethodInsn(INVOKEVIRTUAL, CHAIN, "add", "(" + KEY + "B)V", false);
            path.visitJumpInsn(GOTO, again);
            path.visitLabel(end);
            path.visitVarInsn(ALOAD, 1);
            path.visitInsn(ARETURN);
            path.visitLabel(fallback);
            swap.instructions.insert(path.instructions);
            swap.maxStack = Math.max(5, swap.maxStack);
        }
        return true;
    };

    private static void loadVariant(MethodNode path) {
        path.visitMethodInsn(INVOKEVIRTUAL, CHAIN, "get", "(I)Ljava/lang/Object;", false);
        path.visitTypeInsn(CHECKCAST, VARIANT);
    }

    static final Edit LOOKUP = (target, apply) -> {
        var contains = method(target, "containsVariant", "(" + KEY + ")Z");
        var factor = method(target, "unitFactor", "(" + KEY + ")" + BIG);
        var predicate = "(" + KEY + "L" + VARIANT + ";)Z";
        if (!plainList(target) || !original(contains, "c3c31ddbd01b24d499d03680")
                || !original(factor, "426a6d0133e22c836255e82e")
                || !original(method(target, "lambda$containsVariant$0", predicate), "fcaf90dd07af86835111742d")
                || !original(method(target, "lambda$unitFactor$1", predicate), "85138822bea5c020af251a63")
                || !original(method(target, "lambda$unitFactor$3", "(L" + VARIANT + ";)" + BIG),
                        "dacf0cf54970537b77e022a6")) return false;
        if (apply) {
            lookup(contains, false);
            lookup(factor, true);
        }
        return true;
    };

    private static void lookup(MethodNode method, boolean factor) {
        var path = new MethodNode();
        var fallback = new Label();
        var again = new Label();
        var missing = new Label();
        path.visitVarInsn(ALOAD, 0);
        path.visitMethodInsn(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false);
        path.visitLdcInsn(Type.getObjectType(CHAIN));
        path.visitJumpInsn(IF_ACMPNE, fallback);
        path.visitInsn(ICONST_0);
        path.visitVarInsn(ISTORE, 2);
        path.visitLabel(again);
        path.visitVarInsn(ILOAD, 2);
        path.visitVarInsn(ALOAD, 0);
        path.visitMethodInsn(INVOKEVIRTUAL, CHAIN, "size", "()I", false);
        path.visitJumpInsn(IF_ICMPGE, missing);
        path.visitVarInsn(ALOAD, 0);
        path.visitVarInsn(ILOAD, 2);
        loadVariant(path);
        path.visitVarInsn(ASTORE, 3);
        path.visitIincInsn(2, 1);
        path.visitVarInsn(ALOAD, 1);
        path.visitVarInsn(ALOAD, 3);
        path.visitMethodInsn(INVOKESTATIC, CHAIN, factor ? "lambda$unitFactor$1" : "lambda$containsVariant$0",
                "(" + KEY + "L" + VARIANT + ";)Z", false);
        path.visitJumpInsn(IFEQ, again);
        if (factor) {
            // Preserve the original indexOf and product, even if equal keys were repeated.
            path.visitVarInsn(ALOAD, 0);
            path.visitVarInsn(ALOAD, 3);
            path.visitMethodInsn(INVOKESPECIAL, CHAIN, "lambda$unitFactor$3", "(L" + VARIANT + ";)" + BIG, false);
            path.visitInsn(ARETURN);
            path.visitLabel(missing);
            path.visitFieldInsn(GETSTATIC, "java/math/BigInteger", "ONE", BIG);
            path.visitInsn(ARETURN);
        } else {
            path.visitInsn(ICONST_1);
            path.visitInsn(IRETURN);
            path.visitLabel(missing);
            path.visitInsn(ICONST_0);
            path.visitInsn(IRETURN);
        }
        path.visitLabel(fallback);
        method.instructions.insert(path.instructions);
        method.maxLocals = Math.max(4, method.maxLocals);
    }
}
