package io.github.stannummc.stannum.mixin.relics;

import it.hurts.sskirillss.relics.capability.entries.IRelicsCapability;
import it.hurts.sskirillss.relics.init.CapabilityRegistry;
import net.minecraft.core.Direction;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Memoizes {@link IRelicsCapability.RelicsCapabilityProvider}'s {@link LazyOptional} on self-hits
 * ({@code CapabilityRegistry.DATA}). {@code deserializeNBT} mutates {@code backend} in-place;
 * reference identity and {@code isPresent()} are still checked on every hit.
 */
@Mixin(value = IRelicsCapability.RelicsCapabilityProvider.class, remap = false)
public abstract class RelicsCapProviderMixin {
    @Shadow(remap = false)
    @Final
    private IRelicsCapability backend;

    @Unique
    private IRelicsCapability stannum$cachedBackend;

    @Unique
    private LazyOptional<IRelicsCapability> stannum$cachedOptional;

    /**
     * @author Stannum
     * @reason Cache LazyOptional per RelicsCapabilityProvider instance instead of allocating on every query.
     */
    @Overwrite(remap = false)
    public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
        if (cap != CapabilityRegistry.DATA) {
            return LazyOptional.empty();
        }
        IRelicsCapability current = this.backend;
        if (current == null) {
            return LazyOptional.empty();
        }
        LazyOptional<IRelicsCapability> cached = this.stannum$cachedOptional;
        if (current == this.stannum$cachedBackend && cached != null && cached.isPresent()) {
            return cached.cast();
        }
        LazyOptional<IRelicsCapability> created = LazyOptional.of(() -> current);
        this.stannum$cachedBackend = current;
        this.stannum$cachedOptional = created;
        return created.cast();
    }
}
