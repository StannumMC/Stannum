package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnList;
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

/**
 * Post-apply ASM patcher for Citadel's and LionfishAPI's {@code @Inject(at = @At("TAIL"), cancellable = true)}
 * callbacks on {@code ItemBlockRenderTypes.getRenderLayer(FluidState)RenderType}.
 *
 * Prepends a zero-allocation {@link FluidRenderTypeEventGuard} branch immediately before each matched
 * {@code DUP; ASTORE; NEW CallbackInfoReturnable ...} block so neither {@code CallbackInfoReturnable}
 * nor {@code EventGetFluidRenderType} is allocated when no active listener needs dispatch.
 */
public final class FluidRenderTypeEventBytecodePatcher {
    public static final String PROPERTY = FluidRenderTypeEventGuard.PROPERTY;
    public static final String TARGET_CLASS_NAME = "net.minecraft.client.renderer.ItemBlockRenderTypes";
    public static final String TARGET_INTERNAL_NAME = "net/minecraft/client/renderer/ItemBlockRenderTypes";
    public static final String FLUID_RENDER_LAYER_DESC =
            "(Lnet/minecraft/world/level/material/FluidState;)Lnet/minecraft/client/renderer/RenderType;";

    public static final String CITADEL_MIXIN_CLASS =
            "com.github.alexthe666.citadel.mixin.client.ItemBlockRenderTypesMixin";
    public static final String CITADEL_HANDLER_SUFFIX = "citadel_getFluidRenderLayer";
    public static final String CITADEL_EVENT_INTERNAL =
            "com/github/alexthe666/citadel/client/event/EventGetFluidRenderType";

    public static final String LIONFISH_MIXIN_CLASS =
            "com.github.L_Ender.lionfishapi.mixin.client.ItemBlockRenderTypesMixin";
    public static final String LIONFISH_HANDLER_SUFFIX = "lionfish_getFluidRenderLayer";
    public static final String LIONFISH_EVENT_INTERNAL =
            "com/github/L_Ender/lionfishapi/client/event/EventGetFluidRenderType";

    private static final String GUARD_INTERNAL =
            "io/github/stannummc/stannum/compat/FluidRenderTypeEventGuard";
    private static final String RENDER_TYPE = "net/minecraft/client/renderer/RenderType";
    private static final String FLUID_STATE = "net/minecraft/world/level/material/FluidState";
    private static final String CIR = MixinHeadCallback.CIR;
    private static final String CI = MixinHeadCallback.CI;
    private static final String HANDLER_DESC =
            "(L" + FLUID_STATE + ";L" + CIR + ";)V";

    private static final Predicate<AbstractInsnNode> CANCELLED =
            member(Opcodes.INVOKEVIRTUAL, CI, "isCancelled", "()Z")
                    .or(member(Opcodes.INVOKEVIRTUAL, CIR, "isCancelled", "()Z"));
    private static final Predicate<AbstractInsnNode> RETURN_VALUE =
            member(Opcodes.INVOKEVIRTUAL, CIR, "getReturnValue", "()Ljava/lang/Object;");

    private record TailBlock(int start, int end, int retLocal, int cirLocal,
                             LabelNode resume, MethodInsnNode invocation) {}

    private FluidRenderTypeEventBytecodePatcher() {}

    public static boolean isEnabled() {
        return FluidRenderTypeEventGuard.isEnabled();
    }

    public static boolean isCitadelCompatible(BytecodeProbe probe) {
        try {
            return isCompatible(probe, CITADEL_MIXIN_CLASS, CITADEL_HANDLER_SUFFIX, CITADEL_EVENT_INTERNAL);
        } catch (RuntimeException | LinkageError failure) {
            OptimizationWarnings.fallback("FluidRenderTypeEventBytecodePatcher", CITADEL_MIXIN_CLASS, failure);
            return false;
        }
    }

    public static boolean isLionfishCompatible(BytecodeProbe probe) {
        try {
            return isCompatible(probe, LIONFISH_MIXIN_CLASS, LIONFISH_HANDLER_SUFFIX, LIONFISH_EVENT_INTERNAL);
        } catch (RuntimeException | LinkageError failure) {
            OptimizationWarnings.fallback("FluidRenderTypeEventBytecodePatcher", LIONFISH_MIXIN_CLASS, failure);
            return false;
        }
    }

