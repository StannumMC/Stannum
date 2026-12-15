package io.github.stannummc.stannum.compat.eclipticseasons;

import io.github.stannummc.stannum.compat.MixinHeadCallback;
import io.github.stannummc.stannum.compat.MixinPrimitiveHeadCallback;
import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.engine.BytecodeInstructions;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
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
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Post-apply ASM patcher for {@code EclipticSeasonsModelMixin} (0.10.x {@code ModelManager})
 * and {@code EclipticSeasonsExtraModelMixin} (0.15.x {@code ExtraModelManager}).
 *
 * <p>Replaces cancellable {@code CallbackInfoReturnable} HEAD injections on chunk-meshing hot methods
 * ({@code shouldCutoutMipped}, {@code cancelTop}, {@code findModel}, {@code shouldRenderedWithSnowInside},
 * {@code shouldBlockAsSnowyState}) with direct zero-allocation returns while keeping identical fallback
 * semantics when seasonal snow or Spring flowers are active.
 */
public final class EclipticModelBytecodePatcher {
    public static final String PROPERTY = "stannum.eclipticFastModelsDirect";

    private static final String MODEL_MANAGER = "com/teamtea/eclipticseasons/client/core/ModelManager";
    private static final String EXTRA_MODEL_MANAGER = "com/teamtea/eclipticseasons/client/core/ExtraModelManager";
    private static final String MODEL_MIXIN = "io.github.stannummc.stannum.mixin.eclipticseasons.EclipticSeasonsModelMixin";
    private static final String EXTRA_MODEL_MIXIN =
            "io.github.stannummc.stannum.mixin.eclipticseasons.EclipticSeasonsExtraModelMixin";
    private static final String SELF_INTERNAL = "io/github/stannummc/stannum/compat/eclipticseasons/EclipticModelBytecodePatcher";

    private static final String CUTOUT_MIPPED_DESC = "(Lnet/minecraft/world/level/block/state/BlockState;)Z";
    private static final String CANCEL_TOP_DESC =
            "(Lnet/minecraft/client/resources/model/BakedModel;"
                    + "Lnet/minecraft/world/level/BlockAndTintGetter;"
                    + "Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/core/BlockPos;"
                    + "Lnet/minecraft/core/Direction;"
                    + "Lnet/minecraft/util/RandomSource;J"
                    + "Ljava/util/List;)Ljava/util/List;";
    private static final String FIND_MODEL_DESC =
            "(Lnet/minecraft/world/level/BlockAndTintGetter;"
                    + "Lnet/minecraft/core/BlockPos;"
                    + "Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/util/RandomSource;)Lnet/minecraft/client/resources/model/BakedModel;";

    private static final String EXTRA_SNOW_INSIDE_DESC =
            "(Lnet/minecraft/world/level/BlockAndTintGetter;"
                    + "Lnet/minecraft/core/BlockPos;"
                    + "Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/core/BlockPos$MutableBlockPos;)"
                    + "Lnet/minecraft/client/resources/model/BakedModel;";
    private static final String EXTRA_SNOWY_STATE_DESC =
            "(Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/world/level/BlockAndTintGetter;"
                    + "Lnet/minecraft/core/BlockPos$MutableBlockPos;)"
                    + "Lnet/minecraft/world/level/block/state/BlockState;";

    private static final String HELPER_CUTOUT = "stannum$shouldReturnFalseCutoutMipped";
    private static final String HELPER_CUTOUT_DESC = "()Z";
    private static final String HELPER_CANCEL_TOP = "stannum$shouldReturnQuadsCancelTop";
    private static final String HELPER_CANCEL_TOP_DESC = "(Lnet/minecraft/client/resources/model/BakedModel;)Z";
    private static final String HELPER_FIND_MODEL = "stannum$shouldReturnNullFindModel";
    private static final String HELPER_FIND_MODEL_DESC =
            "(Lnet/minecraft/world/level/BlockAndTintGetter;"
                    + "Lnet/minecraft/core/BlockPos;"
                    + "Lnet/minecraft/world/level/block/state/BlockState;)Z";

