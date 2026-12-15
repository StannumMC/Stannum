package io.github.stannummc.stannum.compat;

import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.lang.invoke.CallSite;
import java.lang.invoke.ConstantCallSite;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-instance {@link LazyOptional} memoizer for multi-target capability provider Mixins
 * (such as Goety and YesSteveModel providers that previously allocated a fresh {@link LazyOptional}
 * and capturing lambda on every self-hit).
 *
 * <p>All cached references live directly in {@code @Unique} fields on the provider object itself
 * ({@link Slot}), avoiding any map lookup or external retention on the hot path.
 */
public final class CapabilityProviderMemoizer {
    private static final MethodType OBJECT_UNARY = MethodType.methodType(Object.class, Object.class);
    private static final String LOOKUP = "Ljava/lang/invoke/MethodHandles$Lookup;";
    private static final Handle LOOKUP_BOOTSTRAP = new Handle(Opcodes.H_INVOKESTATIC,
            "io/github/stannummc/stannum/compat/CapabilityProviderMemoizer", "providerLookup",
            "(" + LOOKUP + "Ljava/lang/String;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;", false);
    private static final ConcurrentHashMap<Class<?>, Adapter> ADAPTERS = new ConcurrentHashMap<>(32);

    private static final Adapter UNSUPPORTED = new Adapter(null, null, null, null);

    public interface Slot {
        Adapter stannum$adapter();

        void stannum$setAdapter(Adapter adapter);

        Object stannum$cachedBackend();

        void stannum$setCachedBackend(Object backend);

        LazyOptional<?> stannum$cachedOptional();

        void stannum$setCachedOptional(LazyOptional<?> optional);
    }

    private CapabilityProviderMemoizer() {}

    /** Links a constant lookup with the transformed provider's own access privileges. */
    public static CallSite providerLookup(MethodHandles.Lookup callerLookup, String name, MethodType type) {
        return new ConstantCallSite(MethodHandles.constant(MethodHandles.Lookup.class, callerLookup));
    }

    /** Returns null when the caller must run its original implementation. */
    public static <T> LazyOptional<T> query(
            Slot provider, Capability<T> requested, MethodHandles.Lookup callerLookup) {
        Class<?> providerClass = provider.getClass();
        if (providerClass != callerLookup.lookupClass()) {
            return null;
        }
        Adapter adapter = provider.stannum$adapter();
        if (adapter == null) {
            adapter = resolve(providerClass, callerLookup);
            provider.stannum$setAdapter(adapter);
        }
        if (adapter == UNSUPPORTED) {
            return null;
        }
        Capability<?> owned = adapter.capability();
        if (owned == null) {
            return null;
        }
        if (requested != owned) {
            return LazyOptional.empty();
        }
        return adapter.selfHit(provider);
    }

    public static <T, B> LazyOptional<T> memoizeField(
            Slot provider, Capability<T> requested, Capability<B> owned, B currentBackend) {
        if (owned == null || requested != owned || currentBackend == null) {
            return LazyOptional.empty();
        }
        LazyOptional<?> cached = provider.stannum$cachedOptional();
        if (currentBackend == provider.stannum$cachedBackend() && cached != null && cached.isPresent()) {
            return cached.cast();
        }
        LazyOptional<B> created = LazyOptional.of(() -> currentBackend);
        provider.stannum$setCachedBackend(currentBackend);
        provider.stannum$setCachedOptional(created);
        return created.cast();
    }

