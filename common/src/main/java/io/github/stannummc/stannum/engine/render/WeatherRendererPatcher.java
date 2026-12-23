package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;

import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static org.objectweb.asm.Opcodes.*;

/** Removes precipitation loop allocations while preserving the woven renderer's choices. */
public final class WeatherRendererPatcher {
    static final String TARGET = "net.minecraft.client.renderer.LevelRenderer";
    private static final String OWNER = TARGET.replace('.', '/');
    private static final String DRAW = "m_109703_";
    private static final String DRAW_DESC = "(Lnet/minecraft/client/renderer/LightTexture;FDDD)V";
    private static final String RANDOM = "net/minecraft/util/RandomSource";
    private static final String RANDOM_FACTORY = "(J)L" + RANDOM + ";";
    private static final String BIOME = "net/minecraft/world/level/biome/Biome";
    private static final String PRECIPITATION = BIOME + "$Precipitation";
    private static final String VERTEX = "com/mojang/blaze3d/vertex/VertexConsumer";
    private static final String VERTEX_DESC = "L" + VERTEX + ";";
    private static final String OPERATION = "com/llamalad7/mixinextras/injector/wrapoperation/Operation";
    private static final String LOCAL_REF = "com/llamalad7/mixinextras/sugar/ref/LocalRef";
    private static final String REF_IMPL = "com/llamalad7/mixinextras/sugar/impl/ref/generated/LocalRefImpl";
    private static final String OBJECT = "Ljava/lang/Object;";
    private static final String GET = "()" + OBJECT;
    private static final String COLOR = "(FFFF)" + VERTEX_DESC;
    private static final String COLOR_ARGS = "(" + VERTEX_DESC + "FFFFL" + OPERATION + ";";
    private static final String BRIDGE_DESC = COLOR_ARGS + "L" + LOCAL_REF + ";L" + LOCAL_REF + ";)" + VERTEX_DESC;
    private static final String TINT_DESC = COLOR_ARGS + "L" + BIOME + ";L" + PRECIPITATION + ";)" + VERTEX_DESC;
    private static final String SUBTLE = "einstein.subtle_effects.mixin.client.LevelRendererMixin";

    private WeatherRendererPatcher() {}

    record Result(boolean randomReused, int directColorSites, boolean unboxedFallback, boolean nativeColumns) {}
    private record Capture(int start, int biome, int precipitation, MethodNode bridge, MethodNode tint) {}

    public static boolean matches(BytecodeProbe probe) {
        return probe.hasMethod(TARGET, DRAW, DRAW_DESC);
    }

    static Result patch(ClassNode target) {
        MethodNode draw = find(target, DRAW, DRAW_DESC);
        if (draw == null) return new Result(false, 0, false, false);
        BytecodeInstructions body = BytecodeInstructions.of(draw);
        List<Capture> sites = captures(target, body);
        boolean unboxed = unboxTerminalFallback(target, body, sites);
        for (Capture site : sites) {
            InsnList direct = new InsnList();
            direct.add(new VarInsnNode(ALOAD, site.biome));
            direct.add(new TypeInsnNode(CHECKCAST, BIOME));
            direct.add(new VarInsnNode(ALOAD, site.precipitation));
            direct.add(new TypeInsnNode(CHECKCAST, PRECIPITATION));
            direct.add(new MethodInsnNode(INVOKESPECIAL, OWNER, site.tint.name, TINT_DESC, false));
            replace(draw, body.code(), site.start, 25, direct);
        }
        boolean reused = reuseRandom(draw);
        return new Result(reused, sites.size(), unboxed, reused && WeatherNativePatcher.patch(draw));
    }

