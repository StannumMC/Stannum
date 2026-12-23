package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.api.items.magic.IFocus;
import com.Polarice3.Goety.api.items.magic.IWand;
import com.Polarice3.Goety.api.magic.ISpell;
import com.Polarice3.Goety.utils.WandUtil;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = WandUtil.class, priority = 1500, remap = false)
public abstract class GoetyClientWandUtilMixin {
    @Unique
    private static final ThreadLocal<ItemStack> STANNUM_STASHED_FOCUS = new ThreadLocal<>();

    /**
     * @author Stannum
     * @reason Read each hand slot once instead of twice per findWand call.
     */
    @Overwrite(remap = false)
    public static ItemStack findWand(LivingEntity livingEntity) {
        ItemStack main = livingEntity.getMainHandItem();
        if (main.getItem() instanceof IWand) {
            return main;
        }
        ItemStack off = livingEntity.getOffhandItem();
        if (off.getItem() instanceof IWand) {
            return off;
        }
        return ItemStack.EMPTY;
    }

    /**
     * @author Stannum
     * @reason Read the requested hand slot once instead of twice per findWandOnHand call.
     */
    @Overwrite(remap = false)
    public static ItemStack findWandOnHand(LivingEntity livingEntity, InteractionHand hand) {
        ItemStack held = livingEntity.getItemInHand(hand);
        return held.getItem() instanceof IWand ? held : ItemStack.EMPTY;
    }

    @Inject(
            method = "findFocus(Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/world/item/ItemStack;",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/utils/WandUtil;"
                            + "findWand(Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/world/item/ItemStack;",
                    ordinal = 0
            ),
            cancellable = true,
            remap = false
    )
    private static void stannum$dedupFindFocusLookups(
            LivingEntity livingEntity, CallbackInfoReturnable<ItemStack> cir) {
        ItemStack wand = WandUtil.findWand(livingEntity);
        if (wand.isEmpty()) {
            cir.setReturnValue(ItemStack.EMPTY);
            return;
        }
        ItemStack focus = IWand.getFocus(wand);
        cir.setReturnValue(focus.isEmpty() ? ItemStack.EMPTY : focus);
    }

    /**
     * @author Stannum
     * @reason Collapse 3 findWandOnHand + 2 IWand.getFocus calls into 1 each.
     */
    @Overwrite(remap = false)
    public static ItemStack findFocusOnHand(LivingEntity livingEntity, InteractionHand hand) {
        ItemStack wand = WandUtil.findWandOnHand(livingEntity, hand);
        if (wand.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack focus = IWand.getFocus(wand);
        return focus.isEmpty() ? ItemStack.EMPTY : focus;
    }

    /**
     * @author Stannum
     * @reason Invoke IFocus.getSpell() once instead of twice.
     */
    @Overwrite(remap = false)
    public static ISpell getSpell(LivingEntity livingEntity) {
        if (WandUtil.findFocus(livingEntity).getItem() instanceof IFocus focus) {
            return focus.getSpell();
        }
        return null;
    }

    /**
     * @author Stannum
     * @reason Invoke IFocus.getSpell() once instead of twice.
     */
    @Overwrite(remap = false)
    public static ISpell getSpellOnHand(LivingEntity livingEntity, InteractionHand hand) {
        if (WandUtil.findFocusOnHand(livingEntity, hand).getItem() instanceof IFocus focus) {
            return focus.getSpell();
        }
        return null;
    }

    /**
     * @author Stannum
     * @reason Call findFocus once instead of twice in enchantedFocus.
     */
    @Overwrite(remap = false)
    public static boolean enchantedFocus(LivingEntity livingEntity) {
        ItemStack focus = WandUtil.findFocus(livingEntity);
        return !focus.isEmpty() && focus.isEnchanted();
    }

    @Redirect(
            method = "getLevels(Lnet/minecraft/resources/ResourceKey;"
                    + "Lnet/minecraft/world/entity/LivingEntity;)I",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/utils/WandUtil;"
                            + "enchantedFocus(Lnet/minecraft/world/entity/LivingEntity;)Z"
            ),
            remap = false
    )
    private static boolean stannum$stashEnchantedFocusForGetLevels(LivingEntity livingEntity) {
        ItemStack focus = WandUtil.findFocus(livingEntity);
        if (focus.isEmpty() || !focus.isEnchanted()) {
            return false;
        }
        STANNUM_STASHED_FOCUS.set(focus);
        return true;
    }

    @Redirect(
            method = "getLevels(Lnet/minecraft/resources/ResourceKey;"
                    + "Lnet/minecraft/world/entity/LivingEntity;)I",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/utils/WandUtil;"
                            + "findFocus(Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/world/item/ItemStack;"
            ),
            remap = false
    )
    private static ItemStack stannum$consumeStashedFocusInGetLevels(LivingEntity livingEntity) {
        ItemStack stashed = STANNUM_STASHED_FOCUS.get();
        if (stashed != null) {
            STANNUM_STASHED_FOCUS.set(null);
            return stashed;
        }
        return WandUtil.findFocus(livingEntity);
    }
}
