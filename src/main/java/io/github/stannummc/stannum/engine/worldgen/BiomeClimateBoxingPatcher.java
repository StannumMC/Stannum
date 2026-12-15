package io.github.stannummc.stannum.engine.worldgen;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

/**
 * ASM {@code postApply} patcher for Target 3a ({@code BiomeClimateManager} {@code Float.valueOf} boxing —
 * 285 MiB / 8.67% rain Render allocation storm):
 * <ol>
 *   <li>Rewrites {@code BiomeClimateManager.getDefaultTemperature(Biome, boolean)} to use
 *       {@code BIOME_DEFAULT_TEMPERATURE_MAP.get(biome)} with a null-check fallback to the primitive
 *       default float instead of unconditionally boxing {@code Float.valueOf(0.598F)} for {@code Map.getOrDefault}.</li>
 *   <li>Rewrites {@code BiomeClimateManager.agent$GetBaseTemperature(Biome)} to return the already-boxed
 *       {@link Float} directly from {@code BIOME_DEFAULT_TEMPERATURE_MAP} (or a cached default {@link Float}),
 *       eliminating the unbox + re-box {@code Float.valueOf} cycle on every call.</li>
 *   <li>Rewrites Ecliptic Seasons' {@code MixinBiome.eclipticseasons$getBaseTemperature} HEAD injection on
 *       {@code Biome.m_47554_()} to invoke {@code BiomeClimateManager.getDefaultTemperature(this, true)} directly,
 *       eliminating the per-call {@code CallbackInfoReturnable} + {@link Float} boxing altogether.</li>
 * </ol>
 *
 * <p>Kill-switch: {@code -Dstannum.biomeClimateNoBoxing=false}.
 */
