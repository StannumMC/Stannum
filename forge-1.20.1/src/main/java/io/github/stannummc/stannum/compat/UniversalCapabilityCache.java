package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import net.minecraft.core.Direction;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Skips unrelated requests for providers with fixed capability keys and a verified empty miss path. */
public final class UniversalCapabilityCache {
    static final String CAP = "net/minecraftforge/common/capabilities/Capability";
    static final String OPTIONAL = "net/minecraftforge/common/util/LazyOptional";
    static final String CAP_DESC = "L" + CAP + ";";
    static final String OPTIONAL_DESC = "L" + OPTIONAL + ";";
    static final String SUPPLIER_DESC = "Lnet/minecraftforge/common/util/NonNullSupplier;";
    static final String GET_CAP_DESC = "(" + CAP_DESC + "Lnet/minecraft/core/Direction;)" + OPTIONAL_DESC;
    static final String GET_CAP_1_DESC = "(" + CAP_DESC + ")" + OPTIONAL_DESC;
    private static final String REGISTER_CAPS_DESC =
            "(Lnet/minecraftforge/common/capabilities/RegisterCapabilitiesEvent;)V";

    private static final ClassValue<Ownership> OWNERSHIP = new ClassValue<>() {
        @Override
        protected Ownership computeValue(Class<?> type) {
            return findOwnership(type);
        }
    };

    private UniversalCapabilityCache() {}

    public static <T> LazyOptional<T> query(ICapabilityProvider provider, Capability<T> requested, Direction side) {
        if (canSkip(provider.getClass(), requested)) {
            return LazyOptional.empty();
        }
        return provider.getCapability(requested, side);
    }

    static boolean canSkip(Class<?> providerType, Capability<?> requested) {
        return OWNERSHIP.get(providerType).rejects(requested);
    }

    static Field findCapabilityField(Class<?> type) {
        OwnedField[] fields = OWNERSHIP.get(type).fields;
        return fields.length == 1 ? fields[0].field : null;
    }

    private static Ownership findOwnership(Class<?> type) {
        ClassLoader loader = type.getClassLoader();
        if (loader == null) {
            return Ownership.UNKNOWN;
        }
        try {
            List<FieldInsnNode> references = resolveOwnedFieldInsns(type, loader);
            if (references.isEmpty()) {
                return Ownership.UNKNOWN;
            }
            OwnedField[] fields = new OwnedField[references.size()];
            for (int i = 0; i < fields.length; i++) {
                FieldInsnNode reference = references.get(i);
                Class<?> declaringClass = Class.forName(reference.owner.replace('/', '.'), false, loader);
                Field field = declaringClass.getDeclaredField(reference.name);
                int modifiers = field.getModifiers();
                if (field.getType() != Capability.class || !Modifier.isStatic(modifiers) || !field.trySetAccessible()) {
                    return Ownership.UNKNOWN;
                }
                boolean canProveStable = fields.length == 1 || Modifier.isPrivate(modifiers);
                if (!Modifier.isFinal(modifiers) && (!canProveStable
                        || !isEffectivelyFinalCapabilityField(loader, reference.owner, reference.name))) {
                    return Ownership.UNKNOWN;
                }
                fields[i] = new OwnedField(field);
            }
            return new Ownership(fields);
        } catch (IOException | ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            OptimizationWarnings.fallback("universalCapabilityCache", type.getName(), unavailable);
            return Ownership.UNKNOWN;
        }
    }

    private static List<FieldInsnNode> resolveOwnedFieldInsns(Class<?> type, ClassLoader loader) throws IOException {
        Class<?> cursor = type;
        while (cursor != null && cursor != Object.class) {
            String owner = cursor.getName().replace('.', '/');
            ClassNode node = readClassNode(loader, owner);
            if (node == null) {
                return List.of();
            }
            MethodNode twoArg = findMethod(node, "getCapability", GET_CAP_DESC);
            if (twoArg == null) {
                cursor = cursor.getSuperclass();
                continue;
            }
            if (!hasOrdinaryBody(twoArg)) {
                return List.of();
            }
            BytecodeInstructions indexed = indexInstructions(twoArg.instructions);
            AbstractInsnNode[] code = indexed.code();
            if (isSuperTwoArgDelegation(code, node.superName)) {
                cursor = cursor.getSuperclass();
                continue;
            }
            String oneArgTargetOwner = selfOneArgDelegationOwner(code, owner);
            if (oneArgTargetOwner != null) {
                return resolveOneArgCapabilityFields(type, loader, oneArgTargetOwner, code[2].getOpcode());
            }
            return matchOwnedFields(indexed, owner);
        }
        return List.of();
    }

