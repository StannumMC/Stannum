package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.block.ModISTER;
import com.Polarice3.Goety.common.blocks.entities.BlackCrystalBlockEntity;
import com.Polarice3.Goety.common.blocks.entities.CryptChestBlockEntity;
import com.Polarice3.Goety.common.blocks.entities.LoftyChestBlockEntity;
import io.github.stannummc.stannum.compat.goety.render.GoetyModelCache;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = ModISTER.class, remap = false)
public abstract class GoetyRenderModIsterMixin {
    @Redirect(
            method = "m_108829_",
            at = @At(
                    value = "NEW",
                    target = "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Lcom/Polarice3/Goety/common/blocks/entities/CryptChestBlockEntity;"
            ),
            remap = false
    )
    private CryptChestBlockEntity stannum$reuseCryptChest(BlockPos pos, BlockState state) {
        return GoetyModelCache.getCryptChestDummy(state.m_60734_());
    }

    @Redirect(
            method = "m_108829_",
            at = @At(
                    value = "NEW",
                    target = "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Lcom/Polarice3/Goety/common/blocks/entities/LoftyChestBlockEntity;"
            ),
            remap = false
    )
    private LoftyChestBlockEntity stannum$reuseLoftyChest(BlockPos pos, BlockState state) {
        return GoetyModelCache.getLoftyChestDummy(state.m_60734_());
    }

    @Redirect(
            method = "m_108829_",
            at = @At(
                    value = "NEW",
                    target = "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Lcom/Polarice3/Goety/common/blocks/entities/BlackCrystalBlockEntity;"
            ),
            require = 0,
            remap = false
    )
    private BlackCrystalBlockEntity stannum$reuseBlackCrystal(BlockPos pos, BlockState state) {
        return GoetyModelCache.getBlackCrystalDummy(state.m_60734_());
    }
}
