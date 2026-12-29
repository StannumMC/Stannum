package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.GameplayGuards.exact;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class ClientLookupPatcher {
    static final String ETF = "traben.entity_texture_features.features.ETFManager";
    private static final String RELICS = "it.hurts.sskirillss.relics.system.casts.";
    static final String CACHE = RELICS + "handlers.CacheHandler";
    static final String HUD = RELICS + "handlers.HUDRenderHandler";
    private static final String ABILITIES = RELICS.replace('.', '/') + "abilities/";
    private static final String LINKED = "Ljava/util/LinkedHashMap;";
    private static final String HELPER = "io/github/stannummc/stannum/compat/ClientLookup";
    private static final String VARIATORS = "it/unimi/dsi/fastutil/objects/Object2ObjectOpenHashMap";
    private static final String LOCATION = "Lnet/minecraft/resources/ResourceLocation;";

    private ClientLookupPatcher() {}

    static boolean hudCompatible(BytecodeProbe p) {
        var cache = p.findClass(CACHE);
        return hud(p.findClass(HUD), false) && standardReferences(cache);
    }

    private static boolean standardReferences(ClassNode cache) {
        return original(method(cache, "<clinit>", "()V"), "42e2253f242efbc82b948242")
                && cache.fields.stream().anyMatch(f -> f.name.equals("REFERENCES") && LINKED.equals(f.desc)
                && (f.access & (ACC_STATIC | ACC_FINAL)) == (ACC_STATIC | ACC_FINAL));
    }

    static boolean hud(ClassNode node, boolean apply) {
        var render = method(node, "render", "(Lnet/minecraft/client/gui/GuiGraphics;F)V");
        var draw = method(node, "drawAbility",
                "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/player/LocalPlayer;IFFF)V");
        if (!original(render, "f81ffe85ac8a69df7db04059") || !original(draw, "fa8561741209aaaf52071191")
                || !original(method(node, "getAbilityByIndex", "(I)L" + ABILITIES + "AbilityReference;"), "5d02d711bb13ebb281657f7f")
                || !original(method(node, "getCacheByIndex", "(I)L" + ABILITIES + "AbilityCache;"), "272a50cf7a04224ca2ed52e8")) return false;
        if (apply) {
            readPair(render, 246);
            readPair(draw, 3);
        }
        return true;
    }

    private static void readPair(MethodNode m, int index) {
        var code = of(m).code();
        var fast = new MethodNode();
        var original = new Label();
        var done = new Label();
        int entry = m.maxLocals++;
        fast.visitFieldInsn(GETSTATIC, CACHE.replace('.', '/'), "REFERENCES", LINKED);
        fast.instructions.add(code[index].clone(null));
        fast.visitMethodInsn(INVOKESTATIC, HELPER, "abilitySlot", "(" + LINKED + "I)Ljava/util/Map$Entry;", false);
        fast.visitVarInsn(ASTORE, entry);
        fast.visitVarInsn(ALOAD, entry);
        fast.visitJumpInsn(IFNULL, original);
        for (int i = 0; i < 2; i++) {
            fast.visitVarInsn(ALOAD, entry);
            fast.visitMethodInsn(INVOKEINTERFACE, "java/util/Map$Entry", i == 0 ? "getKey" : "getValue",
                    "()Ljava/lang/Object;", true);
            fast.visitTypeInsn(CHECKCAST, ABILITIES + (i == 0 ? "AbilityReference" : "AbilityCache"));
            fast.instructions.add(code[index + 2 + i * 3].clone(null));
        }
        fast.visitJumpInsn(GOTO, done);
        fast.visitLabel(original);
        for (int i = 0; i < 6; i++) fast.instructions.add(code[index + i].clone(null));
        fast.visitLabel(done);
        m.instructions.insertBefore(code[index], fast.instructions);
        for (int i = 0; i < 6; i++) m.instructions.remove(code[index + i]);
    }

    static boolean cacheCompatible(BytecodeProbe p) {
        return cache(p.findClass(CACHE), false) && original(method(p.findClass(ABILITIES + "AbilityCache"),
                "<init>", "()V"), "7bc03fed499ad36bed178ef8");
    }

    static boolean cache(ClassNode node, boolean apply) {
        var tick = method(node, "onPlayerTick", "(Lnet/minecraftforge/event/TickEvent$PlayerTickEvent;)V");
        if (!standardReferences(node) || !original(tick, "9a3425fd2926b108a3a2453d")) return false;
        if (!apply) return true;
        var code = of(tick).code();
        var fast = new MethodNode();
        Label original = new Label(), done = new Label();
        int map = tick.maxLocals++;
        fast.visitInsn(DUP);
        fast.visitVarInsn(ASTORE, map);
        exact(fast, map, "java/util/LinkedHashMap", original);
        fast.instructions.add(code[54].clone(null));
        fast.visitMethodInsn(INVOKESTATIC, HELPER, "ability", "(" + LINKED + "Ljava/lang/Object;)Ljava/lang/Object;", false);
        fast.visitInsn(DUP);
        fast.visitMethodInsn(INVOKESTATIC, HELPER, "missing", "(Ljava/lang/Object;)Z", false);
        fast.visitJumpInsn(IFEQ, done);
        fast.visitInsn(POP);
        for (int i = 55; i <= 57; i++) fast.instructions.add(code[i].clone(null));
        fast.visitJumpInsn(GOTO, done);
        fast.visitLabel(original);
        for (int i = 54; i <= 58; i++) fast.instructions.add(code[i].clone(null));
        fast.visitLabel(done);
        tick.instructions.insert(code[53], fast.instructions);
        for (int i = 54; i <= 58; i++) tick.instructions.remove(code[i]);
        return true;
    }

    static boolean etfCompatible(BytecodeProbe p) {
        if (!etf(p.findClass(ETF), false)) return false;
        var map = p.findClass(VARIATORS);
        var id = p.findClass("net.minecraft.resources.ResourceLocation");
        return original(method(map, "get", "(Ljava/lang/Object;)Ljava/lang/Object;"), "a06b9894131b77931c2b948f")
                && original(method(map, "containsKey", "(Ljava/lang/Object;)Z"), "ec46148f6704d080a8a728bd")
                && original(method(map, "getOrDefault", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"),
                "19d60ba720f0ff426561c40e") && original(method(id, "hashCode", "()I"), "f349b2b7c7a935dac176e669")
                && original(method(id, "equals", "(Ljava/lang/Object;)Z"), "68cea70479fe644c40965e32");
    }

    static boolean etf(ClassNode node, boolean apply) {
        var m = method(node, "getETFTextureVariant", "(" + LOCATION + "Ltraben/entity_texture_features/utils/ETFEntity;)"
                + "Ltraben/entity_texture_features/features/texture_handlers/ETFTexture;");
        if (!original(m, "6ad04ae6682c76b25653425b")) return false;
        if (!apply) return true;
        var code = of(m).code();
        var original = new LabelNode();
        var hit = new LabelNode();
        var miss = new LabelNode();
        var fast = new InsnList();
        fast.add(new InsnNode(DUP2));
        fast.add(new MethodInsnNode(INVOKESTATIC, HELPER, "standardVariators", "(Ljava/lang/Object;" + LOCATION + ")Z", false));
        fast.add(new JumpInsnNode(IFEQ, original));
        fast.add(new MethodInsnNode(INVOKESTATIC, HELPER, "variant", "(L" + VARIATORS + ";" + LOCATION + ")Ljava/lang/Object;", false));
        fast.add(new InsnNode(DUP));
        fast.add(new MethodInsnNode(INVOKESTATIC, HELPER, "missing", "(Ljava/lang/Object;)Z", false));
        fast.add(new JumpInsnNode(IFEQ, hit));
        fast.add(new InsnNode(POP));
        fast.add(new JumpInsnNode(GOTO, miss));
        fast.add(original);
        m.instructions.insertBefore(code[24], fast);
        m.instructions.insertBefore(code[26], miss); // keep original factory, logs and second read after a miss
        m.instructions.insertBefore(code[61], hit);
        m.maxStack = Math.max(m.maxStack, 4);
        return true;
    }
}
