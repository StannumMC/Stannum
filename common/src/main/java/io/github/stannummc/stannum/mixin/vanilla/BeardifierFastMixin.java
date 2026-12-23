package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.worldgen.BeardifierEmptyCheck;
import it.unimi.dsi.fastutil.objects.ObjectListIterator;
import net.minecraft.world.level.levelgen.Beardifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = Beardifier.class, priority = 2000, remap = false)
public abstract class BeardifierFastMixin implements BeardifierEmptyCheck.StateAccess {
    @Shadow @Final private ObjectListIterator<?> f_158065_;
    @Shadow @Final private ObjectListIterator<?> f_158066_;

    @Unique public byte stannum$emptyState;

    @Override
    public boolean stannum$resolveIsEmpty() {
        boolean empty = BeardifierEmptyCheck.resolveEmptyState(this, this.f_158065_, this.f_158066_);
        this.stannum$emptyState = empty
                ? BeardifierEmptyCheck.STATE_EMPTY
                : BeardifierEmptyCheck.STATE_NON_EMPTY;
        return empty;
    }

    @Override
    public void stannum$resetEmptyState() {
        this.stannum$emptyState = BeardifierEmptyCheck.STATE_UNKNOWN;
    }
}
