package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageRoutePatch {
    private StorageRoutePatch() {}

    private static final String ROUTER = "mekanism/common/content/transporter/TransporterPathfinder";
    private static final String DEST = ROUTER + "$Destination";
    private static final String ARGS = "(Lmekanism/common/content/network/transmitter/LogisticalTransporterBase;"
            + "Lmekanism/common/content/transporter/TransporterStack;Lmekanism/common/lib/inventory/TransitRequest;";
    private static final String PARAMS = ARGS + "ILjava/util/Map;)";
    private static final String PATHS = PARAMS + "Ljava/util/List;";
    private static final String CHECK = "stannum$nativePaths";

    static MixinModule module() {
        return MixinModule.forMod("mekanism_routes", "mekanism", "Mekanism Transport", "mekanism")
                .anchors(ROUTER.replace('/', '.'))
                .optInServerPatch("OrdinaryTransportMixin", "stannum.ordinaryTransport", p -> {
                    var dest = p.findClass(DEST.replace('/', '.'));
                    return dest != null && ROUTER.equals(dest.nestHostClass)
                            && original(method(dest, "compareTo", "(L" + DEST + ";)I"),
                                    dest.version >= V21 ? "93ff75c87d9fc5d611d61b3a" : "ad1220b02c162d20c53913d5")
                            && original(method(dest, "compareTo", "(Ljava/lang/Object;)I"), "8c9e83d3cd4c83bf79ce62b1")
                            && ROUTES.matches(p, ROUTER.replace('/', '.'));
                }, n -> ROUTES.edit(n, true)).build();
    }

    static final Edit ROUTES = (target, apply) -> {
        boolean neo = target.version >= V21;
        var paths = method(target, "getPaths", PATHS);
        var ordinary = method(target, "getNewBasePath", PARAMS + "L" + DEST + ";");
        var rr = method(target, "getNewRRPath", ARGS + (neo
                ? "Lmekanism/common/lib/inventory/IAdvancedTransportEjector;"
                : "Lmekanism/common/tile/TileEntityLogisticalSorter;") + "I)L" + DEST + ";");
        String helper = "stannum$ordinaryPaths";
        if (target.nestMembers == null || !target.nestMembers.contains(DEST)
                || method(target, helper, PATHS) != null || method(target, CHECK, "(Ljava/util/List;)Z") != null
                || !original(paths, neo ? "ee9f2026fb43fe20d224fbc5" : "62e5de6f7533438c0c926822")
                || !original(ordinary, neo ? "df82b88b89efa373ca13f1bb" : "ea9409510890b3cb924bca3d")
                || !original(rr, neo ? "710c41a972bad4d3ef701e06" : "aa970fb98dc3d862a12e43d4")) return false;
        if (apply) {
            // The ordinary caller reads only index zero. Never change the shared round-robin
            // collector. Build paths once and decide only after all network callbacks finish.
            var copy = new MethodNode(ACC_STATIC | ACC_PRIVATE | ACC_SYNTHETIC, helper, PATHS, null, null);
            paths.accept(copy);
            var sort = BytecodeInstructions.of(copy).code()[neo ? 50 : 49];
            var fallback = new LabelNode();
            var done = new LabelNode();
            var select = new InsnList();
            select.add(new InsnNode(DUP));
            select.add(new MethodInsnNode(INVOKESTATIC, ROUTER, CHECK, "(Ljava/util/List;)Z", false));
            select.add(new JumpInsnNode(IFEQ, fallback));
            select.add(new InsnNode(DUP));
            select.add(new InsnNode(ICONST_0));
            select.add(new VarInsnNode(ALOAD, 8));
            select.add(new MethodInsnNode(INVOKESTATIC, "java/util/Collections", "min",
                    "(Ljava/util/Collection;)Ljava/lang/Object;", false));
            select.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/List", "set", "(ILjava/lang/Object;)Ljava/lang/Object;", true));
            select.add(new InsnNode(POP2));
            select.add(new JumpInsnNode(GOTO, done));
            select.add(fallback);
            copy.instructions.insertBefore(sort, select);
            copy.instructions.insert(sort, done);
            copy.maxStack = Math.max(4, copy.maxStack);
            target.methods.add(nativePaths(neo));
            target.methods.add(copy);
            ((MethodInsnNode) BytecodeInstructions.of(ordinary).code()[5]).name = helper;
        }
        return true;
    };

    private static MethodNode nativePaths(boolean neo) {
        var m = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, CHECK, "(Ljava/util/List;)Z", null, null);
        var slow = new Label();
        var again = new Label();
        var finished = new Label();
        m.visitVarInsn(ALOAD, 0);
        m.visitMethodInsn(INVOKEINTERFACE, "java/util/List", "size", "()I", true);
        m.visitVarInsn(ISTORE, 1);
        m.visitVarInsn(ILOAD, 1);
        m.visitJumpInsn(IFEQ, slow);
        m.visitLabel(again);
        m.visitIincInsn(1, -1);
        m.visitVarInsn(ALOAD, 0);
        m.visitVarInsn(ILOAD, 1);
        m.visitMethodInsn(INVOKEINTERFACE, "java/util/List", "get", "(I)Ljava/lang/Object;", true);
        m.visitVarInsn(ASTORE, 2);
        m.visitVarInsn(ALOAD, 2);
        m.visitJumpInsn(IFNULL, slow);
        m.visitVarInsn(ALOAD, 2);
        m.visitMethodInsn(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false);
        m.visitLdcInsn(Type.getObjectType(DEST));
        m.visitJumpInsn(IF_ACMPNE, slow);
        m.visitVarInsn(ALOAD, 2);
        m.visitTypeInsn(CHECKCAST, DEST);
        m.visitFieldInsn(GETFIELD, DEST, "score", "D");
        m.visitMethodInsn(INVOKESTATIC, "java/lang/Double", "isFinite", "(D)Z", false);
        m.visitJumpInsn(IFEQ, slow);
        m.visitVarInsn(ALOAD, 2);
        m.visitTypeInsn(CHECKCAST, DEST);
        m.visitFieldInsn(GETFIELD, DEST, "path", neo ? "Lit/unimi/dsi/fastutil/longs/LongList;" : "Ljava/util/List;");
        m.visitVarInsn(ASTORE, 3);
        m.visitVarInsn(ALOAD, 3);
        m.visitJumpInsn(IFNULL, slow);
        m.visitVarInsn(ALOAD, 3);
        m.visitMethodInsn(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false);
        m.visitLdcInsn(Type.getObjectType(neo ? "it/unimi/dsi/fastutil/longs/LongArrayList" : "java/util/ArrayList"));
        m.visitJumpInsn(IF_ACMPNE, slow);
        m.visitVarInsn(ILOAD, 1);
        m.visitJumpInsn(IFEQ, finished);
        m.visitJumpInsn(GOTO, again);
        m.visitLabel(finished);
        m.visitInsn(ICONST_1);
        m.visitInsn(IRETURN);
        m.visitLabel(slow);
        m.visitInsn(ICONST_0);
        m.visitInsn(IRETURN);
        m.visitMaxs(2, 4);
        return m;
    }
}
