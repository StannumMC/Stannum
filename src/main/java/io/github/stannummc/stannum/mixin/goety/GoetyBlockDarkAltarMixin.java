package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.blocks.entities.DarkAltarBlockEntity;
import com.Polarice3.Goety.common.crafting.RitualRecipe;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.UUID;

@Mixin(value = DarkAltarBlockEntity.class, remap = false)
public abstract class GoetyBlockDarkAltarMixin {

    @Shadow
    public RitualRecipe currentRitualRecipe;

    @Shadow
    public ResourceLocation currentRitualRecipeId;

    @Shadow
    public UUID castingPlayerId;

    @Shadow
    public Player castingPlayer;

    @Shadow
    public List<Ingredient> remainingAdditionalIngredients;

    @Shadow
    public List<ItemStack> consumedIngredients;

    @Shadow
    public int experienceTaken;

    @Shadow
    public boolean sacrificeProvided;

    @Shadow
    public int currentTime;

    @Shadow
    public int structureTime;

    @Shadow
    public int convertTime;

    @Inject(method = "stopRitual(Z)V", at = @At("HEAD"), cancellable = true)
    private void stannum$skipIdleStopRitualSyncStorm(boolean finished, CallbackInfo ci) {
        if (!finished
                && this.currentRitualRecipe == null
                && this.currentRitualRecipeId == null
                && this.castingPlayerId == null
                && this.castingPlayer == null
                && this.currentTime == 0
                && this.structureTime == 0
                && this.convertTime == 0
                && this.experienceTaken == 0
                && !this.sacrificeProvided
                && (this.remainingAdditionalIngredients == null || this.remainingAdditionalIngredients.isEmpty())
                && (this.consumedIngredients == null || this.consumedIngredients.isEmpty())) {
            ci.cancel();
        }
    }

    @Redirect(
            method = "tick()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;m_7731_(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"
            )
    )
    private boolean stannum$skipUnchangedLitSetBlock(Level level, BlockPos pos, BlockState newState, int flags) {
        if (level.f_46443_ || level.m_8055_(pos) == newState) {
            return false;
        }
        return level.m_7731_(pos, newState, flags);
    }
}
