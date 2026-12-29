package io.github.stannummc.stannum.mixin.functionalstorage;

import io.github.stannummc.stannum.compat.storage.HandlerPosition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

@Pseudo
@Mixin(targets = "com.buuz135.functionalstorage.inventory.HandlerSlotSelector", remap = false)
abstract class HandlerPositionMixin implements HandlerPosition {
    @Unique private int stannum$position;

    @Override
    public int stannum$handlerPosition() {
        return stannum$position;
    }

    @Override
    public void stannum$handlerPosition(int position) {
        stannum$position = position;
    }
}