    private static final String CI = MixinHeadCallback.CI;
    private static final String CIR = MixinHeadCallback.CIR;

    private static final List<Predicate<AbstractInsnNode>> CIR_ALLOCATION = List.of(
            node -> node instanceof TypeInsnNode type && node.getOpcode() == Opcodes.NEW && CIR.equals(type.desc),
            BytecodeInstructions.opcode(Opcodes.DUP),
            node -> node instanceof LdcInsnNode ldc && ldc.cst instanceof String,
            BytecodeInstructions.opcode(Opcodes.ICONST_1),
            BytecodeInstructions.member(Opcodes.INVOKESPECIAL, CIR, "<init>", "(Ljava/lang/String;Z)V"));

    private static final Predicate<AbstractInsnNode> CANCELLED =
            BytecodeInstructions.member(Opcodes.INVOKEVIRTUAL, CI, "isCancelled", "()Z")
                    .or(BytecodeInstructions.member(Opcodes.INVOKEVIRTUAL, CIR, "isCancelled", "()Z"));
    private static final Predicate<AbstractInsnNode> RETURN_VALUE =
            BytecodeInstructions.member(Opcodes.INVOKEVIRTUAL, CIR, "getReturnValue", "()Ljava/lang/Object;");

    private static volatile boolean extraModelDisabled;

    private record RefBlock(int start, int end, int local, LabelNode resume, MethodInsnNode invocation) {}

    private record RefMatch(AbstractInsnNode allocation, AbstractInsnNode last, LabelNode resume) {
        void replace(MethodNode target, InsnList replacement) {
            target.instructions.insertBefore(allocation, replacement);
            for (AbstractInsnNode node = allocation; ; ) {
                AbstractInsnNode next = node.getNext();
                if (node.getOpcode() >= 0 || node instanceof FrameNode) {
                    target.instructions.remove(node);
                }
                if (node == last) {
                    return;
                }
                node = next;
            }
        }
    }

    private EclipticModelBytecodePatcher() {}

