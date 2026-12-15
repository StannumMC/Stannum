package com.github.exopandora.shouldersurfing.client.event.handler;

import net.minecraft.world.item.ItemStack;

import java.util.List;

public enum ComputePlayerAimStateEventHandlerImpl {
    INSTANCE;

    public static boolean isAdaptiveItemStack(
            ItemStack itemStack,
            List<? extends String> items,
            List<? extends String> itemProperties
    ) {
        return false;
    }
}
