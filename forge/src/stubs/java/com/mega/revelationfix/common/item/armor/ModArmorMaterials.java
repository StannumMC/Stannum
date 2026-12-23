package com.mega.revelationfix.common.item.armor;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.crafting.Ingredient;

public enum ModArmorMaterials implements ArmorMaterial {
    APOCALYPTIUM,
    SPIDER,
    SPECTRE,
    SPIDER_DARKMAGE,
    SPECTRE_DARKMAGE;

    @Override
    public int m_266425_(ArmorItem.Type type) {
        return 0;
    }

    @Override
    public int m_7366_(ArmorItem.Type type) {
        return 0;
    }

    @Override
    public int m_6646_() {
        return 0;
    }

    @Override
    public SoundEvent m_7344_() {
        return null;
    }

    @Override
    public Ingredient m_6230_() {
        return null;
    }

    @Override
    public String m_6082_() {
        return "";
    }

    @Override
    public float m_6651_() {
        return 0;
    }

    @Override
    public float m_6649_() {
        return 0;
    }
}