    private static List<FieldInsnNode> resolveOneArgCapabilityFields(
            Class<?> concreteType, ClassLoader loader, String targetOwner, int invokeOpcode) throws IOException {
        if (invokeOpcode == Opcodes.INVOKESPECIAL) {
            ClassNode node = readClassNode(loader, targetOwner);
            if (node == null) {
                return List.of();
            }
            MethodNode oneArg = findMethod(node, "getCapability", GET_CAP_1_DESC);
            if (oneArg == null || !hasOrdinaryBody(oneArg)) {
                return List.of();
            }
            return matchOwnedFields(indexInstructions(oneArg.instructions), targetOwner);
        }
        Class<?> cursor = concreteType;
        while (cursor != null && cursor != Object.class) {
            String owner = cursor.getName().replace('.', '/');
            ClassNode node = readClassNode(loader, owner);
            if (node == null) {
                return List.of();
            }
            MethodNode oneArg = findMethod(node, "getCapability", GET_CAP_1_DESC);
            if (oneArg != null) {
                return hasOrdinaryBody(oneArg) ? matchOwnedFields(indexInstructions(oneArg.instructions), owner) : List.of();
            }
            cursor = cursor.getSuperclass();
        }
        return List.of();
    }

    private static boolean hasOrdinaryBody(MethodNode method) {
        return (method.access & (Opcodes.ACC_SYNCHRONIZED | Opcodes.ACC_NATIVE | Opcodes.ACC_ABSTRACT)) == 0
                && (method.tryCatchBlocks == null || method.tryCatchBlocks.isEmpty());
    }

    private static List<FieldInsnNode> matchOwnedFields(BytecodeInstructions indexed, String owner) {
        FieldInsnNode single = directCapabilityField(indexed.code(), indexed.labels(), owner);
        if (single != null) {
            return List.of(single);
        }
        var comparisons = matchEmptyMissPath(indexed);
        if (comparisons.size() > 1) {
            return comparisons;
        }
        var optionalChain = matchOrEmptyChain(indexed, owner);
        return optionalChain.size() > 1 ? optionalChain : List.of();
    }

    /** Follow the branch taken when no key matches. Matching requests still execute the entire original method. */
    private static List<FieldInsnNode> matchEmptyMissPath(BytecodeInstructions indexed) {
        AbstractInsnNode[] code = indexed.code();
        if (code.length < 8 || !(code[2] instanceof JumpInsnNode)) {
            return List.of();
        }
        Map<FieldReference, FieldInsnNode> fields = new LinkedHashMap<>();
        int at = 0;
        while (at + 2 < code.length && code[at + 2] instanceof JumpInsnNode branch) {
            FieldInsnNode field;
            if (aload(code[at], 1) && isCapGetStatic(code[at + 1])) {
                field = (FieldInsnNode) code[at + 1];
            } else if (isCapGetStatic(code[at]) && aload(code[at + 1], 1)) {
                field = (FieldInsnNode) code[at];
            } else {
                break;
            }
            Integer target = indexed.labels().get(branch.label);
            if (target == null || target <= at + 2 || target >= code.length) {
                return List.of();
            }
            if (branch.getOpcode() == Opcodes.IF_ACMPNE) {
                at = target;
            } else if (branch.getOpcode() == Opcodes.IF_ACMPEQ) {
                at += 3;
            } else {
                return List.of();
            }
            fields.putIfAbsent(new FieldReference(field.owner, field.name), field);
        }
        if (at + 1 >= code.length
                || !call(code[at], Opcodes.INVOKESTATIC, OPTIONAL, "empty", "()" + OPTIONAL_DESC)) {
            return List.of();
        }
        return returnsOptional(indexed, at + 1) ? List.copyOf(fields.values()) : List.of();
    }

