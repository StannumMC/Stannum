package io.github.stannummc.stannum.worldgen;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Post-apply ASM patcher invoked after {@code BeardifierFastMixin} (priority 2000) finishes applying.
 *
 * Prepends an unboxed tri-state emptiness check at instruction 0 of {@code Beardifier#m_207386_}
 * BEFORE Mixin's {@code @At("RETURN")} callbacks (such as {@code YungsApi}'s {@code BeardifierMixin})
 * allocate {@code CallbackInfoReturnable} or box {@code Double.valueOf(0.0D)} on empty chunks.
 */
public final class BeardifierBytecodePatcher {
    public static final String BEARDIFIER_CLASS_NAME = "net.minecraft.world.level.levelgen.Beardifier";
    public static final String COMPUTE_METHOD = "m_207386_";
    public static final String COMPUTE_DESC =
            "(Lnet/minecraft/world/level/levelgen/DensityFunction$FunctionContext;)D";
    public static final String STATE_FIELD = "stannum$emptyState";
    public static final String RESOLVE_METHOD = "stannum$resolveIsEmpty";
    private static final String SETTER_DESC = "(Lit/unimi/dsi/fastutil/objects/ObjectListIterator;)V";
    private static final String YUNGS_ENHANCED_DATA_INTERNAL =
            "com/yungnickyoung/minecraft/yungsapi/world/structure/terrainadaptation/beardifier/EnhancedBeardifierData";

    private BeardifierBytecodePatcher() {}

    public static int patchPostApply(String targetClassName, ClassNode targetClass) {
        if (!BEARDIFIER_CLASS_NAME.equals(targetClassName) || targetClass == null) {
            return 0;
        }
        return patchClassNode(targetClass, COMPUTE_METHOD, COMPUTE_DESC);
    }

    public static int patchClassNode(ClassNode targetClass, String computeName, String computeDesc) {
        if (targetClass == null || targetClass.methods == null || targetClass.fields == null) {
            return 0;
        }
        if (!hasField(targetClass, STATE_FIELD, "B")
                || !hasMethod(targetClass, RESOLVE_METHOD, "()Z")) {
            return 0;
        }
        MethodNode compute = findMethod(targetClass, computeName, computeDesc);
        if (compute == null || compute.instructions == null || compute.instructions.size() == 0) {
            return 0;
        }
        if (!isSafeComputeBody(targetClass, compute)) {
            return 0;
        }

        patchEnhancedIteratorSetter(targetClass, "setEnhancedRigidIterator");
        patchEnhancedIteratorSetter(targetClass, "setEnhancedJunctionIterator");
        prependZeroBoxingFastPath(targetClass, compute);
        return 1;
    }

