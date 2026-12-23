package com.mega.revelationfix.proxy;

import com.mega.revelationfix.common.capability.entity.GRPlayerCapability;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.util.LazyOptional;

public class CommonProxy {
    public static LazyOptional<GRPlayerCapability> getPlayerCapOptional(Player player) {
        return LazyOptional.empty();
    }
}
