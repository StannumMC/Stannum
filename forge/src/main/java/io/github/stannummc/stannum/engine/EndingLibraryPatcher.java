package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

/** Ending Library 2.1.10, 2.2.2 and 2.2.3. Leave the capability lookup eager, including AutoCap. */
final class EndingLibraryPatcher {
    static final String PROXY = "com.mega.endinglib.proxy.CommonProxy";
    static final String COLOR = "com.mega.endinglib.api.client.text.TextColorUtils";
    static final String RENDERER = "icyllis.modernui.mc.text.ModernTextRenderer";
    private static final String OWNER = "com.mega.endinglib.mixin.compat.modernui.ModernTextRendererMixin";
    private static final String CAP = "com/mega/endinglib/common/capability/EndingLibrary";
    private static final String ID = "net/minecraft/resources/ResourceLocation";
    private static final String STRING = "()Ljava/lang/String;";
    private static final String LAZY = "Lnet/minecraftforge/common/util/LazyOptional;";
    private static final String PLAYER = "(Lnet/minecraft/world/entity/player/Player;)";
    private static final String ENTITY = "(Lnet/minecraft/world/entity/Entity;)";
    private static final String TEXT = "Lnet/minecraft/util/FormattedCharSequence;";
    private static final String MAP = "Lit/unimi/dsi/fastutil/ints/Int2CharOpenHashMap;";
    private static final String COLORS = "(" + TEXT + ")" + MAP;
    private static final String DRAW = "(" + TEXT + "FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;"
            + "Lnet/minecraft/client/gui/Font$DisplayMode;II)F";

    private EndingLibraryPatcher() {}

    static boolean compatible(BytecodeProbe probe, boolean player) {
        if (!keys(probe.findClass(PROXY), player, false)) return false;
        var id = probe.findClass(ID);
        var manager = probe.findClass("com.mega.endinglib.api.capability.ELCapabilityManager");
        var lookup = method(manager, "getCapability", "(Ljava/lang/String;)Lnet/minecraftforge/common/capabilities/Capability;");
        var init = method(manager, "<clinit>", "()V");
        return original(method(id, "m_135827_", STRING), "4666bd39ae20db6009899dbb")
                && original(method(id, "m_135815_", STRING), "608ef8594a106213013e06c4")
                && original(method(id, "toString", STRING), "8cc845f0ba51e1b480625be2")
                && (original(lookup, "ca6294997362730827aae7fb") && original(init, "4653c317ea588f92e413849d")
                || original(lookup, "8b137fd78ed5a84601098466") && original(init, "17cc22e97406ff2266bf966a"));
    }

    static boolean keys(ClassNode node, boolean player, boolean apply) {
        var optional = method(node, player ? "getCameraCapOptional" : "getEntityCapOptional",
                (player ? PLAYER : ENTITY) + LAZY);
        var direct = method(node, "getCameraCap", PLAYER + "L" + CAP + "PlayerCapability;");
        if (!optionalLookup(optional, player)
                || player && !original(direct, "b85d70c88cf5e37a3c7c1e2f")) return false;
        if (apply) {
            insertGuard(optional, player ? "endinglib_player_cap" : "endinglib_cap");
            if (player) insertGuard(direct, "endinglib_player_cap");
        }
        return true;
    }

    // The BEFORE processor may replace only the final virtual call. Normalize a copy, never the live method.
    private static boolean optionalLookup(MethodNode m, boolean player) {
        String expected = player ? "07b40745aebebbcdda6c37aa" : "7825e28693817384a2b3d63c";
        if (original(m, expected)) return true;
        if (m == null) return false;
        var copy = new MethodNode(m.access, m.name, m.desc, null, null);
        m.accept(copy);
        var code = of(copy).code();
        if (code.length != 10 || !(code[7] instanceof LdcInsnNode key)
                || !Type.getObjectType(CAP + (player ? "Player" : "Entity") + "Capability").equals(key.cst)
                || !member(INVOKESTATIC, "com/mega/endinglib/util/asm/EventUtil", "fastEntityGetCapability",
                "(Lnet/minecraft/world/entity/Entity;Lnet/minecraftforge/common/capabilities/Capability;Ljava/lang/Class;)"
                        + LAZY).test(code[8])) return false;
        copy.instructions.remove(key);
        copy.instructions.set(code[8], new MethodInsnNode(INVOKEVIRTUAL,
                player ? "net/minecraft/world/entity/player/Player" : "net/minecraft/world/entity/Entity",
                "getCapability", "(Lnet/minecraftforge/common/capabilities/Capability;)" + LAZY, false));
        return original(copy, expected);
    }

