package io.github.stannummc.stannum.worldgen;

import io.github.stannummc.stannum.engine.BytecodeProbe;
import net.minecraft.world.level.levelgen.DensityFunction;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Compatibility probe and post-apply zero-closure bytecode patcher for {@code NoiseChunk#m_209213_}
 * and ModernFix {@code worldgen_allocation} coexistence.
 */
public final class NoiseChunkWrapHelper {
    public static final String NOISE_CHUNK_CLASS = "net.minecraft.world.level.levelgen.NoiseChunk";
    public static final String MODERNFIX_NOISE_CHUNK_MIXIN =
            "org.embeddedt.modernfix.common.mixin.perf.worldgen_allocation.NoiseChunkMixin";
    public static final String MODERNFIX_SEQUENCE_RULE_MIXIN =
            "org.embeddedt.modernfix.common.mixin.perf.worldgen_allocation.SequenceRuleMixin";
    public static final String MODERNFIX_FASTER_CAP_MIXIN =
            "org.embeddedt.modernfix.common.mixin.perf.faster_capabilities.CapabilityDispatcherMixin";
    public static final String MODERNFIX_EARLY_CONFIG =
            "org.embeddedt.modernfix.core.config.ModernFixEarlyConfig";
    public static final String WORLDGEN_ALLOCATION_OPTION = "mixin.perf.worldgen_allocation";
    public static final String NOISE_CHUNK_OPTION = "mixin.perf.worldgen_allocation.NoiseChunkMixin";
    public static final String SEQUENCE_RULE_OPTION = "mixin.perf.worldgen_allocation.SequenceRuleMixin";
    public static final String FASTER_CAPABILITIES_OPTION = "mixin.perf.faster_capabilities";
    public static final String FASTER_CAPABILITIES_LEAF_OPTION =
            "mixin.perf.faster_capabilities.CapabilityDispatcherMixin";
    public static final String SEQUENCE_RULE_APPLY_METHOD = "m_183550_";
    public static final String SEQUENCE_RULE_APPLY_DESC =
            "(III)Lnet/minecraft/world/level/block/state/BlockState;";
    public static final String WRAP_METHOD = "m_209213_";
    public static final String WRAP_DESC =
            "(Lnet/minecraft/world/level/levelgen/DensityFunction;)Lnet/minecraft/world/level/levelgen/DensityFunction;";
    public static final String FAST_WRAP_METHOD = "stannum$wrapFast";

    private static final String PERF_CATEGORY_OPTION = "mixin.perf";
    private static final String JVM_PROP_PREFIX = "modernfix.config.";
    private static final String DENSITY_FUNCTION_INTERNAL =
            "net/minecraft/world/level/levelgen/DensityFunction";

    private NoiseChunkWrapHelper() {}

    public interface FastWrapAccess {
        DensityFunction stannum$wrapFast(DensityFunction unwrapped);
    }

    /**
     * Returns {@code true} only when ModernFix's legacy {@code NoiseChunkMixin} (which shadows/replaces
     * {@code f_209161_:Ljava/util/Map;} and overwrites {@code m_209213_}, as in ModernFix 5.21.x) is present
     * and active. On ModernFix 5.28+ (which uses {@code MemoizingDensityVisitor} without touching
     * {@code f_209161_} or overwriting {@code m_209213_}), returns {@code false} so {@code NoiseChunkWrapMixin}
     * stays active alongside ModernFix.
     */
    public static boolean isModernFixNoiseChunkEnabled(BytecodeProbe probe) {
        if (probe == null || !probe.hasField(MODERNFIX_NOISE_CHUNK_MIXIN, "f_209161_", "Ljava/util/Map;")) {
            return false;
        }
        return isModernFixNoiseChunkEnabled(probe, loadModernFixConfigProperties());
    }

    public static boolean isModernFixNoiseChunkEnabled(BytecodeProbe probe, Properties configOverrides) {
        if (probe == null || !probe.hasField(MODERNFIX_NOISE_CHUNK_MIXIN, "f_209161_", "Ljava/util/Map;")) {
            return false;
        }
        return isModernFixWorldgenOptionActive(probe, NOISE_CHUNK_OPTION, configOverrides);
    }

    /**
     * Returns {@code true} when ModernFix's {@code SequenceRuleMixin.m_183550_(III)BlockState} exists
     * and its {@code mixin.perf.worldgen_allocation} option is active.
     */
    public static boolean isModernFixSequenceRuleEnabled(BytecodeProbe probe) {
        if (probe == null || !probe.hasMethod(MODERNFIX_SEQUENCE_RULE_MIXIN,
                SEQUENCE_RULE_APPLY_METHOD, SEQUENCE_RULE_APPLY_DESC)) {
            return false;
        }
        return isModernFixSequenceRuleEnabled(probe, loadModernFixConfigProperties());
    }

    public static boolean isModernFixSequenceRuleEnabled(BytecodeProbe probe, Properties configOverrides) {
        if (probe == null || !probe.hasMethod(MODERNFIX_SEQUENCE_RULE_MIXIN,
                SEQUENCE_RULE_APPLY_METHOD, SEQUENCE_RULE_APPLY_DESC)) {
            return false;
        }
        return isModernFixWorldgenOptionActive(probe, SEQUENCE_RULE_OPTION, configOverrides);
    }

    /**
     * Returns {@code true} when ModernFix 5.28+'s {@code faster_capabilities.CapabilityDispatcherMixin}
     * (which {@code @Overwrite}s {@code CapabilityDispatcher#getCapability}) is present and enabled,
     * so {@code forge:CapabilityDispatcherMixin} yields cleanly without a priority-1000 injection conflict.
     */
    public static boolean isModernFixFasterCapabilitiesEnabled(BytecodeProbe probe) {
        if (probe == null || !probe.hasClass(MODERNFIX_FASTER_CAP_MIXIN)) {
            return false;
        }
        return isModernFixFasterCapabilitiesEnabled(probe, loadModernFixConfigProperties());
    }

    public static boolean isModernFixFasterCapabilitiesEnabled(BytecodeProbe probe, Properties configOverrides) {
        if (probe == null || !probe.hasClass(MODERNFIX_FASTER_CAP_MIXIN)) {
            return false;
        }
        if (Boolean.FALSE.equals(readExplicitBoolean(PERF_CATEGORY_OPTION, configOverrides))) {
            return false;
        }
        Boolean leaf = readExplicitBoolean(FASTER_CAPABILITIES_LEAF_OPTION, configOverrides);
        if (Boolean.FALSE.equals(leaf)) {
            return false;
        }
        Boolean category = readExplicitBoolean(FASTER_CAPABILITIES_OPTION, configOverrides);
        if (Boolean.FALSE.equals(category)) {
            return false;
        }
        if (Boolean.TRUE.equals(category) || Boolean.TRUE.equals(leaf)) {
            return true;
        }
        return isModernFixOptionEnabledByDefault(probe, FASTER_CAPABILITIES_OPTION);
    }

    /**
     * Inspects {@code ModernFixEarlyConfig.<clinit>} to determine ModernFix's built-in default for
     * {@code mixin.perf.worldgen_allocation} ({@code false} in 5.21.0 where {@code DEFAULT_SETTING_OVERRIDES}
     * explicitly maps it to {@code false}; {@code true} in 5.28.8 where it is omitted from
     * {@code DEFAULT_SETTING_OVERRIDES}).
     */
    public static boolean isModernFixDefaultWorldgenAllocationEnabled(BytecodeProbe probe) {
        return isModernFixOptionEnabledByDefault(probe, WORLDGEN_ALLOCATION_OPTION);
    }

    public static boolean isModernFixOptionEnabledByDefault(BytecodeProbe probe, String optionName) {
        if (probe == null || optionName == null) {
            return false;
        }
        ClassNode earlyConfig = probe.findClass(MODERNFIX_EARLY_CONFIG);
        if (earlyConfig == null || earlyConfig.methods == null) {
            return false;
        }
        MethodNode clinit = findMethod(earlyConfig, "<clinit>", "()V");
        if (clinit == null || clinit.instructions == null) {
            return false;
        }
        for (AbstractInsnNode insn = clinit.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof LdcInsnNode ldc && optionName.equals(ldc.cst)) {
                AbstractInsnNode next = nextReal(ldc);
                if (next != null) {
                    if (next.getOpcode() == Opcodes.ICONST_0) {
                        return false;
                    }
                    if (next.getOpcode() == Opcodes.ICONST_1) {
                        return true;
                    }
                }
                return false;
            }
        }
        return true;
    }

    private static boolean isModernFixWorldgenOptionActive(BytecodeProbe probe,
                                                           String leafOption,
                                                           Properties configOverrides) {
        if (Boolean.FALSE.equals(readExplicitBoolean(PERF_CATEGORY_OPTION, configOverrides))) {
            return false;
        }
        Boolean leaf = readExplicitBoolean(leafOption, configOverrides);
        if (Boolean.FALSE.equals(leaf)) {
            return false;
        }
        Boolean category = readExplicitBoolean(WORLDGEN_ALLOCATION_OPTION, configOverrides);
        if (Boolean.FALSE.equals(category)) {
            return false;
        }
        if (Boolean.TRUE.equals(category) || Boolean.TRUE.equals(leaf)) {
            return true;
        }
        return isModernFixDefaultWorldgenAllocationEnabled(probe);
    }

    private static Boolean readExplicitBoolean(String optionKey, Properties configOverrides) {
        String jvmVal = System.getProperty(JVM_PROP_PREFIX + optionKey);
        if (jvmVal != null && !jvmVal.isBlank()) {
            return parseExplicitBoolean(jvmVal);
        }
        if (configOverrides != null) {
            String propVal = configOverrides.getProperty(optionKey);
            if (propVal != null && !propVal.isBlank()) {
                return parseExplicitBoolean(propVal);
            }
        }
        return null;
    }

    private static Boolean parseExplicitBoolean(String raw) {
        String trimmed = raw.trim();
        int comment = trimmed.indexOf('#');
        if (comment >= 0) {
            trimmed = trimmed.substring(0, comment).trim();
        }
        if ("true".equalsIgnoreCase(trimmed)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(trimmed)) {
            return Boolean.FALSE;
        }
        return null;
    }

    private static Properties loadModernFixConfigProperties() {
        if (Boolean.getBoolean("modernfix.ignoreConfigForTesting")) {
            return null;
        }
        try {
            Path configPath = Path.of("config", "modernfix-mixins.properties");
            if (!Files.isRegularFile(configPath)) {
                return null;
            }
            Properties props = new Properties();
            try (InputStream in = Files.newInputStream(configPath)) {
                props.load(in);
            }
            return props;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static int patchPostApply(String targetClassName, ClassNode targetClass) {
        if (!NOISE_CHUNK_CLASS.equals(targetClassName) || targetClass == null) {
            return 0;
        }
        return patchNoiseChunkNode(targetClass);
    }

    public static int patchNoiseChunkNode(ClassNode targetClass) {
        if (targetClass == null || targetClass.methods == null) {
            return 0;
        }
        if (findMethod(targetClass, FAST_WRAP_METHOD, WRAP_DESC) == null) {
            return 0;
        }
        MethodNode wrap = findMethod(targetClass, WRAP_METHOD, WRAP_DESC);
        if (wrap == null || wrap.instructions == null) {
            return 0;
        }
        for (AbstractInsnNode insn = wrap.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (!(insn instanceof VarInsnNode aload0)
                    || aload0.getOpcode() != Opcodes.ALOAD
                    || aload0.var != 0) {
                continue;
            }
            AbstractInsnNode n1 = nextReal(aload0);
            AbstractInsnNode n2 = nextReal(n1);
            AbstractInsnNode n3 = nextReal(n2);
            AbstractInsnNode n4 = nextReal(n3);
            AbstractInsnNode n5 = nextReal(n4);
            AbstractInsnNode n6 = nextReal(n5);
            if (n1 instanceof FieldInsnNode getMap
                    && getMap.getOpcode() == Opcodes.GETFIELD
                    && "f_209161_".equals(getMap.name)
                    && "Ljava/util/Map;".equals(getMap.desc)
                    && n2 instanceof VarInsnNode aload1
                    && aload1.getOpcode() == Opcodes.ALOAD
                    && aload1.var == 1
                    && n3 instanceof VarInsnNode captureThis
                    && captureThis.getOpcode() == Opcodes.ALOAD
                    && captureThis.var == 0
                    && n4 instanceof InvokeDynamicInsnNode
                    && n5 instanceof MethodInsnNode computeCall
                    && computeCall.getOpcode() == Opcodes.INVOKEINTERFACE
                    && "java/util/Map".equals(computeCall.owner)
                    && "computeIfAbsent".equals(computeCall.name)
                    && "(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;".equals(computeCall.desc)
                    && n6 instanceof TypeInsnNode castNode
                    && castNode.getOpcode() == Opcodes.CHECKCAST
                    && DENSITY_FUNCTION_INTERNAL.equals(castNode.desc)) {
                // Rewrite f_209161_.computeIfAbsent(unwrapped, this::m_209233_) -> this.stannum$wrapFast(unwrapped)
                wrap.instructions.remove(n1);
                wrap.instructions.remove(n3);
                wrap.instructions.remove(n4);
                wrap.instructions.set(n5, new MethodInsnNode(
                        Opcodes.INVOKEVIRTUAL,
                        targetClass.name,
                        FAST_WRAP_METHOD,
                        WRAP_DESC,
                        false
                ));
                wrap.instructions.remove(n6);
                return 1;
            }
        }
        return 0;
    }

    private static AbstractInsnNode nextReal(AbstractInsnNode node) {
        if (node == null) {
            return null;
        }
        AbstractInsnNode cur = node.getNext();
        while (cur != null && cur.getOpcode() < 0) {
            cur = cur.getNext();
        }
        return cur;
    }

    private static MethodNode findMethod(ClassNode node, String name, String desc) {
        for (MethodNode method : node.methods) {
            if (method.name.equals(name) && method.desc.equals(desc)) {
                return method;
            }
        }
        return null;
    }
}