    /** Follows Java's local-variable orEmpty/isPresent chain without evaluating suppliers. */
    private static List<FieldInsnNode> matchOrEmptyChain(BytecodeInstructions indexed, String owner) {
        AbstractInsnNode[] code = indexed.code();
        if (code.length < 10 || !isCapGetStatic(code[0]) || !aload(code[1], 1)) {
            return List.of();
        }
        Map<FieldReference, FieldInsnNode> fields = new LinkedHashMap<>();
        int at = 0;
        while (at + 3 < code.length && isCapGetStatic(code[at]) && aload(code[at + 1], 1)) {
            FieldInsnNode field = (FieldInsnNode) code[at];
            fields.putIfAbsent(new FieldReference(field.owner, field.name), field);
            int next = afterOptionalValue(code, at + 2, owner);
            if (next < 0 || next + 1 >= code.length
                    || !call(code[next], Opcodes.INVOKEVIRTUAL, CAP, "orEmpty",
                            "(" + CAP_DESC + OPTIONAL_DESC + ")" + OPTIONAL_DESC)) {
                return List.of();
            }
            next++;
            if (returnsOptional(indexed, next)) {
                return List.copyOf(fields.values());
            }
            if (next + 3 >= code.length || !(code[next] instanceof VarInsnNode store)
                    || store.getOpcode() != Opcodes.ASTORE || store.var < 2
                    || !aload(code[next + 1], store.var)
                    || !call(code[next + 2], Opcodes.INVOKEVIRTUAL, OPTIONAL, "isPresent", "()Z")
                    || !(code[next + 3] instanceof JumpInsnNode branch)) {
                return List.of();
            }
            Integer target = indexed.labels().get(branch.label);
            if (target == null || target <= next + 3 || target >= code.length) {
                return List.of();
            }
            int present;
            if (branch.getOpcode() == Opcodes.IFEQ) {
                present = next + 4;
                at = target;
            } else if (branch.getOpcode() == Opcodes.IFNE) {
                present = target;
                at = next + 4;
            } else {
                return List.of();
            }
            if (!aload(code[present], store.var) || !returnsOptional(indexed, present + 1)) {
                return List.of();
            }
        }
        return List.of();
    }

    private static int afterOptionalValue(AbstractInsnNode[] code, int at, String owner) {
        boolean receiver = aload(code[at], 0);
        if (receiver) {
            at++;
            if (code[at] instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETFIELD
                    && field.owner.equals(owner) && field.desc.equals(OPTIONAL_DESC)) {
                return at + 1;
            }
        }
        String expectedSupplier = (receiver ? "(L" + owner + ";)" : "()") + SUPPLIER_DESC;
        if (at + 1 < code.length && code[at] instanceof InvokeDynamicInsnNode lambda
                && lambda.bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory")
                && lambda.bsm.getName().equals("metafactory") && lambda.desc.equals(expectedSupplier)
                && call(code[at + 1], Opcodes.INVOKESTATIC, OPTIONAL, "of", "(" + SUPPLIER_DESC + ")" + OPTIONAL_DESC)) {
            return at + 2;
        }
        return -1;
    }

    private static boolean returnsOptional(BytecodeInstructions indexed, int at) {
        AbstractInsnNode[] code = indexed.code();
        if (at >= code.length) {
            return false;
        }
        AbstractInsnNode exit = code[at];
        if (exit instanceof JumpInsnNode jump && jump.getOpcode() == Opcodes.GOTO) {
            Integer target = indexed.labels().get(jump.label);
            if (target == null || target <= at || target >= code.length) {
                return false;
            }
            exit = code[target];
        }
        return exit.getOpcode() == Opcodes.ARETURN;
    }

    private record FieldReference(String owner, String name) {}

    private static boolean isSuperTwoArgDelegation(AbstractInsnNode[] code, String superOwner) {
        return superOwner != null
                && code.length == 5
                && aload(code[0], 0)
                && aload(code[1], 1)
                && aload(code[2], 2)
                && call(code[3], Opcodes.INVOKESPECIAL, superOwner, "getCapability", GET_CAP_DESC)
                && code[4].getOpcode() == Opcodes.ARETURN;
    }