    private static void insertGuard(MethodNode m, String path) {
        var invoke = of(m).code()[3];
        var fast = new MethodNode();
        Label slow = new Label(), done = new Label();
        fast.visitInsn(DUP);
        fast.visitJumpInsn(IFNULL, slow);
        fast.visitInsn(DUP);
        fast.visitMethodInsn(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false);
        fast.visitLdcInsn(Type.getObjectType(ID));
        fast.visitJumpInsn(IF_ACMPNE, slow);
        for (int i = 0; i < 2; i++) {
            fast.visitInsn(DUP);
            fast.visitMethodInsn(INVOKEVIRTUAL, ID, i == 0 ? "m_135827_" : "m_135815_", STRING, false);
            fast.visitLdcInsn(i == 0 ? "ending_library" : path);
            fast.visitInsn(SWAP);
            fast.visitMethodInsn(INVOKEVIRTUAL, "java/lang/String", "equals", "(Ljava/lang/Object;)Z", false);
            fast.visitJumpInsn(IFEQ, slow);
        }
        fast.visitInsn(POP);
        fast.visitLdcInsn("ending_library:" + path);
        fast.visitJumpInsn(GOTO, done);
        fast.visitLabel(slow);
        fast.instructions.add(invoke.clone(null));
        fast.visitLabel(done);
        m.instructions.insertBefore(invoke, fast.instructions);
        m.instructions.remove(invoke);
        m.maxStack = Math.max(m.maxStack, 5);
    }

    static boolean textCompatible(BytecodeProbe probe) {
        return original(method(probe.findClass(RENDERER), "drawText", DRAW), "364880db7f7edc20a552d916")
                && original(method(probe.findClass(OWNER), "endingLibrary$isMod", COLORS), "c37616ee3e7d83f1db89e2f1")
                && colors(probe.findClass(COLOR), false);
    }

    static boolean colors(ClassNode node, boolean apply) {
        var m = method(node, "lambda$getColorChars$2", "(" + MAP + "ILnet/minecraft/network/chat/Style;I)Z");
        var callback = method(node, "lambda$getColorChars$1", "(" + MAP + "ILnet/minecraft/network/chat/TextColor;)V");
        if (!original(method(node, "getColorChars", COLORS), "00e27daf6e8a3a4c886e9b72")
                || !original(m, "114ce5ca563ffa03e097282a") || !original(callback, "8d774fec5d7e6445046c5248")) return false;
        if (!apply) return true;
        // Keep Style.getColor, the original code conversion callback and its exception order.
        var code = of(m).code();
        var done = new LabelNode();
        var test = new InsnList();
        int color = m.maxLocals++;
        test.add(new VarInsnNode(ASTORE, color));
        test.add(new VarInsnNode(ALOAD, color));
        test.add(new JumpInsnNode(IFNULL, done));
        test.add(new VarInsnNode(ALOAD, 0));
        test.add(new VarInsnNode(ILOAD, 1));
        test.add(new VarInsnNode(ALOAD, color));
        test.add(new MethodInsnNode(INVOKESTATIC, node.name, callback.name, callback.desc, false));
        test.add(done);
        m.instructions.insertBefore(code[2], test);
        for (int i = 2; i <= 6; i++) m.instructions.remove(code[i]);
        return true;
    }

    static boolean entriesCompatible(BytecodeProbe probe) {
        var entries = probe.findClass("it.unimi.dsi.fastutil.ints.Int2CharOpenHashMap$MapEntrySet");
        String it = "()Lit/unimi/dsi/fastutil/objects/ObjectIterator;";
        return textCompatible(probe) && original(method(entries, "iterator", it), "3fa1468a76f85975faa6c343")
                && original(method(entries, "fastIterator", it), "9771c62ba92e0adfcbe55674");
    }