public final class BiomeClimateBoxingPatcher {
    public static final String PROPERTY = "stannum.biomeClimateNoBoxing";
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));

    public static final String CLIMATE_MANAGER =
            "com.teamtea.eclipticseasons.common.core.biome.BiomeClimateManager";
    public static final String MIXIN_BIOME =
            "com.teamtea.eclipticseasons.mixin.common.MixinBiome";
    public static final String BIOME = "net.minecraft.world.level.biome.Biome";

    private static final String CLIMATE_INTERNAL = CLIMATE_MANAGER.replace('.', '/');
    private static final String BIOME_INTERNAL = BIOME.replace('.', '/');
    private static final String PATCHER_INTERNAL = "io/github/stannummc/stannum/engine/worldgen/BiomeClimateBoxingPatcher";
    private static final String CI_INTERNAL = "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    private static final String CIR_INTERNAL = CI_INTERNAL + "Returnable";

    private static final String GET_DEFAULT_TEMP_DESC = "(L" + BIOME_INTERNAL + ";Z)F";
    private static final String AGENT_GET_BASE_TEMP_DESC = "(L" + BIOME_INTERNAL + ";)Ljava/lang/Float;";
    private static final String BIOME_CIR_HANDLER_DESC = "(L" + CIR_INTERNAL + ";)V";

    private static final Float DEFAULT_TEMP_0598 = Float.valueOf(0.598F);

    private static final List<Predicate<AbstractInsnNode>> CIR_ALLOC = List.of(
            node -> node instanceof TypeInsnNode type && type.getOpcode() == NEW && CIR_INTERNAL.equals(type.desc),
            opcode(DUP),
            node -> node instanceof LdcInsnNode ldc && ldc.cst instanceof String,
            opcode(ICONST_1),
            member(INVOKESPECIAL, CIR_INTERNAL, "<init>", "(Ljava/lang/String;Z)V"));

    private static final Predicate<AbstractInsnNode> CIR_CANCELLED =
            member(INVOKEVIRTUAL, CI_INTERNAL, "isCancelled", "()Z")
                    .or(member(INVOKEVIRTUAL, CIR_INTERNAL, "isCancelled", "()Z"));
    private static final Predicate<AbstractInsnNode> CIR_RETURN_VALUE =
            member(INVOKEVIRTUAL, CIR_INTERNAL, "getReturnValue", "()Ljava/lang/Object;");
    private static final Predicate<AbstractInsnNode> CIR_RETURN_FLOAT =
            member(INVOKEVIRTUAL, CIR_INTERNAL, "getReturnValueF", "()F");

    private BiomeClimateBoxingPatcher() {}

    /** Zero-allocation cached boxed default float for {@code agent$GetBaseTemperature}. */
    public static Float boxedDefault(float value) {
        if (Float.floatToRawIntBits(value) == Float.floatToRawIntBits(0.598F)) {
            return DEFAULT_TEMP_0598;
        }
        return Float.valueOf(value);
    }

    public static boolean matchesClimateManager(BytecodeProbe probe) {
        return probe.hasField(CLIMATE_MANAGER, "BIOME_DEFAULT_TEMPERATURE_MAP", "Ljava/util/Map;")
                && probe.resolveMethod(CLIMATE_MANAGER, "getDefaultTemperature", GET_DEFAULT_TEMP_DESC,
                m -> extractDefaultTempConstant(m) != null) != null;
    }

    public static boolean matchesBiomeBaseTemp(BytecodeProbe probe) {
        return matchesClimateManager(probe)
                && probe.hasMethod(BIOME, "m_47554_", "()F")
                && probe.resolveMethod(MIXIN_BIOME, "eclipticseasons$getBaseTemperature", BIOME_CIR_HANDLER_DESC,
                BiomeClimateBoxingPatcher::matchesMixinBiomeBaseTempHandler) != null;
    }

    /**
     * Patches {@code BiomeClimateManager.getDefaultTemperature} and {@code agent$GetBaseTemperature}.
     *
     * @return number of methods rewritten (0..2).
     */
    public static int patchClimateManager(ClassNode target) {
        try {
            if (target == null || !CLIMATE_INTERNAL.equals(target.name) || !ENABLED) {
                return 0;
            }
            MethodNode getDefault = findMethod(target, "getDefaultTemperature", GET_DEFAULT_TEMP_DESC);
            if (getDefault == null) {
                return 0;
            }
            Float defaultConst = extractDefaultTempConstant(getDefault);
            if (defaultConst == null) {
                return 0;
            }
            float defaultValue = defaultConst.floatValue();
            int patched = 0;

            rewriteGetDefaultTemperature(getDefault, defaultValue);
            patched++;

            MethodNode agentGetBase = findMethod(target, "agent$GetBaseTemperature", AGENT_GET_BASE_TEMP_DESC);
            if (agentGetBase != null && matchesAgentGetBaseTemperature(agentGetBase)) {
                rewriteAgentGetBaseTemperature(agentGetBase, defaultValue);
                patched++;
            }
            return patched;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("BiomeClimateBoxingPatcher", "BiomeClimateManager", failure);
            return 0;
        }
    }

    /**
     * Rewrites Ecliptic Seasons' HEAD {@code CallbackInfoReturnable} injection on
     * {@code Biome.m_47554_()} ({@code getBaseTemperature}) to call
     * {@code BiomeClimateManager.getDefaultTemperature(this, true)} directly with zero CIR or Float boxing.
     */
    public static boolean patchBiomeBaseTemp(ClassNode target) {
        try {
            if (target == null || !BIOME_INTERNAL.equals(target.name) || !ENABLED) {
                return false;
            }
            MethodNode getBaseTemp = findMethod(target, "m_47554_", "()F");
            if (getBaseTemp == null) {
                return false;
            }
            BytecodeInstructions body = BytecodeInstructions.of(getBaseTemp);
            AbstractInsnNode[] code = body.code();
            int cursor = 0;
            while (cursor < code.length) {
                int end = parseZeroArgFloatHead(body, target.name, cursor);
                if (end < 0) {
                    break;
                }
                VarInsnNode store = (VarInsnNode) code[cursor + 5];
                MethodInsnNode call = (MethodInsnNode) code[cursor + 8];
                MethodNode handler = findMethod(target, call.name, call.desc);
                if (handler != null && isEclipticBaseTempHandler(call, handler)) {
                    if (!isolated(getBaseTemp, body, cursor, end, store.var)) {
                        return false;
                    }
                    InsnList replacement = new InsnList();
                    replacement.add(new VarInsnNode(ALOAD, 0));
                    replacement.add(new InsnNode(ICONST_1));
                    replacement.add(new MethodInsnNode(INVOKESTATIC, CLIMATE_INTERNAL,
                            "getDefaultTemperature", GET_DEFAULT_TEMP_DESC, false));
                    replacement.add(new InsnNode(FRETURN));
                    replaceRange(getBaseTemp, code[cursor], code[end], replacement);
                    stripFrames(getBaseTemp);
                    if (getBaseTemp.localVariables != null) {
                        getBaseTemp.localVariables.clear();
                    }
                    getBaseTemp.maxStack = Math.max(getBaseTemp.maxStack, 2);
                    return true;
                }
                cursor = end + 1;
            }
            return false;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("BiomeClimateBoxingPatcher", "Biome.m_47554_", failure);
            return false;
        }
    }

    private static Float extractDefaultTempConstant(MethodNode method) {
        if ((method.access & ACC_STATIC) == 0 || !GET_DEFAULT_TEMP_DESC.equals(method.desc)) {
            return null;
        }
        if (method.tryCatchBlocks != null && !method.tryCatchBlocks.isEmpty()) {
            return null;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();
        if (code.length != 8) {
            return null;
        }
        if (!member(GETSTATIC, CLIMATE_INTERNAL, "BIOME_DEFAULT_TEMPERATURE_MAP", "Ljava/util/Map;").test(code[0])
                || !variable(ALOAD, 0).test(code[1])
                || !(code[2] instanceof LdcInsnNode ldc) || !(ldc.cst instanceof Float f)
                || !member(INVOKESTATIC, "java/lang/Float", "valueOf", "(F)Ljava/lang/Float;").test(code[3])
                || !member(INVOKEINTERFACE, "java/util/Map", "getOrDefault",
                "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;").test(code[4])
                || !(code[5] instanceof TypeInsnNode cast) || cast.getOpcode() != CHECKCAST
                || !"java/lang/Float".equals(cast.desc)
                || !member(INVOKEVIRTUAL, "java/lang/Float", "floatValue", "()F").test(code[6])
                || code[7].getOpcode() != FRETURN) {
            return null;
        }
        return f;
    }

    private static boolean matchesAgentGetBaseTemperature(MethodNode method) {
        if ((method.access & ACC_STATIC) == 0 || !AGENT_GET_BASE_TEMP_DESC.equals(method.desc)) {
            return false;
        }
        if (method.tryCatchBlocks != null && !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();
        return code.length == 5
                && body.matches(0, List.of(
                variable(ALOAD, 0),
                opcode(ICONST_1),
                member(INVOKESTATIC, CLIMATE_INTERNAL, "getDefaultTemperature", GET_DEFAULT_TEMP_DESC),
                member(INVOKESTATIC, "java/lang/Float", "valueOf", "(F)Ljava/lang/Float;"),
                opcode(ARETURN)));
    }

    private static void rewriteGetDefaultTemperature(MethodNode method, float defaultValue) {
        // Float val = (Float) BIOME_DEFAULT_TEMPERATURE_MAP.get(biome);
        // return val != null ? val.floatValue() : defaultValue;
        InsnList out = new InsnList();
        LabelNode missing = new LabelNode();
        out.add(new FieldInsnNode(GETSTATIC, CLIMATE_INTERNAL, "BIOME_DEFAULT_TEMPERATURE_MAP", "Ljava/util/Map;"));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/Map", "get",
                "(Ljava/lang/Object;)Ljava/lang/Object;", true));
        out.add(new TypeInsnNode(CHECKCAST, "java/lang/Float"));
        out.add(new VarInsnNode(ASTORE, 2));
        out.add(new VarInsnNode(ALOAD, 2));
        out.add(new JumpInsnNode(IFNULL, missing));
        out.add(new VarInsnNode(ALOAD, 2));
        out.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Float", "floatValue", "()F", false));
        out.add(new InsnNode(FRETURN));
        out.add(missing);
        out.add(new LdcInsnNode(defaultValue));
        out.add(new InsnNode(FRETURN));

        method.instructions.clear();
        method.instructions.add(out);
        if (method.localVariables != null) {
            method.localVariables.clear();
        }
        method.maxStack = 2;
        method.maxLocals = 3;
    }

    private static void rewriteAgentGetBaseTemperature(MethodNode method, float defaultValue) {
        // Float val = (Float) BIOME_DEFAULT_TEMPERATURE_MAP.get(biome);
        // return val != null ? val : BiomeClimateBoxingPatcher.boxedDefault(defaultValue);
        InsnList out = new InsnList();
        LabelNode missing = new LabelNode();
        out.add(new FieldInsnNode(GETSTATIC, CLIMATE_INTERNAL, "BIOME_DEFAULT_TEMPERATURE_MAP", "Ljava/util/Map;"));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/Map", "get",
                "(Ljava/lang/Object;)Ljava/lang/Object;", true));
        out.add(new TypeInsnNode(CHECKCAST, "java/lang/Float"));
        out.add(new VarInsnNode(ASTORE, 1));
        out.add(new VarInsnNode(ALOAD, 1));
        out.add(new JumpInsnNode(IFNULL, missing));
        out.add(new VarInsnNode(ALOAD, 1));
        out.add(new InsnNode(ARETURN));
        out.add(missing);
        out.add(new LdcInsnNode(defaultValue));
        out.add(new MethodInsnNode(INVOKESTATIC, PATCHER_INTERNAL, "boxedDefault",
                "(F)Ljava/lang/Float;", false));
        out.add(new InsnNode(ARETURN));

        method.instructions.clear();
        method.instructions.add(out);
        if (method.localVariables != null) {
            method.localVariables.clear();
        }
        method.maxStack = 2;
        method.maxLocals = 2;
    }

    private static boolean isEclipticBaseTempHandler(MethodInsnNode call, MethodNode handler) {
        String merged = BytecodeInstructions.mergedOwner(handler);
        boolean belongs = merged == null
                ? call.name.endsWith("$eclipticseasons$getBaseTemperature")
                : MIXIN_BIOME.equals(merged);
        return belongs && matchesMixinBiomeBaseTempHandler(handler);
    }

    private static boolean matchesMixinBiomeBaseTempHandler(MethodNode method) {
        if ((method.access & ACC_STATIC) != 0 || !BIOME_CIR_HANDLER_DESC.equals(method.desc)) {
            return false;
        }
        if (method.tryCatchBlocks != null && !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();
        // Mixin merged body may omit CHECKCAST Biome when merged directly into Biome.
        if (code.length == 6) {
            return body.matches(0, List.of(
                    variable(ALOAD, 1),
                    variable(ALOAD, 0),
                    node -> node instanceof TypeInsnNode t && t.getOpcode() == CHECKCAST && BIOME_INTERNAL.equals(t.desc),
                    member(INVOKESTATIC, CLIMATE_INTERNAL, "agent$GetBaseTemperature", AGENT_GET_BASE_TEMP_DESC),
                    member(INVOKEVIRTUAL, CIR_INTERNAL, "setReturnValue", "(Ljava/lang/Object;)V"),
                    opcode(RETURN)));
        }
        if (code.length == 5) {
            return body.matches(0, List.of(
                    variable(ALOAD, 1),
                    variable(ALOAD, 0),
                    member(INVOKESTATIC, CLIMATE_INTERNAL, "agent$GetBaseTemperature", AGENT_GET_BASE_TEMP_DESC),
                    member(INVOKEVIRTUAL, CIR_INTERNAL, "setReturnValue", "(Ljava/lang/Object;)V"),
                    opcode(RETURN)));
        }
        return false;
    }

    private static int parseZeroArgFloatHead(BytecodeInstructions body, String owner, int start) {
        AbstractInsnNode[] code = body.code();
        if (code.length - start < 15 || !body.matches(start, CIR_ALLOC)
                || !(code[start + 5] instanceof VarInsnNode store)
                || store.getOpcode() != ASTORE || store.var < 1) {
            return -1;
        }
        int cirSlot = store.var;
        if (!variable(ALOAD, 0).test(code[start + 6])
                || !variable(ALOAD, cirSlot).test(code[start + 7])
                || !(code[start + 8] instanceof MethodInsnNode call)
                || (call.getOpcode() != INVOKEVIRTUAL && call.getOpcode() != INVOKESPECIAL)
                || !owner.equals(call.owner)
                || !BIOME_CIR_HANDLER_DESC.equals(call.desc)
                || !variable(ALOAD, cirSlot).test(code[start + 9])
                || !CIR_CANCELLED.test(code[start + 10])
                || !(code[start + 11] instanceof JumpInsnNode branch) || branch.getOpcode() != IFEQ
                || !variable(ALOAD, cirSlot).test(code[start + 12])) {
            return -1;
        }
        // Sponge Mixin emits either:
        //   (a) ALOAD cir; INVOKEVIRTUAL CIR.getReturnValueF()F; FRETURN
        //   (b) ALOAD cir; INVOKEVIRTUAL CIR.getReturnValue()Object; CHECKCAST Float; INVOKEVIRTUAL floatValue()F; FRETURN
        int cursor = start + 13;
        if (cursor + 1 < code.length && CIR_RETURN_FLOAT.test(code[cursor]) && code[cursor + 1].getOpcode() == FRETURN) {
            int end = cursor + 1;
            return Integer.valueOf(end + 1).equals(body.labels().get(branch.label)) ? end : -1;
        }
        if (cursor + 3 < code.length
                && CIR_RETURN_VALUE.test(code[cursor])
                && code[cursor + 1] instanceof TypeInsnNode cast && cast.getOpcode() == CHECKCAST
                && "java/lang/Float".equals(cast.desc)
                && member(INVOKEVIRTUAL, "java/lang/Float", "floatValue", "()F").test(code[cursor + 2])
                && code[cursor + 3].getOpcode() == FRETURN) {
            int end = cursor + 3;
            return Integer.valueOf(end + 1).equals(body.labels().get(branch.label)) ? end : -1;
        }
        return -1;
    }

    private static boolean isolated(MethodNode target, BytecodeInstructions body, int start, int end, int cirLocal) {
        AbstractInsnNode[] code = body.code();
        Predicate<LabelNode> entersInterior = label -> {
            Integer idx = body.labels().get(label);
            return idx != null && start < idx && idx <= end;
        };
        for (int i = 0; i < code.length; i++) {
            if (start <= i && i <= end) {
                continue;
            }
            AbstractInsnNode node = code[i];
            if (node instanceof VarInsnNode var && var.var == cirLocal
                    || node instanceof IincInsnNode inc && inc.var == cirLocal
                    || node instanceof JumpInsnNode jump && entersInterior.test(jump.label)
                    || node instanceof TableSwitchInsnNode table && (entersInterior.test(table.dflt)
                    || table.labels.stream().anyMatch(entersInterior))
                    || node instanceof LookupSwitchInsnNode lookup && (entersInterior.test(lookup.dflt)
                    || lookup.labels.stream().anyMatch(entersInterior))) {
                return false;
            }
        }
        return target.tryCatchBlocks == null || target.tryCatchBlocks.stream().noneMatch(tc ->
                entersInterior.test(tc.handler)
                        || body.labels().getOrDefault(tc.start, code.length) <= end
                        && body.labels().getOrDefault(tc.end, 0) > start);
    }

    private static void stripFrames(MethodNode method) {
        for (AbstractInsnNode node = method.instructions.getFirst(); node != null; ) {
            AbstractInsnNode next = node.getNext();
            if (node instanceof FrameNode) {
                method.instructions.remove(node);
            }
            node = next;
        }
    }

    private static void replaceRange(MethodNode method, AbstractInsnNode first, AbstractInsnNode last,
                                     InsnList replacement) {
        method.instructions.insertBefore(first, replacement);
        for (AbstractInsnNode node = first; ; ) {
            AbstractInsnNode next = node.getNext();
            if (node.getOpcode() >= 0 || node instanceof FrameNode) {
                method.instructions.remove(node);
            }
            if (node == last) {
                return;
            }
            node = next;
        }
    }

    private static MethodNode findMethod(ClassNode owner, String name, String desc) {
        if (owner.methods == null) {
            return null;
        }
        for (MethodNode method : owner.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }
}