    static String selfOneArgDelegationOwner(AbstractInsnNode[] code, String owner) {
        if (code.length == 4
                && aload(code[0], 0)
                && aload(code[1], 1)
                && code[2] instanceof MethodInsnNode call
                && (call.getOpcode() == Opcodes.INVOKEVIRTUAL || call.getOpcode() == Opcodes.INVOKESPECIAL)
                && call.owner.equals(owner)
                && call.name.equals("getCapability")
                && call.desc.equals(GET_CAP_1_DESC)
                && code[3].getOpcode() == Opcodes.ARETURN) {
            return call.owner;
        }
        return null;
    }

    static FieldInsnNode directCapabilityField(
            AbstractInsnNode[] code, Map<LabelNode, Integer> labels, String owner) {
        FieldInsnNode orEmptyMatch = matchOrEmptyShape(code, labels, owner);
        if (orEmptyMatch != null) {
            return orEmptyMatch;
        }
        return matchBranchComparisonShape(code, labels);
    }

    private static FieldInsnNode matchOrEmptyShape(
            AbstractInsnNode[] code, Map<LabelNode, Integer> labels, String owner) {
        int end = code.length;
        if (end < 6
                || !isCapGetStatic(code[0])
                || !aload(code[1], 1)
                || !call(code[end - 2], Opcodes.INVOKEVIRTUAL, CAP, "orEmpty",
                        "(" + CAP_DESC + OPTIONAL_DESC + ")" + OPTIONAL_DESC)
                || code[end - 1].getOpcode() != Opcodes.ARETURN) {
            return null;
        }
        FieldInsnNode capField = (FieldInsnNode) code[0];
        String thisDesc = "L" + owner + ";";
        for (int i = 2; i <= end - 3; i++) {
            AbstractInsnNode insn = code[i];
            if (aload(insn, 0)) {
                continue;
            }
            if (insn instanceof FieldInsnNode f
                    && f.getOpcode() == Opcodes.GETFIELD
                    && f.owner.equals(owner)) {
                continue;
            }
            if (insn instanceof InvokeDynamicInsnNode lambda
                    && lambda.bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory")
                    && lambda.bsm.getName().equals("metafactory")
                    && (lambda.desc.equals("()" + SUPPLIER_DESC)
                            || lambda.desc.equals("(" + thisDesc + ")" + SUPPLIER_DESC))) {
                continue;
            }
            if (call(insn, Opcodes.INVOKESTATIC, OPTIONAL, "of", "(" + SUPPLIER_DESC + ")" + OPTIONAL_DESC)
                    || call(insn, Opcodes.INVOKESTATIC, OPTIONAL, "empty", "()" + OPTIONAL_DESC)
                    || call(insn, Opcodes.INVOKEVIRTUAL, OPTIONAL, "cast", "()" + OPTIONAL_DESC)) {
                continue;
            }
            if (insn instanceof JumpInsnNode jmp
                    && (jmp.getOpcode() == Opcodes.IFNULL
                            || jmp.getOpcode() == Opcodes.IFNONNULL
                            || jmp.getOpcode() == Opcodes.GOTO)) {
                Integer target = labels.get(jmp.label);
                if (target != null && target > i && target <= end - 2) {
                    continue;
                }
            }
            return null;
        }
        return capField;
    }

