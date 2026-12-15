package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.capabilities.lichdom.LichProvider;
import com.Polarice3.Goety.common.capabilities.misc.MiscProvider;
import com.Polarice3.Goety.common.capabilities.soulenergy.SEProvider;
import com.Polarice3.Goety.common.capabilities.witchbarter.WitchBarterProvider;
import io.github.stannummc.stannum.compat.CapabilityProviderMemoizer;
import net.minecraftforge.common.util.LazyOptional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Memoizes per-instance {@link LazyOptional} wrappers on Goety entity capability providers
 * ({@link MiscProvider}, {@link LichProvider}, {@link SEProvider}, {@link WitchBarterProvider})
 * across Goety {@code 2.5.49.3} and {@code 2.5.60.6}.
 */
@Mixin(
        value = {
                MiscProvider.class,
                LichProvider.class,
                SEProvider.class,
                WitchBarterProvider.class
        },
        remap = false
)
public abstract class GoetyCapProvidersMixin implements CapabilityProviderMemoizer.Slot {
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
