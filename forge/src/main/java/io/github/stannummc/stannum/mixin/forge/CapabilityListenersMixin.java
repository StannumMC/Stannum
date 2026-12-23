package io.github.stannummc.stannum.mixin.forge;

import io.github.stannummc.stannum.compat.EmptyCapabilityListeners;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.common.util.NonNullConsumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

@Mixin(value = LazyOptional.class, remap = false)
abstract class CapabilityListenersMixin<T> {
    @Unique private static final VarHandle STANNUM_LISTENERS = stannum$findListenerField();
    @Unique private volatile Set<NonNullConsumer<LazyOptional<T>>> stannum$activeListeners;

    @Unique
    private static VarHandle stannum$findListenerField() {
        try {
            return MethodHandles.lookup().findVarHandle(LazyOptional.class, "stannum$activeListeners", Set.class);
        } catch (ReflectiveOperationException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    @Redirect(method = "<init>", at = @At(value = "NEW", target = "java/lang/Object"))
    private Object stannum$reuseCapabilityLock() {
        return EmptyCapabilityListeners.nextLock();
    }

    @Redirect(method = "<init>", at = @At(value = "NEW", target = "java/util/HashSet"))
    private HashSet<?> stannum$skipEagerListenerAllocation() {
        // Reads in Forge's listener methods go through the following redirects.
        return EmptyCapabilityListeners.shared();
    }

    @Redirect(method = "addListener", at = @At(value = "FIELD",
            target = "Lnet/minecraftforge/common/util/LazyOptional;listeners:Ljava/util/Set;"))
    @SuppressWarnings("unchecked")
    private Set<NonNullConsumer<LazyOptional<T>>> stannum$firstListener(LazyOptional<T> optional) {
        var listeners = stannum$activeListeners;
        if (listeners == null) {
            var created = new HashSet<NonNullConsumer<LazyOptional<T>>>();
            listeners = (Set<NonNullConsumer<LazyOptional<T>>>) STANNUM_LISTENERS.compareAndExchange(optional, null, created);
            if (listeners == null) {
                listeners = created;
            }
        }
        return listeners;
    }

    @Redirect(method = {"removeListener", "invalidate"}, at = @At(value = "FIELD",
            target = "Lnet/minecraftforge/common/util/LazyOptional;listeners:Ljava/util/Set;"))
    private Set<NonNullConsumer<LazyOptional<T>>> stannum$listenersIfPresent(LazyOptional<T> optional) {
        var listeners = stannum$activeListeners;
        return listeners == null ? Collections.emptySet() : listeners;
    }
}