    private static boolean isSafeComputeBody(ClassNode ownerNode, MethodNode compute) {
        boolean hasYungsInterface = ownerNode.interfaces != null
                && ownerNode.interfaces.contains(YUNGS_ENHANCED_DATA_INTERNAL);
        for (AbstractInsnNode insn = compute.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (!(insn instanceof MethodInsnNode call)) {
                continue;
            }
            if (RESOLVE_METHOD.equals(call.name)) {
                // Already patched.
                return false;
            }
            if (call.owner.equals(ownerNode.name)) {
                if (call.name.indexOf('$') >= 0) {
                    // Only YungsApi's known @Inject(RETURN) handler is understood by BeardifierEmptyCheck.
                    if (!hasYungsInterface || !call.name.contains("yungsapi_calculateDensity")) {
                        return false;
                    }
                }
                continue;
            }
            if (!isKnownSafeExternalOwner(call.owner)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isKnownSafeExternalOwner(String owner) {
        return owner.startsWith("net/minecraft/")
                || owner.startsWith("it/unimi/dsi/fastutil/")
                || owner.startsWith("java/lang/")
                || owner.startsWith("org/spongepowered/asm/mixin/")
                || owner.startsWith("com/yungnickyoung/minecraft/yungsapi/");
    }

    private static void patchEnhancedIteratorSetter(ClassNode ownerNode, String setterName) {
        MethodNode setter = findMethod(ownerNode, setterName, SETTER_DESC);
        if (setter == null || setter.instructions == null || setter.instructions.size() == 0) {
            return;
        }
        InsnList reset = new InsnList();
        reset.add(new VarInsnNode(Opcodes.ALOAD, 0));
        reset.add(new InsnNode(Opcodes.ICONST_0));
        reset.add(new FieldInsnNode(Opcodes.PUTFIELD, ownerNode.name, STATE_FIELD, "B"));
        setter.instructions.insert(reset);
        setter.maxStack = Math.max(setter.maxStack, 2);
    }

    private static void prependZeroBoxingFastPath(ClassNode ownerNode, MethodNode compute) {
        boolean expandedFrames = usesExpandedFrames(compute);
        Object[] entryLocals = expandedFrames ? buildEntryLocals(ownerNode.name, compute.desc) : null;

        LabelNode initLabel = new LabelNode();
        LabelNode zeroLabel = new LabelNode();
        LabelNode fullLabel = new LabelNode();

        InsnList prologue = new InsnList();
        // Fast check on calls 2..N: if (this.stannum$emptyState != 0)
        prologue.add(new VarInsnNode(Opcodes.ALOAD, 0));
        prologue.add(new FieldInsnNode(Opcodes.GETFIELD, ownerNode.name, STATE_FIELD, "B"));
        prologue.add(new JumpInsnNode(Opcodes.IFEQ, initLabel));

        prologue.add(new VarInsnNode(Opcodes.ALOAD, 0));
        prologue.add(new FieldInsnNode(Opcodes.GETFIELD, ownerNode.name, STATE_FIELD, "B"));
        prologue.add(new InsnNode(Opcodes.ICONST_1));
        prologue.add(new JumpInsnNode(Opcodes.IF_ICMPEQ, zeroLabel));
        prologue.add(new JumpInsnNode(Opcodes.GOTO, fullLabel));

        // First call on chunk (state == 0): lazily evaluate vanilla + YungsApi iterators once.
        prologue.add(initLabel);
        prologue.add(createEntryFrame(expandedFrames, entryLocals));
        prologue.add(new VarInsnNode(Opcodes.ALOAD, 0));
        prologue.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, ownerNode.name, RESOLVE_METHOD, "()Z", false));
        prologue.add(new JumpInsnNode(Opcodes.IFEQ, fullLabel));

        prologue.add(zeroLabel);
        prologue.add(createEntryFrame(expandedFrames, entryLocals));
        prologue.add(new InsnNode(Opcodes.DCONST_0));
        prologue.add(new InsnNode(Opcodes.DRETURN));

        prologue.add(fullLabel);
        prologue.add(createEntryFrame(expandedFrames, entryLocals));

        compute.instructions.insert(prologue);
        compute.maxStack = Math.max(compute.maxStack, 2);
    }

    private static boolean usesExpandedFrames(MethodNode method) {
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof FrameNode frame) {
                return frame.type == Opcodes.F_NEW;
            }
        }
        return false;
    }

    private static FrameNode createEntryFrame(boolean expandedFrames, Object[] entryLocals) {
        if (expandedFrames) {
            return new FrameNode(Opcodes.F_NEW, entryLocals.length, entryLocals, 0, new Object[0]);
        }
        return new FrameNode(Opcodes.F_SAME, 0, null, 0, null);
    }

    private static Object[] buildEntryLocals(String ownerInternal, String methodDesc) {
        Type[] argTypes = Type.getArgumentTypes(methodDesc);
        Object[] locals = new Object[1 + argTypes.length];
        locals[0] = ownerInternal;
        for (int i = 0; i < argTypes.length; i++) {
            locals[1 + i] = toFrameType(argTypes[i]);
        }
        return locals;
    }

    private static Object toFrameType(Type type) {
        return switch (type.getSort()) {
            case Type.BOOLEAN, Type.CHAR, Type.BYTE, Type.SHORT, Type.INT -> Opcodes.INTEGER;
            case Type.FLOAT -> Opcodes.FLOAT;
            case Type.LONG -> Opcodes.LONG;
            case Type.DOUBLE -> Opcodes.DOUBLE;
            case Type.ARRAY, Type.OBJECT -> type.getInternalName();
            default -> throw new IllegalArgumentException("Unsupported frame arg type: " + type);
        };
    }

    private static boolean hasField(ClassNode node, String name, String desc) {
        for (FieldNode field : node.fields) {
            if (field.name.equals(name) && field.desc.equals(desc)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMethod(ClassNode node, String name, String desc) {
        return findMethod(node, name, desc) != null;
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