    private static FieldInsnNode matchBranchComparisonShape(
            AbstractInsnNode[] code, Map<LabelNode, Integer> labels) {
        int end = code.length;
        if (end < 6 || !(code[2] instanceof JumpInsnNode branch)) {
            return null;
        }
        FieldInsnNode capField;
        if (aload(code[0], 1) && isCapGetStatic(code[1])) {
            capField = (FieldInsnNode) code[1];
        } else if (isCapGetStatic(code[0]) && aload(code[1], 1)) {
            capField = (FieldInsnNode) code[0];
        } else {
            return null;
        }

        Integer target = labels.get(branch.label);
        if (target == null) {
            return null;
        }

        if (branch.getOpcode() == Opcodes.IF_ACMPNE) {
            // Mismatch jumps directly to target, which must execute ONLY LazyOptional.empty() + ARETURN,
            // and the match path [3 .. target - 1] must not fall through into target or read other Capabilities.
            if (target < 4 || target + 1 >= end) {
                return null;
            }
            if (!call(code[target], Opcodes.INVOKESTATIC, OPTIONAL, "empty", "()" + OPTIONAL_DESC)
                    || code[target + 1].getOpcode() != Opcodes.ARETURN) {
                return null;
            }
            AbstractInsnNode matchTail = code[target - 1];
            boolean exitsCleanly = matchTail.getOpcode() == Opcodes.ARETURN
                    || (matchTail instanceof JumpInsnNode g
                            && g.getOpcode() == Opcodes.GOTO
                            && Objects.equals(labels.get(g.label), target + 1));
            if (!exitsCleanly || containsOtherCapabilityRead(code, 3, target - 1, capField)) {
                return null;
            }
            return capField;
        }

        if (branch.getOpcode() == Opcodes.IF_ACMPEQ) {
            // Mismatch falls through directly to code[3], which must execute ONLY LazyOptional.empty() + return.
            if (target < 5 || target >= end) {
                return null;
            }
            if (!call(code[3], Opcodes.INVOKESTATIC, OPTIONAL, "empty", "()" + OPTIONAL_DESC)) {
                return null;
            }
            boolean mismatchReturnsEmpty = code[4].getOpcode() == Opcodes.ARETURN
                    || (code[4] instanceof JumpInsnNode g
                            && g.getOpcode() == Opcodes.GOTO
                            && labels.get(g.label) != null
                            && labels.get(g.label) < end
                            && code[labels.get(g.label)].getOpcode() == Opcodes.ARETURN);
            if (!mismatchReturnsEmpty || containsOtherCapabilityRead(code, target, end - 1, capField)) {
                return null;
            }
            return capField;
        }

        return null;
    }