    public static boolean patchCitadel(ClassNode target) {
        if (!isEnabled()) {
            return false;
        }
        try {
            return patchTarget(
                    target,
                    CITADEL_MIXIN_CLASS,
                    CITADEL_HANDLER_SUFFIX,
                    CITADEL_EVENT_INTERNAL,
                    "needsCitadelDispatch",
                    "(L" + FLUID_STATE + ";)Z",
                    true);
        } catch (RuntimeException | LinkageError failure) {
            OptimizationWarnings.fallback("FluidRenderTypeEventBytecodePatcher.citadel", TARGET_CLASS_NAME, failure);
            return false;
        }
    }

    public static boolean patchLionfish(ClassNode target) {
        if (!isEnabled()) {
            return false;
        }
        try {
            return patchTarget(
                    target,
                    LIONFISH_MIXIN_CLASS,
                    LIONFISH_HANDLER_SUFFIX,
                    LIONFISH_EVENT_INTERNAL,
                    "needsLionfishDispatch",
                    "()Z",
                    false);
        } catch (RuntimeException | LinkageError failure) {
            OptimizationWarnings.fallback("FluidRenderTypeEventBytecodePatcher.lionfish", TARGET_CLASS_NAME, failure);
            return false;
        }
    }

    private static boolean isCompatible(BytecodeProbe probe, String mixinClass,
                                        String handlerName, String eventInternal) {
        if (probe == null
                || !probe.hasClass(eventInternal.replace('/', '.'))
                || !probe.hasMethod(TARGET_CLASS_NAME, "getRenderLayer", FLUID_RENDER_LAYER_DESC)) {
            return false;
        }
        return probe.resolveMethod(mixinClass, handlerName, HANDLER_DESC,
                method -> matchesEventHandlerBody(method, eventInternal)) != null;
    }

    private static boolean patchTarget(ClassNode target, String expectedMixin, String handlerSuffix,
                                       String eventInternal, String guardMethodName, String guardDesc,
                                       boolean passFluidState) {
        if (target == null || !TARGET_INTERNAL_NAME.equals(target.name) || target.methods == null) {
            return false;
        }
        boolean patched = false;
        for (MethodNode method : target.methods) {
            if ((method.access & Opcodes.ACC_STATIC) == 0
                    || !FLUID_RENDER_LAYER_DESC.equals(method.desc)
                    || !"getRenderLayer".equals(method.name)) {
                continue;
            }
            if (alreadyGuarded(method, guardMethodName, guardDesc)) {
                continue;
            }
            TailBlock match = findUniqueTailBlock(target, method, expectedMixin, handlerSuffix, eventInternal);
            if (match == null) {
                continue;
            }
            BytecodeInstructions instructions = BytecodeInstructions.of(method);
            AbstractInsnNode anchor = instructions.code()[match.start()];

            InsnList guard = new InsnList();
            if (passFluidState) {
                guard.add(new VarInsnNode(Opcodes.ALOAD, 0));
            }
            guard.add(new MethodInsnNode(Opcodes.INVOKESTATIC, GUARD_INTERNAL, guardMethodName, guardDesc, false));
            guard.add(new JumpInsnNode(Opcodes.IFEQ, match.resume()));

            // insertBefore(anchor) places the guard AFTER any LabelNode preceding anchor,
            // so earlier callbacks jumping to anchor's entry label still execute this guard.
            method.instructions.insertBefore(anchor, guard);
            method.maxStack = Math.max(method.maxStack, passFluidState ? 3 : 2);
            patched = true;
        }
        return patched;
    }

    private static boolean alreadyGuarded(MethodNode method, String guardMethodName, String guardDesc) {
        for (AbstractInsnNode node : method.instructions) {
            if (node instanceof MethodInsnNode call
                    && call.getOpcode() == Opcodes.INVOKESTATIC
                    && GUARD_INTERNAL.equals(call.owner)
                    && guardMethodName.equals(call.name)
                    && guardDesc.equals(call.desc)) {
                return true;
            }
        }
        return false;
    }

