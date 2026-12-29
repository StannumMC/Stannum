package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;

/** A leased restore action is never in the free list. The original queue still invokes one action per slot. */
public final class CosmeticRestore implements Runnable {
    private static final int CAPACITY = 4;
    private static final ThreadLocal<ArrayDeque<CosmeticRestore>> FREE =
            ThreadLocal.withInitial(() -> new ArrayDeque<>(CAPACITY));

    private NonNullList<ItemStack> inventory;
    private int slot;
    private ItemStack original;

    private CosmeticRestore() {}

    public static Runnable borrow(NonNullList<ItemStack> inventory, int slot, ItemStack original) {
        var action = FREE.get().pollFirst();
        if (action == null) action = new CosmeticRestore();
        action.inventory = inventory;
        action.slot = slot;
        action.original = original;
        return action;
    }

    @Override
    public void run() {
        try {
            inventory.set(slot, original);
        } finally {
            inventory = null;
            original = null;
            if (RenderSystem.isOnRenderThread()) {
                var free = FREE.get();
                if (free.size() < CAPACITY) free.addFirst(this);
            }
        }
    }
}