    private static boolean containsOtherCapabilityRead(
            AbstractInsnNode[] code, int fromInclusive, int toInclusive, FieldInsnNode owned) {
        for (int i = fromInclusive; i <= toInclusive; i++) {
            if (code[i] instanceof FieldInsnNode f && f.desc.equals(CAP_DESC)
                    && !(f.getOpcode() == Opcodes.GETSTATIC
                            && f.owner.equals(owned.owner)
                            && f.name.equals(owned.name))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Certifies a non-{@code final} {@code static Capability} field if and only if across the declaring class
     * and all of its JEP 181 nestmates ({@code NestHost} / {@code NestMembers}), {@code PUTSTATIC} to the field
     * occurs exclusively in {@code <clinit>} (once) or once in a {@code RegisterCapabilitiesEvent} handler.
     */
    private static boolean isEffectivelyFinalCapabilityField(
            ClassLoader loader, String declaringOwner, String fieldName) throws IOException {
        Map<String, ClassNode> loadedNodes = new LinkedHashMap<>();
        ClassNode declaringNode = readClassNode(loader, declaringOwner);
        if (declaringNode == null) {
            return false;
        }
        loadedNodes.put(declaringOwner, declaringNode);

        Set<String> nestNames = new LinkedHashSet<>();
        nestNames.add(declaringOwner);
        if (declaringNode.nestHostClass != null && !declaringNode.nestHostClass.equals(declaringOwner)) {
            ClassNode hostNode = readClassNode(loader, declaringNode.nestHostClass);
            if (hostNode == null) {
                return false;
            }
            loadedNodes.put(declaringNode.nestHostClass, hostNode);
            nestNames.add(declaringNode.nestHostClass);
            if (hostNode.nestMembers != null) {
                nestNames.addAll(hostNode.nestMembers);
            }
        } else if (declaringNode.nestMembers != null) {
            nestNames.addAll(declaringNode.nestMembers);
        }

        int clinitWrites = 0;
        int otherWrites = 0;
        boolean hasNonRegisterWrite = false;

        for (String memberOwner : nestNames) {
            ClassNode memberNode = loadedNodes.get(memberOwner);
            if (memberNode == null) {
                memberNode = readClassNode(loader, memberOwner);
                if (memberNode == null) {
                    return false;
                }
                loadedNodes.put(memberOwner, memberNode);
            }
            if (memberNode.methods == null) {
                continue;
            }
            for (MethodNode method : memberNode.methods) {
                if (method.instructions == null) {
                    continue;
                }
                int writes = countPutStatic(method.instructions, declaringOwner, fieldName);
                if (writes == 0) {
                    continue;
                }
                if (memberOwner.equals(declaringOwner)
                        && method.name.equals("<clinit>")
                        && method.desc.equals("()V")) {
                    clinitWrites += writes;
                } else {
                    otherWrites += writes;
                    if (!method.desc.equals(REGISTER_CAPS_DESC)) {
                        hasNonRegisterWrite = true;
                    }
                }
            }
        }

        return (clinitWrites == 1 && otherWrites == 0)
                || (clinitWrites == 0 && otherWrites == 1 && !hasNonRegisterWrite);
    }

    private static int countPutStatic(InsnList instructions, String targetOwner, String targetName) {
        int count = 0;
        for (AbstractInsnNode insn = instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn.getOpcode() == Opcodes.PUTSTATIC
                    && insn instanceof FieldInsnNode f
                    && f.owner.equals(targetOwner)
                    && f.name.equals(targetName)
                    && f.desc.equals(CAP_DESC)) {
                count++;
            }
        }
        return count;
    }

    static ClassNode readClassNode(ClassLoader loader, String internalName) throws IOException {
        try (var stream = loader.getResourceAsStream(internalName + ".class")) {
            if (stream == null) {
                return null;
            }
            ClassNode node = new ClassNode();
            new ClassReader(stream).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    static MethodNode findMethod(ClassNode node, String name, String desc) {
        if (node.methods == null) {
            return null;
        }
        for (MethodNode method : node.methods) {
            if (method.name.equals(name) && method.desc.equals(desc)) {
                return method;
            }
        }
        return null;
    }

    static BytecodeInstructions indexInstructions(InsnList list) {
        return BytecodeInstructions.of(list);
    }

    static boolean isCapGetStatic(AbstractInsnNode node) {
        return node instanceof FieldInsnNode field
                && field.getOpcode() == Opcodes.GETSTATIC
                && field.desc.equals(CAP_DESC);
    }

    static boolean aload(AbstractInsnNode node, int index) {
        return node instanceof VarInsnNode var && var.getOpcode() == Opcodes.ALOAD && var.var == index;
    }

    static boolean call(AbstractInsnNode node, int opcode, String owner, String name, String descriptor) {
        return node instanceof MethodInsnNode method && method.getOpcode() == opcode
                && method.owner.equals(owner) && method.name.equals(name) && method.desc.equals(descriptor);
    }

    private static final class Ownership {
        static final Ownership UNKNOWN = new Ownership(new OwnedField[0]);
        private final OwnedField[] fields;
        // Single-capability providers keep the registered key directly.
        private volatile Object registered;

        Ownership(OwnedField[] fields) {
            this.fields = fields;
        }

        boolean rejects(Capability<?> requested) {
            Object ready = registered;
            if (ready instanceof Capability<?> single) {
                return single != requested;
            }
            if (ready instanceof Capability<?>[] multiple) {
                for (Capability<?> owned : multiple) {
                    if (owned == requested) {
                        return false;
                    }
                }
                return true;
            }
            if (fields.length == 1) {
                Capability<?> owned = fields[0].current();
                if (owned == null) return false;
                registered = owned;
                return owned != requested;
            }
            for (int i = 0; i < fields.length; i++) {
                Capability<?> owned = fields[i].current();
                if (owned == null) {
                    return false;
                }
                if (i == fields.length - 1) {
                    Capability<?>[] resolved = new Capability<?>[fields.length];
                    for (int j = 0; j < fields.length; j++) {
                        resolved[j] = fields[j].current();
                    }
                    registered = resolved;
                }
                if (owned == requested) {
                    return false;
                }
            }
            return fields.length != 0;
        }
    }

    private static final class OwnedField {
        private final Field field;
        private volatile Capability<?> capability;
        private volatile boolean inaccessible;

        OwnedField(Field field) {
            this.field = field;
        }

        Capability<?> current() {
            Capability<?> known = capability;
            if (known != null || inaccessible) {
                return known;
            }
            try {
                if (field.get(null) instanceof Capability<?> value && value.isRegistered()) {
                    capability = value;
                    return value;
                }
            } catch (IllegalAccessException | LinkageError unavailable) {
                inaccessible = true;
                OptimizationWarnings.fallback("universalCapabilityCache", field.toString(), unavailable);
                return null;
            }
            return null;
        }
    }
}