    private static TailBlock findUniqueTailBlock(ClassNode owner, MethodNode target, String expectedMixin,
                                                 String handlerSuffix, String eventInternal) {
        BytecodeInstructions instructions = BytecodeInstructions.of(target);
        AbstractInsnNode[] code = instructions.code();
        TailBlock found = null;
        for (int cursor = 0; cursor < code.length; cursor++) {
            TailBlock block = parseTailBlock(instructions, owner.name, cursor);
            if (block == null) {
                continue;
            }
            MethodNode handler = MixinPrimitiveHeadCallback.findMethod(
                    owner, block.invocation().name, block.invocation().desc);
            if (handler != null
                    && MixinHeadCallback.belongsTo(handler, expectedMixin,
                    block.invocation().name.endsWith("$" + handlerSuffix))
                    && matchesEventHandlerBody(handler, eventInternal)) {
                if (found != null || !isolated(target, instructions, block)) {
                    return null;
                }
                found = block;
            }
            cursor = block.end();
        }
        return found;
    }

    private static TailBlock parseTailBlock(BytecodeInstructions instructions, String owner, int start) {
        AbstractInsnNode[] code = instructions.code();
        if (code.length - start < 18) {
            return null;
        }
        if (code[start].getOpcode() != Opcodes.DUP
                || !(code[start + 1] instanceof VarInsnNode retStore)
                || retStore.getOpcode() != Opcodes.ASTORE
                || retStore.var < 1) {
            return null;
        }
        int retLocal = retStore.var;
        List<Predicate<AbstractInsnNode>> cirInit = List.of(
                n -> n instanceof TypeInsnNode t && t.getOpcode() == Opcodes.NEW && CIR.equals(t.desc),
                opcode(Opcodes.DUP),
                n -> n instanceof LdcInsnNode ldc && ldc.cst instanceof String,
                opcode(Opcodes.ICONST_1),
                variable(Opcodes.ALOAD, retLocal),
                member(Opcodes.INVOKESPECIAL, CIR, "<init>", "(Ljava/lang/String;ZLjava/lang/Object;)V"));
        if (!instructions.matches(start + 2, cirInit)) {
            return null;
        }
        if (!(code[start + 8] instanceof VarInsnNode cirStore)
                || cirStore.getOpcode() != Opcodes.ASTORE
                || cirStore.var < 1) {
            return null;
        }
        int cirLocal = cirStore.var;
        int cursor = start + 9;
        if (!variable(Opcodes.ALOAD, 0).test(code[cursor++])
                || !variable(Opcodes.ALOAD, cirLocal).test(code[cursor++])
                || !(code[cursor++] instanceof MethodInsnNode call)
                || call.getOpcode() != Opcodes.INVOKESTATIC
                || !owner.equals(call.owner)
                || !HANDLER_DESC.equals(call.desc)
                || !call.name.startsWith("handler$")
                || !variable(Opcodes.ALOAD, cirLocal).test(code[cursor++])
                || !CANCELLED.test(code[cursor++])
                || !(code[cursor++] instanceof JumpInsnNode branch)
                || branch.getOpcode() != Opcodes.IFEQ
                || !variable(Opcodes.ALOAD, cirLocal).test(code[cursor++])
                || !RETURN_VALUE.test(code[cursor++])) {
            return null;
        }
        if (cursor < code.length && code[cursor] instanceof TypeInsnNode cast
                && cast.getOpcode() == Opcodes.CHECKCAST && RENDER_TYPE.equals(cast.desc)) {
            cursor++;
        }
        if (cursor >= code.length
                || code[cursor].getOpcode() != Opcodes.ARETURN
                || !Integer.valueOf(cursor + 1).equals(instructions.labels().get(branch.label))) {
            return null;
        }
        return new TailBlock(start, cursor, retLocal, cirLocal, branch.label, call);
    }