    private static boolean reuseRandom(MethodNode draw) {
        var code = BytecodeInstructions.of(draw).code();
        int factory = -1;
        for (int i = 0; i < code.length; i++) {
            if (!member(INVOKESTATIC, RANDOM, "m_216335_", RANDOM_FACTORY).test(code[i])) continue;
            if (factory != -1) return false;
            factory = i;
        }
        if (factory < 0 || factory + 1 >= code.length || !(code[factory + 1] instanceof VarInsnNode store)
                || store.getOpcode() != ASTORE) return false;
        int draws = 0;
        for (int i = 0; i < code.length; i++) {
            if (!(code[i] instanceof VarInsnNode variable) || variable.var != store.var || i == factory + 1) continue;
            if (variable.getOpcode() != ALOAD || i + 1 >= code.length || !weatherRandomCall(code[i + 1])) return false;
            draws++;
        }
        if (draws == 0) return false;

        // Mixin's ClassWriter recomputes frames for the new invocation-local slot.
        int cache = draw.maxLocals++;
        InsnList init = new InsnList();
        init.add(new InsnNode(ACONST_NULL));
        init.add(new VarInsnNode(ASTORE, cache));
        draw.instructions.insert(init);
        InsnList reset = new InsnList();
        reset.add(new VarInsnNode(ALOAD, cache));
        reset.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/WeatherColumnRandom", "forColumn",
                "(JL" + RANDOM + ";)L" + RANDOM + ";", false));
        reset.add(new InsnNode(DUP));
        reset.add(new VarInsnNode(ASTORE, cache));
        replace(draw, code, factory, 1, reset);
        return true;
    }

    private static boolean weatherRandomCall(AbstractInsnNode node) {
        return member(INVOKEINTERFACE, RANDOM, "m_188501_", "()F").test(node)
                || member(INVOKEINTERFACE, RANDOM, "m_188500_", "()D").test(node)
                || member(INVOKEINTERFACE, RANDOM, "m_188583_", "()D").test(node);
    }

    private static List<Capture> captures(ClassNode target, BytecodeInstructions body) {
        List<Capture> result = new ArrayList<>();
        var code = body.code();
        for (int i = 1; i + 25 <= code.length; i++) {
            if (!type(NEW, REF_IMPL).test(code[i]) || !(code[i + 16] instanceof MethodInsnNode call)
                    || !member(INVOKESPECIAL, OWNER, call.name, BRIDGE_DESC).test(call)) continue;
            MethodNode bridge = find(target, call.name, BRIDGE_DESC);
            MethodNode tint = bridge == null ? null : readOnlyTint(target, bridge);
            if (tint == null) continue;
            int biomeRef = slot(code[i + 3]), precipitationRef = slot(code[i + 8]);
            int biome = slot(code[i + 11]), precipitation = slot(code[i + 14]);
            if (biomeRef < 0 || precipitationRef < 0 || biome < 0 || precipitation < 0
                    || biomeRef == precipitationRef || biome == precipitation || biomeRef == biome
                    || biomeRef == precipitation || precipitationRef == biome || precipitationRef == precipitation) continue;
            if (!body.matches(i, List.of(type(NEW, REF_IMPL), opcode(DUP), member(INVOKESPECIAL, REF_IMPL, "<init>", "()V"),
                    var(ASTORE, biomeRef), var(ALOAD, biomeRef),
                    type(NEW, REF_IMPL), opcode(DUP), member(INVOKESPECIAL, REF_IMPL, "<init>", "()V"),
                    var(ASTORE, precipitationRef), var(ALOAD, precipitationRef),
                    var(ALOAD, biomeRef), var(ALOAD, biome), member(INVOKEVIRTUAL, REF_IMPL, "init", "(" + OBJECT + ")V"),
                    var(ALOAD, precipitationRef), var(ALOAD, precipitation), member(INVOKEVIRTUAL, REF_IMPL, "init", "(" + OBJECT + ")V"),
                    member(INVOKESPECIAL, OWNER, bridge.name, BRIDGE_DESC),
                    var(ALOAD, precipitationRef), member(INVOKEVIRTUAL, REF_IMPL, "dispose", GET),
                    type(CHECKCAST, PRECIPITATION), var(ASTORE, precipitation),
                    var(ALOAD, biomeRef), member(INVOKEVIRTUAL, REF_IMPL, "dispose", GET),
                    type(CHECKCAST, BIOME), var(ASTORE, biome)))) continue;
            result.add(new Capture(i, biome, precipitation, bridge, tint));
            i += 24;
        }
        return result;
    }

    private static MethodNode readOnlyTint(ClassNode target, MethodNode bridge) {
        BytecodeInstructions body = BytecodeInstructions.of(bridge);
        var code = body.code();
        if (code.length != 15 || !(code[13] instanceof MethodInsnNode call)
                || !body.matches(0, List.of(var(ALOAD, 0), var(ALOAD, 1), var(FLOAD, 2), var(FLOAD, 3), var(FLOAD, 4),
                var(FLOAD, 5), var(ALOAD, 6), var(ALOAD, 7), member(INVOKEINTERFACE, LOCAL_REF, "get", GET),
                type(CHECKCAST, BIOME), var(ALOAD, 8), member(INVOKEINTERFACE, LOCAL_REF, "get", GET),
                type(CHECKCAST, PRECIPITATION), member(INVOKESPECIAL, OWNER, call.name, TINT_DESC), opcode(ARETURN)))) return null;
        MethodNode tint = find(target, call.name, TINT_DESC);
        return tint != null && (tint.access & ACC_PRIVATE) != 0 && SUBTLE.equals(BytecodeInstructions.mergedOwner(tint)) ? tint : null;
    }

    private static boolean unboxTerminalFallback(ClassNode target, BytecodeInstructions draw, List<Capture> sites) {
        if (sites.isEmpty()) return false;
        Capture first = sites.get(0);
        if (uses(target, first.bridge) != sites.size() || uses(target, first.tint) != 1) return false;
        for (Capture site : sites) {
            if (site.bridge != first.bridge || site.tint != first.tint || !terminalColor(target, draw.code()[site.start - 1])) return false;
        }
        List<Predicate<AbstractInsnNode>> fallback = new ArrayList<>();
        fallback.add(var(ALOAD, 6));
        fallback.add(integer(5));
        fallback.add(type(ANEWARRAY, "java/lang/Object"));
        for (int i = 0; i < 5; i++) {
            fallback.add(opcode(DUP));
            fallback.add(integer(i));
            fallback.add(var(i == 0 ? ALOAD : FLOAD, i + 1));
            if (i != 0) fallback.add(member(INVOKESTATIC, "java/lang/Float", "valueOf", "(F)Ljava/lang/Float;"));
            fallback.add(opcode(AASTORE));
        }
        fallback.add(member(INVOKEINTERFACE, OPERATION, "call", "([Ljava/lang/Object;)Ljava/lang/Object;"));
        fallback.add(type(CHECKCAST, VERTEX));
        fallback.add(opcode(ARETURN));

        MethodNode tint = first.tint;
        BytecodeInstructions body = BytecodeInstructions.of(tint);
        int at = body.code().length - fallback.size();
        if (!body.matches(at, fallback)) return false;
        InsnList direct = new InsnList();
        direct.add(new VarInsnNode(ALOAD, 1));
        for (int i = 2; i <= 5; i++) direct.add(new VarInsnNode(FLOAD, i));
        direct.add(new MethodInsnNode(INVOKEINTERFACE, VERTEX, "m_85950_", COLOR, true));
        direct.add(new InsnNode(ARETURN));
        replace(tint, body.code(), at, fallback.size(), direct);
        return true;
    }

    private static boolean terminalColor(ClassNode target, AbstractInsnNode node) {
        if (!(node instanceof InvokeDynamicInsnNode lambda) || !lambda.name.equals("call")
                || !lambda.desc.equals("()L" + OPERATION + ";") || !lambda.bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory")
                || !lambda.bsm.getName().equals("metafactory") || lambda.bsmArgs.length != 3
                || !(lambda.bsmArgs[1] instanceof Handle handle) || handle.getTag() != H_INVOKESTATIC
                || !handle.getOwner().equals(OWNER) || !handle.getDesc().equals("([Ljava/lang/Object;)" + VERTEX_DESC)) return false;
        MethodNode method = find(target, handle.getName(), handle.getDesc());
        if (method == null) return false;

        List<Predicate<AbstractInsnNode>> forwarding = new ArrayList<>(List.of(var(ALOAD, 0), integer(5),
                n -> n instanceof LdcInsnNode literal && "[com.mojang.blaze3d.vertex.VertexConsumer, float, float, float, float]".equals(literal.cst),
                member(INVOKESTATIC, "com/llamalad7/mixinextras/injector/wrapoperation/WrapOperationRuntime",
                        "checkArgumentCount", "([Ljava/lang/Object;ILjava/lang/String;)V"), var(ALOAD, 0)));
        for (int i = 0; i < 5; i++) {
            forwarding.add(opcode(DUP));
            forwarding.add(integer(i));
            forwarding.add(opcode(AALOAD));
            forwarding.add(type(CHECKCAST, i == 0 ? VERTEX : "java/lang/Float"));
            if (i != 0) forwarding.add(member(INVOKEVIRTUAL, "java/lang/Float", "floatValue", "()F"));
            forwarding.add(opcode(SWAP));
        }
        forwarding.add(opcode(POP));
        forwarding.add(member(INVOKEINTERFACE, VERTEX, "m_85950_", COLOR));
        forwarding.add(opcode(ARETURN));
        BytecodeInstructions body = BytecodeInstructions.of(method);
        return body.code().length == forwarding.size() && body.matches(0, forwarding);
    }

    private static int uses(ClassNode target, MethodNode method) {
        int count = 0;
        var direct = member(-1, OWNER, method.name, method.desc);
        for (MethodNode caller : target.methods) {
            for (AbstractInsnNode node : caller.instructions) {
                if (direct.test(node)) count++;
                if (node instanceof InvokeDynamicInsnNode lambda) {
                    for (Object arg : lambda.bsmArgs) {
                        if (arg instanceof Handle handle && handle.getOwner().equals(OWNER)
                                && handle.getName().equals(method.name) && handle.getDesc().equals(method.desc)) count++;
                    }
                }
            }
        }
        return count;
    }

    private static MethodNode find(ClassNode target, String name, String descriptor) {
        for (MethodNode method : target.methods) {
            if (method.name.equals(name) && method.desc.equals(descriptor)
                    && (method.tryCatchBlocks == null || method.tryCatchBlocks.isEmpty())) return method;
        }
        return null;
    }

    private static void replace(MethodNode method, AbstractInsnNode[] code, int start, int length, InsnList replacement) {
        method.instructions.insertBefore(code[start], replacement);
        for (int i = start; i < start + length; i++) method.instructions.remove(code[i]);
    }

    private static Predicate<AbstractInsnNode> var(int opcode, int slot) {
        return node -> node.getOpcode() == opcode && slot(node) == slot;
    }

    private static int slot(AbstractInsnNode node) {
        return node instanceof VarInsnNode variable ? variable.var : -1;
    }

    private static Predicate<AbstractInsnNode> type(int opcode, String owner) {
        return node -> node instanceof TypeInsnNode instruction && instruction.getOpcode() == opcode && owner.equals(instruction.desc);
    }

    private static Predicate<AbstractInsnNode> integer(int value) {
        return node -> BytecodeInstructions.isInt(node, value);
    }
}
