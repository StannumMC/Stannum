package io.github.stannummc.stannum.mixin.lrtactical;

import io.github.stannummc.stannum.compat.CapabilityProviderMemoizer;
import me.xjqsh.lrtactical.capability.CombatPropertiesProvider;
import me.xjqsh.lrtactical.capability.CustomItemCoolDownsProvider;
import net.minecraftforge.common.util.LazyOptional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Memoizes per-player {@link LazyOptional} instances on LRTactical's
 * {@link CombatPropertiesProvider} and {@link CustomItemCoolDownsProvider}.
 */
@Mixin(
        value = {
                CombatPropertiesProvider.class,
                CustomItemCoolDownsProvider.class
        },
        remap = false
)
public abstract class LRTacticalCapProvidersMixin implements CapabilityProviderMemoizer.Slot {
    @Unique
    private CapabilityProviderMemoizer.Adapter stannum$adapter;

    @Unique
    private Object stannum$cachedBackend;

    @Unique
    private LazyOptional<?> stannum$cachedOptional;

    @Override
    public CapabilityProviderMemoizer.Adapter stannum$adapter() {
        return this.stannum$adapter;
    }

    @Override
    public void stannum$setAdapter(CapabilityProviderMemoizer.Adapter adapter) {
        this.stannum$adapter = adapter;
    }

    @Override
    public Object stannum$cachedBackend() {
        return this.stannum$cachedBackend;
    }

    @Override
    public void stannum$setCachedBackend(Object backend) {
        this.stannum$cachedBackend = backend;
    }

    @Override
    public LazyOptional<?> stannum$cachedOptional() {
        return this.stannum$cachedOptional;
    }

    @Override
    public void stannum$setCachedOptional(LazyOptional<?> optional) {
        this.stannum$cachedOptional = optional;
    }
}
