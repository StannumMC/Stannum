package com.github.L_Ender.cataclysm.items;

import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.context.UseOnContext;

public class void_forge extends PickaxeItem {
    public void_forge(Tier tier, Item.Properties properties) {
        super(tier, 8, -3.0F, properties);
    }

    @Override
    public InteractionResult m_6225_(UseOnContext context) {
        return super.m_6225_(context);
    }
}
