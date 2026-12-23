package io.github.stannummc.stannum.mixin.potsandmimics;

import net.mcreator.potsandmimics.block.DecorativeEndPotBlock;
import net.mcreator.potsandmimics.block.DecorativeNetherPotBlock;
import net.mcreator.potsandmimics.block.DecorativePotBlock;
import net.mcreator.potsandmimics.block.EndTreasurePotBlock;
import net.mcreator.potsandmimics.block.NetherTreasurePotBlock;
import net.mcreator.potsandmimics.block.TreasurePotBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Multi-target postApply hook replacing per-query {@code Shapes.or(...)} reconstruction in all six
 * {@code pots_and_mimics} pot blocks via {@link io.github.stannummc.stannum.compat.PotsAndMimicsShapeCache#patchPostApply}.
 */
@Pseudo
@Mixin(value = {
        TreasurePotBlock.class,
        NetherTreasurePotBlock.class,
        EndTreasurePotBlock.class,
        DecorativePotBlock.class,
        DecorativeNetherPotBlock.class,
        DecorativeEndPotBlock.class
}, remap = false)
public abstract class PotsAndMimicsShapeMixin {
}