    public static boolean patchPostApply(ClassNode targetClass) {
        if (targetClass == null || targetClass.methods == null || targetClass.interfaces == null
                || !targetClass.interfaces.contains("io/github/stannummc/stannum/compat/CapabilityProviderMemoizer$Slot")) {
            return false;
        }
        String owner = targetClass.name;
        MethodNode twoArg = UniversalCapabilityCache.findMethod(
                targetClass, "getCapability", UniversalCapabilityCache.GET_CAP_DESC);
        if (twoArg == null) {
            return false;
        }
        AbstractInsnNode[] twoArgCode =
                UniversalCapabilityCache.indexInstructions(twoArg.instructions).code();
        MethodNode method = UniversalCapabilityCache.selfOneArgDelegationOwner(twoArgCode, owner) != null
                ? UniversalCapabilityCache.findMethod(targetClass, "getCapability", UniversalCapabilityCache.GET_CAP_1_DESC)
                : twoArg;
        if (method == null || (method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0
                || !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        var code = UniversalCapabilityCache.indexInstructions(method.instructions);
        FieldInsnNode capability = UniversalCapabilityCache.directCapabilityField(code.code(), code.labels(), owner);
        if (capability == null || !isPureSupplierQuery(code.code(), capability, owner)
                || findSupplierHandle(targetClass, owner) == null) {
            return false;
        }

        InsnList fastPath = new InsnList();
        LabelNode original = new LabelNode();
        fastPath.add(new VarInsnNode(Opcodes.ALOAD, 0));
        fastPath.add(new VarInsnNode(Opcodes.ALOAD, 1));
        fastPath.add(new InvokeDynamicInsnNode("stannum$providerLookup", "()" + LOOKUP, LOOKUP_BOOTSTRAP));
        fastPath.add(new MethodInsnNode(
                Opcodes.INVOKESTATIC,
                "io/github/stannummc/stannum/compat/CapabilityProviderMemoizer",
                "query",
                "(Lio/github/stannummc/stannum/compat/CapabilityProviderMemoizer$Slot;"
                        + UniversalCapabilityCache.CAP_DESC
                        + LOOKUP + ")"
                        + UniversalCapabilityCache.OPTIONAL_DESC,
                false));
        fastPath.add(new InsnNode(Opcodes.DUP));
        fastPath.add(new JumpInsnNode(Opcodes.IFNULL, original));
        fastPath.add(new InsnNode(Opcodes.ARETURN));
        fastPath.add(original);
        fastPath.add(fallbackFrame(owner, method));
        fastPath.add(new InsnNode(Opcodes.POP));
        method.instructions.insert(fastPath);
        method.maxStack = Math.max(method.maxStack, 3);
        return true;
    }

    private static boolean isPureSupplierQuery(AbstractInsnNode[] code, FieldInsnNode capability, String owner) {
        for (AbstractInsnNode instruction : code) {
            int opcode = instruction.getOpcode();
            if (instruction == capability || UniversalCapabilityCache.aload(instruction, 0)
                    || UniversalCapabilityCache.aload(instruction, 1)
                    || opcode == Opcodes.ARETURN || opcode == Opcodes.IF_ACMPEQ || opcode == Opcodes.IF_ACMPNE
                    || opcode == Opcodes.IFNULL || opcode == Opcodes.IFNONNULL || opcode == Opcodes.GOTO) {
                continue;
            }
            if (instruction instanceof FieldInsnNode field && opcode == Opcodes.GETFIELD && owner.equals(field.owner)) {
                continue;
            }
            if (instruction instanceof InvokeDynamicInsnNode dynamic && supplierHandle(dynamic, owner) != null) {
                continue;
            }
            if (instruction instanceof MethodInsnNode call
                    && (UniversalCapabilityCache.OPTIONAL.equals(call.owner)
                        && ("of".equals(call.name) || "empty".equals(call.name) || "cast".equals(call.name))
                        || UniversalCapabilityCache.CAP.equals(call.owner) && "orEmpty".equals(call.name))) {
                continue;
            }
            return false;
        }
        return true;
    }

    private static FrameNode fallbackFrame(String owner, MethodNode method) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof FrameNode frame) {
                if (frame.type == Opcodes.F_NEW) {
                    Object[] locals = UniversalCapabilityCache.GET_CAP_DESC.equals(method.desc)
                            ? new Object[]{owner, UniversalCapabilityCache.CAP, "net/minecraft/core/Direction"}
                            : new Object[]{owner, UniversalCapabilityCache.CAP};
                    return new FrameNode(Opcodes.F_NEW, locals.length, locals, 1,
                            new Object[]{UniversalCapabilityCache.OPTIONAL});
                }
                break;
            }
        }
        return new FrameNode(Opcodes.F_SAME1, 0, null, 1, new Object[]{UniversalCapabilityCache.OPTIONAL});
    }

    public static Adapter resolve(Class<?> providerClass, MethodHandles.Lookup callerLookup) {
        Adapter existing = ADAPTERS.get(providerClass);
        if (existing != null) {
            return existing;
        }
        Adapter created;
        try {
            created = buildAdapter(providerClass, callerLookup);
        } catch (RuntimeException | LinkageError unsupported) {
            OptimizationWarnings.fallback("capabilityProviderMemoizer", providerClass.getName(), unsupported);
            created = UNSUPPORTED;
        }
        Adapter raced = ADAPTERS.putIfAbsent(providerClass, created);
        return raced != null ? raced : created;
    }

    private static Adapter buildAdapter(Class<?> type, MethodHandles.Lookup callerLookup) {
        Field capField = UniversalCapabilityCache.findCapabilityField(type);
        if (capField == null) {
            return UNSUPPORTED;
        }
        ClassLoader loader = type.getClassLoader();
        String owner = type.getName().replace('.', '/');
        try {
            MethodHandles.Lookup lookup = callerLookup.lookupClass() == type
                    ? callerLookup
                    : MethodHandles.privateLookupIn(type, callerLookup);
            ClassNode node = UniversalCapabilityCache.readClassNode(loader, owner);
            if (node == null) {
                return UNSUPPORTED;
            }
            Handle supplierHandle = findSupplierHandle(node, owner);
            if (supplierHandle == null || !supplierHandle.getOwner().equals(owner)) {
                return UNSUPPORTED;
            }
            MethodNode targetMethod = UniversalCapabilityCache.findMethod(
                    node, supplierHandle.getName(), supplierHandle.getDesc());
            if (targetMethod == null) {
                return UNSUPPORTED;
            }
            AbstractInsnNode[] targetCode = UniversalCapabilityCache.indexInstructions(targetMethod.instructions).code();
            if (targetCode.length == 2
                    && UniversalCapabilityCache.aload(targetCode[0], 0)
                    && targetCode[1].getOpcode() == Opcodes.ARETURN) {
                return new Adapter(capField, Adapter.Kind.SELF, null, null);
            }
            if (targetCode.length == 3
                    && UniversalCapabilityCache.aload(targetCode[0], 0)
                    && targetCode[1] instanceof FieldInsnNode f
                    && f.getOpcode() == Opcodes.GETFIELD
                    && f.owner.equals(owner)
                    && targetCode[2].getOpcode() == Opcodes.ARETURN) {
                Field backendField = type.getDeclaredField(f.name);
                MethodHandle fieldGetter = lookup.unreflectGetter(backendField).asType(OBJECT_UNARY);
                return new Adapter(capField, Adapter.Kind.FIELD, fieldGetter, null);
            }
            if (supplierHandle.getDesc().startsWith("()L")) {
                MethodHandle backingFieldGetter = findLazyBackingFieldGetter(type, lookup, owner, targetCode);
                if (backingFieldGetter != null) {
                    Method method = type.getDeclaredMethod(supplierHandle.getName());
                    MethodHandle lazyGetter = lookup.unreflect(method).asType(OBJECT_UNARY);
                    return new Adapter(capField, Adapter.Kind.LAZY_METHOD, backingFieldGetter, lazyGetter);
                }
            }
            return UNSUPPORTED;
        } catch (ReflectiveOperationException | java.io.IOException error) {
            throw new IllegalStateException("Failed to bind capability memoizer for " + type.getName(), error);
        }
    }

    private static Handle findSupplierHandle(ClassNode node, String owner) {
        MethodNode method = UniversalCapabilityCache.findMethod(
                node, "getCapability", UniversalCapabilityCache.GET_CAP_DESC);
        if (method == null) {
            return null;
        }
        AbstractInsnNode[] code = UniversalCapabilityCache.indexInstructions(method.instructions).code();
        if (UniversalCapabilityCache.selfOneArgDelegationOwner(code, owner) != null) {
            MethodNode oneArg = UniversalCapabilityCache.findMethod(
                    node, "getCapability", UniversalCapabilityCache.GET_CAP_1_DESC);
            if (oneArg == null) {
                return null;
            }
            code = UniversalCapabilityCache.indexInstructions(oneArg.instructions).code();
        }
        Handle found = null;
        for (AbstractInsnNode insn : code) {
            if (insn instanceof InvokeDynamicInsnNode dynamic) {
                if (found != null) {
                    return null;
                }
                found = supplierHandle(dynamic, owner);
            }
        }
        return found;
    }

    private static Handle supplierHandle(InvokeDynamicInsnNode dynamic, String owner) {
        if ("java/lang/invoke/LambdaMetafactory".equals(dynamic.bsm.getOwner())
                && "metafactory".equals(dynamic.bsm.getName())
                && ("(L" + owner + ";)" + UniversalCapabilityCache.SUPPLIER_DESC).equals(dynamic.desc)
                && dynamic.bsmArgs.length >= 2
                && dynamic.bsmArgs[1] instanceof Handle handle
                && (handle.getTag() == Opcodes.H_INVOKEVIRTUAL || handle.getTag() == Opcodes.H_INVOKESPECIAL)
                && owner.equals(handle.getOwner()) && handle.getDesc().startsWith("()L")) {
            return handle;
        }
        return null;
    }

    private static MethodHandle findLazyBackingFieldGetter(
            Class<?> type, MethodHandles.Lookup lookup, String owner, AbstractInsnNode[] code)
            throws ReflectiveOperationException {
        String writtenField = null;
        for (AbstractInsnNode insn : code) {
            if (insn instanceof FieldInsnNode f && f.getOpcode() == Opcodes.PUTFIELD && f.owner.equals(owner)) {
                Field declared = type.getDeclaredField(f.name);
                String retDesc = "L" + declared.getType().getName().replace('.', '/') + ";";
                if (code[code.length - 2] instanceof FieldInsnNode tail
                        && tail.getOpcode() == Opcodes.GETFIELD
                        && tail.owner.equals(owner)
                        && tail.name.equals(f.name)
                        && tail.desc.equals(retDesc)) {
                    writtenField = f.name;
                    break;
                }
            }
        }
        if (writtenField == null) {
            return null;
        }
        Field field = type.getDeclaredField(writtenField);
        return lookup.unreflectGetter(field).asType(OBJECT_UNARY);
    }

    public static final class Adapter {
        enum Kind {
            SELF,
            FIELD,
            LAZY_METHOD
        }

        private final Field capField;
        private final Kind kind;
        private final MethodHandle fieldGetter;
        private final MethodHandle lazyGetter;
        // Benign data race: Capability reference is immutable once registered.
        private Capability<?> capability;
        private volatile boolean inaccessible;

        Adapter(Field capField, Kind kind, MethodHandle fieldGetter, MethodHandle lazyGetter) {
            this.capField = capField;
            this.kind = kind;
            this.fieldGetter = fieldGetter;
            this.lazyGetter = lazyGetter;
        }

        public Capability<?> capability() {
            Capability<?> known = capability;
            if (known != null || inaccessible) {
                return known;
            }
            try {
                if (capField.get(null) instanceof Capability<?> value) {
                    if (value.isRegistered()) {
                        capability = value;
                    }
                    return value;
                }
            } catch (IllegalAccessException | LinkageError unavailable) {
                inaccessible = true;
                OptimizationWarnings.fallback("capabilityProviderMemoizer", capField.toString(), unavailable);
                return null;
            }
            return null;
        }

        <T> LazyOptional<T> selfHit(Slot provider) {
            return switch (kind) {
                case SELF -> selfHitInstance(provider);
                case FIELD -> selfHitField(provider);
                case LAZY_METHOD -> selfHitLazyMethod(provider);
            };
        }

        private <T> LazyOptional<T> selfHitInstance(Slot provider) {
            LazyOptional<?> cached = provider.stannum$cachedOptional();
            if (cached != null && cached.isPresent()) {
                return cached.cast();
            }
            LazyOptional<?> created = LazyOptional.of(() -> provider);
            provider.stannum$setCachedOptional(created);
            return created.cast();
        }

        private <T> LazyOptional<T> selfHitField(Slot provider) {
            Object current = invokeUnchecked(fieldGetter, provider);
            if (current == null) {
                return null;
            }
            LazyOptional<?> cached = provider.stannum$cachedOptional();
            if (current == provider.stannum$cachedBackend() && cached != null && cached.isPresent()) {
                return cached.cast();
            }
            LazyOptional<?> created = LazyOptional.of(() -> invokeUnchecked(fieldGetter, provider));
            provider.stannum$setCachedBackend(current);
            provider.stannum$setCachedOptional(created);
            return created.cast();
        }

        private <T> LazyOptional<T> selfHitLazyMethod(Slot provider) {
            Object currentBacking = fieldGetter != null ? invokeUnchecked(fieldGetter, provider) : null;
            LazyOptional<?> cached = provider.stannum$cachedOptional();
            Object prevBacking = provider.stannum$cachedBackend();
            if (cached != null && cached.isPresent() && currentBacking == prevBacking) {
                return cached.cast();
            }
            provider.stannum$setCachedBackend(currentBacking);
            MethodHandle getter = this.lazyGetter;
            LazyOptional<?> created = LazyOptional.of(() -> invokeUnchecked(getter, provider));
            provider.stannum$setCachedOptional(created);
            return created.cast();
        }

        private static Object invokeUnchecked(MethodHandle handle, Object receiver) {
            try {
                return handle.invokeExact(receiver);
            } catch (RuntimeException | Error unchecked) {
                throw unchecked;
            } catch (Throwable checked) {
                throw new RuntimeException(checked);
            }
        }
    }
}