    static boolean entries(ClassNode node) {
        return filter(node, false);
    }

    static boolean filter(ClassNode node, boolean lazyResult) {
        var filter = method(node, "endingLibrary$isMod", COLORS);
        if (filter == null || !OWNER.equals(mergedOwner(filter))) return false;
        // Mixin may apply the two units in either order. Accept only the original method
        // or its exact form after the other transformation, never our own output.
        String sibling = lazyResult ? "235e1f2aa3cf660c59ec7de4" : "9ec7df0c878c1da0baad1694";
        if (!original(filter, "c37616ee3e7d83f1db89e2f1", sibling)) return false;
        int head = 0, draw = 0;
        for (var m : node.methods) {
            if (!OWNER.equals(mergedOwner(m)) || !m.desc.contains("Lcom/llamalad7/mixinextras/sugar/ref/LocalRef;")) continue;
            if (m.name.endsWith("$drawTextHead") && uniqueCall(m, -1, node.name, filter.name, COLORS) != null) head++;
            if (m.name.endsWith("$drawText0")) draw++;
        }
        if (head != 1 || draw != 1) return false;
        if (lazyResult) return lazyResult(node, filter);
        // An entry is consumed fully within one iteration, before the next index is requested.
        var iterator = uniqueCall(filter, INVOKEINTERFACE, "it/unimi/dsi/fastutil/ints/Int2CharMap$FastEntrySet",
                "iterator", "()Lit/unimi/dsi/fastutil/objects/ObjectIterator;");
        if (iterator == null) return false;
        iterator.name = "fastIterator";
        return true;
    }

    private static boolean lazyResult(ClassNode node, MethodNode filter) {
        String ready = "stannum$colorMapReady";
        if (node.fields.stream().anyMatch(f -> ready.equals(f.name))) return false;
        var code = of(filter).code();
        node.fields.add(new FieldNode(ACC_PRIVATE | ACC_STATIC | ACC_VOLATILE | ACC_SYNTHETIC, ready, "Z", null, null));
        var start = new MethodNode();
        Label initial = new Label(), prepared = new Label();
        start.visitFieldInsn(GETSTATIC, node.name, ready, "Z");
        start.visitJumpInsn(IFEQ, initial);
        start.visitInsn(ACONST_NULL);
        start.visitJumpInsn(GOTO, prepared);
        start.visitLabel(initial);
        for (int i = 0; i < 3; i++) start.instructions.add(code[i].clone(null));
        start.visitLabel(prepared);
        filter.instructions.insertBefore(code[0], start.instructions);
        var first = new MethodNode();
        var allocated = new Label();
        first.visitVarInsn(ALOAD, 1);
        first.visitJumpInsn(IFNONNULL, allocated);
        for (int i = 0; i < 4; i++) first.instructions.add(code[i].clone(null));
        first.visitLabel(allocated);
        filter.instructions.insertBefore(code[23], first.instructions);
        for (int i = 0; i < 3; i++) filter.instructions.remove(code[i]);
        var finish = new MethodNode();
        Label nonempty = new Label(), done = new Label();
        finish.visitVarInsn(ALOAD, 1);
        finish.visitJumpInsn(IFNONNULL, nonempty);
        String type = MAP.substring(1, MAP.length() - 1);
        finish.visitTypeInsn(NEW, type);
        finish.visitInsn(DUP);
        finish.visitInsn(ICONST_0);
        finish.visitMethodInsn(INVOKESPECIAL, type, "<init>", "(I)V", false);
        finish.visitInsn(ARETURN);
        finish.visitLabel(nonempty);
        finish.visitFieldInsn(GETSTATIC, node.name, ready, "Z");
        finish.visitJumpInsn(IFNE, done);
        finish.visitInsn(ICONST_1);
        finish.visitFieldInsn(PUTSTATIC, node.name, ready, "Z");
        finish.visitLabel(done);
        filter.instructions.insertBefore(code[30], finish.instructions);
        return true;
    }
}