    public static boolean isEnabled() {
        return Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));
    }

    /** Runtime helper invoked by patched 0.15.x {@code ExtraModelManager} methods. */
    public static boolean shouldSkipExtraSnow() {
        if (extraModelDisabled) {
            return false;
        }
        try {
            return EclipticSeasonsCompat.isReady() && !EclipticSeasonsCompat.isSnowyWinter();
        } catch (Throwable failure) {
            extraModelDisabled = true;
            OptimizationWarnings.fallback("EclipticModelBytecodePatcher", "ExtraModelManager", failure);
            return false;
        }
    }

    /**
     * Patches every matching cancellable HEAD callback on {@code ModelManager} (0.10.x, up to 3 methods)
     * or {@code ExtraModelManager} (0.15.x, up to 2 methods).
     */
    public static int patch(ClassNode target) {
        if (!isEnabled() || target == null || target.methods == null) {
            return 0;
        }
        if (MODEL_MANAGER.equals(target.name)) {
            int patched = 0;
            patched += safePatch(MODEL_MANAGER, "shouldCutoutMipped", () -> patchCutoutMipped(target));
            patched += safePatch(MODEL_MANAGER, "cancelTop", () -> patchCancelTop(target));
            patched += safePatch(MODEL_MANAGER, "findModel", () -> patchFindModel(target));
            return patched;
        }
        if (EXTRA_MODEL_MANAGER.equals(target.name)) {
            int patched = 0;
            patched += safePatch(EXTRA_MODEL_MANAGER, "shouldRenderedWithSnowInside",
                    () -> patchExtraSnowInside(target));
            patched += safePatch(EXTRA_MODEL_MANAGER, "shouldBlockAsSnowyState",
                    () -> patchExtraSnowyState(target));
            return patched;
        }
        return 0;
    }

    private static int safePatch(String owner, String methodName, BooleanSupplier step) {
        try {
            return step.getAsBoolean() ? 1 : 0;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("EclipticModelBytecodePatcher", owner + "." + methodName, failure);
            return 0;
        }
    }

    private static boolean patchCutoutMipped(ClassNode target) {
        if (!hasStaticMethod(target, HELPER_CUTOUT, HELPER_CUTOUT_DESC)) {
            return false;
        }
        MethodNode method = MixinPrimitiveHeadCallback.findMethod(target, "shouldCutoutMipped", CUTOUT_MIPPED_DESC);
        if (method == null || (method.access & Opcodes.ACC_STATIC) == 0) {
            return false;
        }
        var callback = MixinPrimitiveHeadCallback.findUnique(target, method, (call, handler) ->
                MixinHeadCallback.belongsTo(handler, MODEL_MIXIN, call.name.endsWith("$stannum$fastCutoutMipped")));
        if (callback == null) {
            return false;
        }
        InsnList replacement = new InsnList();
        replacement.add(new MethodInsnNode(Opcodes.INVOKESTATIC, MODEL_MANAGER,
                HELPER_CUTOUT, HELPER_CUTOUT_DESC, false));
        replacement.add(new JumpInsnNode(Opcodes.IFEQ, callback.resume()));
        replacement.add(new InsnNode(Opcodes.ICONST_0));
        replacement.add(new InsnNode(Opcodes.IRETURN));
        callback.replace(method, replacement);
        method.maxStack = Math.max(method.maxStack, 2);
        return true;
    }

    private static boolean patchCancelTop(ClassNode target) {
        if (!hasStaticMethod(target, HELPER_CANCEL_TOP, HELPER_CANCEL_TOP_DESC)) {
            return false;
        }
        MethodNode method = MixinPrimitiveHeadCallback.findMethod(target, "cancelTop", CANCEL_TOP_DESC);
        if (method == null || (method.access & Opcodes.ACC_STATIC) == 0) {
            return false;
        }
        RefMatch callback = findUniqueStaticRefHeadCallback(target, method, (call, handler) ->
                MixinHeadCallback.belongsTo(handler, MODEL_MIXIN, call.name.endsWith("$stannum$fastCancelTop")));
        if (callback == null) {
            return false;
        }
        // Parameter slots: 0=model, 1=getter, 2=state, 3=pos, 4=dir, 5=rand, 6-7=long seed, 8=List quads.
        InsnList replacement = new InsnList();
        replacement.add(new VarInsnNode(Opcodes.ALOAD, 0));
        replacement.add(new MethodInsnNode(Opcodes.INVOKESTATIC, MODEL_MANAGER,
                HELPER_CANCEL_TOP, HELPER_CANCEL_TOP_DESC, false));
        replacement.add(new JumpInsnNode(Opcodes.IFEQ, callback.resume()));
        replacement.add(new VarInsnNode(Opcodes.ALOAD, 8));
        replacement.add(new InsnNode(Opcodes.ARETURN));
        callback.replace(method, replacement);
        method.maxStack = Math.max(method.maxStack, 2);
        return true;
    }

    private static boolean patchFindModel(ClassNode target) {
        if (!hasStaticMethod(target, HELPER_FIND_MODEL, HELPER_FIND_MODEL_DESC)) {
            return false;
        }
        MethodNode method = MixinPrimitiveHeadCallback.findMethod(target, "findModel", FIND_MODEL_DESC);
        if (method == null || (method.access & Opcodes.ACC_STATIC) == 0) {
            return false;
        }
        RefMatch callback = findUniqueStaticRefHeadCallback(target, method, (call, handler) ->
                MixinHeadCallback.belongsTo(handler, MODEL_MIXIN, call.name.endsWith("$stannum$fastFindModel")));
        if (callback == null) {
            return false;
        }
        InsnList replacement = new InsnList();
        replacement.add(new VarInsnNode(Opcodes.ALOAD, 0));
        replacement.add(new VarInsnNode(Opcodes.ALOAD, 1));
        replacement.add(new VarInsnNode(Opcodes.ALOAD, 2));
        replacement.add(new MethodInsnNode(Opcodes.INVOKESTATIC, MODEL_MANAGER,
                HELPER_FIND_MODEL, HELPER_FIND_MODEL_DESC, false));
        replacement.add(new JumpInsnNode(Opcodes.IFEQ, callback.resume()));
        replacement.add(new InsnNode(Opcodes.ACONST_NULL));
        replacement.add(new InsnNode(Opcodes.ARETURN));
        callback.replace(method, replacement);
        method.maxStack = Math.max(method.maxStack, 3);
        return true;
    }

    private static boolean patchExtraSnowInside(ClassNode target) {
        MethodNode method = MixinPrimitiveHeadCallback.findMethod(
                target, "shouldRenderedWithSnowInside", EXTRA_SNOW_INSIDE_DESC);
        if (method == null || (method.access & Opcodes.ACC_STATIC) == 0) {
            return false;
        }
        RefMatch callback = findUniqueStaticRefHeadCallback(target, method, (call, handler) ->
                MixinHeadCallback.belongsTo(handler, EXTRA_MODEL_MIXIN,
                        call.name.endsWith("$stannum$fastSkipSnowInside")));
        if (callback == null) {
            return false;
        }
        InsnList replacement = new InsnList();
        replacement.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SELF_INTERNAL,
                "shouldSkipExtraSnow", "()Z", false));
        replacement.add(new JumpInsnNode(Opcodes.IFEQ, callback.resume()));
        replacement.add(new InsnNode(Opcodes.ACONST_NULL));
        replacement.add(new InsnNode(Opcodes.ARETURN));
        callback.replace(method, replacement);
        method.maxStack = Math.max(method.maxStack, 2);
        return true;
    }

    private static boolean patchExtraSnowyState(ClassNode target) {
        MethodNode method = MixinPrimitiveHeadCallback.findMethod(
                target, "shouldBlockAsSnowyState", EXTRA_SNOWY_STATE_DESC);
        if (method == null || (method.access & Opcodes.ACC_STATIC) == 0) {
            return false;
        }
        RefMatch callback = findUniqueStaticRefHeadCallback(target, method, (call, handler) ->
                MixinHeadCallback.belongsTo(handler, EXTRA_MODEL_MIXIN,
                        call.name.endsWith("$stannum$fastSkipSnowyState")));
        if (callback == null) {
            return false;
        }
        InsnList replacement = new InsnList();
        replacement.add(new MethodInsnNode(Opcodes.INVOKESTATIC, SELF_INTERNAL,
                "shouldSkipExtraSnow", "()Z", false));
        replacement.add(new JumpInsnNode(Opcodes.IFEQ, callback.resume()));
        replacement.add(new VarInsnNode(Opcodes.ALOAD, 0));
        replacement.add(new InsnNode(Opcodes.ARETURN));
        callback.replace(method, replacement);
        method.maxStack = Math.max(method.maxStack, 2);
        return true;
    }

    private static boolean hasStaticMethod(ClassNode owner, String name, String desc) {
        MethodNode method = MixinPrimitiveHeadCallback.findMethod(owner, name, desc);
        return method != null && (method.access & Opcodes.ACC_STATIC) != 0;
    }

    private static RefMatch findUniqueStaticRefHeadCallback(ClassNode owner, MethodNode target,
                                                            BiPredicate<MethodInsnNode, MethodNode> accepts) {
        if (owner == null || target == null || target.instructions == null || target.instructions.size() == 0
                || (target.access & Opcodes.ACC_STATIC) == 0) {
            return null;
        }
        Type returnType = Type.getReturnType(target.desc);
        if (returnType.getSort() != Type.OBJECT && returnType.getSort() != Type.ARRAY) {
            return null;
        }
        Type[] argTypes = Type.getArgumentTypes(target.desc);
        String callbackDesc = MixinHeadCallback.handlerDescriptor(target.desc);
        String returnInternal = returnType.getInternalName();
        BytecodeInstructions instructions = BytecodeInstructions.of(target);
        AbstractInsnNode[] code = instructions.code();

        RefMatch result = null;
        for (int cursor = 0; cursor < code.length; cursor++) {
            RefBlock block = parseStaticRefBlock(instructions, owner.name, cursor, argTypes,
                    callbackDesc, returnInternal);
            if (block == null) {
                continue;
            }
            MethodInsnNode invocation = block.invocation();
            MethodNode handler = MixinPrimitiveHeadCallback.findMethod(owner, invocation.name, invocation.desc);
            if (handler != null && accepts.test(invocation, handler)) {
                if (result != null || !isolated(target, instructions, block)) {
                    return null;
                }
                result = new RefMatch(code[block.start()], code[block.end()], block.resume());
            }
            cursor = block.end();
        }
        return result;
    }

    private static RefBlock parseStaticRefBlock(BytecodeInstructions instructions, String owner, int start,
                                                Type[] argTypes, String callbackDesc, String returnInternal) {
        AbstractInsnNode[] code = instructions.code();
        int minLength = 6 + argTypes.length + 9;
        if (code.length - start < minLength || !instructions.matches(start, CIR_ALLOCATION)
                || !(code[start + 5] instanceof VarInsnNode store)
                || store.getOpcode() != Opcodes.ASTORE) {
            return null;
        }
        int paramSlots = 0;
        for (Type argType : argTypes) {
            paramSlots += argType.getSize();
        }
        if (store.var < paramSlots) {
            return null;
        }
        int cursor = start + 6;
        int slot = 0;
        for (Type argType : argTypes) {
            if (!varLoad(code[cursor++], argType.getOpcode(Opcodes.ILOAD), slot)) {
                return null;
            }
            slot += argType.getSize();
        }
        if (!varLoad(code[cursor++], Opcodes.ALOAD, store.var)
                || !(code[cursor++] instanceof MethodInsnNode call)
                || call.getOpcode() != Opcodes.INVOKESTATIC
                || !owner.equals(call.owner)
                || !callbackDesc.equals(call.desc)
                || !call.name.startsWith("handler$")
                || !varLoad(code[cursor++], Opcodes.ALOAD, store.var)
                || !CANCELLED.test(code[cursor++])
                || !(code[cursor++] instanceof JumpInsnNode branch)
                || branch.getOpcode() != Opcodes.IFEQ
                || !varLoad(code[cursor++], Opcodes.ALOAD, store.var)
                || !RETURN_VALUE.test(code[cursor++])) {
            return null;
        }
        if (cursor < code.length && code[cursor] instanceof TypeInsnNode cast
                && cast.getOpcode() == Opcodes.CHECKCAST && returnInternal.equals(cast.desc)) {
            cursor++;
        }
        if (cursor >= code.length || code[cursor].getOpcode() != Opcodes.ARETURN
                || !Integer.valueOf(cursor + 1).equals(instructions.labels().get(branch.label))) {
            return null;
        }
        return new RefBlock(start, cursor, store.var, branch.label, call);
    }

    private static boolean varLoad(AbstractInsnNode node, int expectedOpcode, int expectedSlot) {
        return node instanceof VarInsnNode variable
                && variable.getOpcode() == expectedOpcode
                && variable.var == expectedSlot;
    }

    private static boolean isolated(MethodNode target, BytecodeInstructions instructions, RefBlock block) {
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
            if (node instanceof VarInsnNode variable && variable.var == block.local()
                    || node instanceof IincInsnNode increment && increment.var == block.local()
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

    static void resetForTest() {
        extraModelDisabled = false;
    }
}