    static boolean matchesEventHandlerBody(MethodNode handler, String eventInternal) {
        if (handler == null || (handler.access & Opcodes.ACC_STATIC) == 0
                || (handler.access & Opcodes.ACC_SYNCHRONIZED) != 0
                || (handler.tryCatchBlocks != null && !handler.tryCatchBlocks.isEmpty())) {
            return false;
        }
        BytecodeInstructions body = BytecodeInstructions.of(handler);
        if (body.code().length != 21) {
            return false;
        }
        String eventBus = "net/neoforged/bus/api/IEventBus";
        String eventBase = "net/neoforged/bus/api/Event";
        boolean citadel = CITADEL_EVENT_INTERNAL.equals(eventInternal);
        String eventResult = citadel ? "net/neoforged/neoforge/common/util/TriState" : eventInternal + "$Result";
        return body.matches(0, List.of(
                n -> n instanceof TypeInsnNode t && t.getOpcode() == Opcodes.NEW && eventInternal.equals(t.desc),
                opcode(Opcodes.DUP),
                variable(Opcodes.ALOAD, 0),
                variable(Opcodes.ALOAD, 1),
                RETURN_VALUE,
                n -> n instanceof TypeInsnNode t && t.getOpcode() == Opcodes.CHECKCAST && RENDER_TYPE.equals(t.desc),
                member(Opcodes.INVOKESPECIAL, eventInternal, "<init>",
                        "(L" + FLUID_STATE + ";L" + RENDER_TYPE + ";)V"),
                variable(Opcodes.ASTORE, 2),
                member(Opcodes.GETSTATIC, "net/neoforged/neoforge/common/NeoForge",
                        "EVENT_BUS", "L" + eventBus + ";"),
                variable(Opcodes.ALOAD, 2),
                member(Opcodes.INVOKEINTERFACE, eventBus, "post", "(L" + eventBase + ";)L" + eventBase + ";"),
                opcode(Opcodes.POP),
                variable(Opcodes.ALOAD, 2),
                member(Opcodes.INVOKEVIRTUAL, eventInternal, "getResult", "()L" + eventResult + ";")
                        .or(member(Opcodes.INVOKEVIRTUAL, eventBase, "getResult", "()L" + eventResult + ";")),
                member(Opcodes.GETSTATIC, eventResult, citadel ? "TRUE" : "ALLOW", "L" + eventResult + ";"),
                opcode(Opcodes.IF_ACMPNE)))
                && body.jumpsTo(15, 20)
                && body.matches(16, List.of(
                variable(Opcodes.ALOAD, 1),
                variable(Opcodes.ALOAD, 2),
                member(Opcodes.INVOKEVIRTUAL, eventInternal, "getRenderType", "()L" + RENDER_TYPE + ";"),
                member(Opcodes.INVOKEVIRTUAL, CIR, "setReturnValue", "(Ljava/lang/Object;)V")))
                && body.matches(20, List.of(opcode(Opcodes.RETURN)));
    }

    private static boolean isolated(MethodNode target, BytecodeInstructions instructions, TailBlock block) {
        AbstractInsnNode[] code = instructions.code();
        Predicate<LabelNode> entersInterior = label -> {
            Integer index = instructions.labels().get(label);
            return index != null && block.start() < index && index <= block.end();
        };
        for (int i = 0; i < code.length; i++) {
            if (block.start() <= i && i <= block.end()) {
                continue;
            }
            AbstractInsnNode node = code[i];
            if (node instanceof VarInsnNode variable
                    && (variable.var == block.retLocal() || variable.var == block.cirLocal())
                    || node instanceof IincInsnNode increment
                    && (increment.var == block.retLocal() || increment.var == block.cirLocal())
                    || node instanceof JumpInsnNode jump && entersInterior.test(jump.label)
                    || node instanceof TableSwitchInsnNode table && (entersInterior.test(table.dflt)
                    || table.labels.stream().anyMatch(entersInterior))
                    || node instanceof LookupSwitchInsnNode lookup && (entersInterior.test(lookup.dflt)
                    || lookup.labels.stream().anyMatch(entersInterior))) {
                return false;
            }
        }
        return target.tryCatchBlocks == null || target.tryCatchBlocks.stream().noneMatch(handler ->
                entersInterior.test(handler.handler)
                        || instructions.labels().getOrDefault(handler.start, code.length) <= block.end()
                        && instructions.labels().getOrDefault(handler.end, 0) > block.start());
    }
}
