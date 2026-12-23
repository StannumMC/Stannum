package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.api.items.magic.IFocus;
import com.Polarice3.Goety.api.items.magic.IWand;
import com.Polarice3.Goety.api.magic.ISpell;
import com.Polarice3.Goety.utils.WandUtil;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Deduplicates redundant hand-slot reads, {@link WandUtil#findWand} calls, and {@link IWand#getFocus}
 * item-capability lookups inside {@link WandUtil} across Goety {@code 2.5.49.3} and {@code 2.5.60.6}.
 *
 * <p>Preserves full compatibility with:
 * <ul>
 *   <li>{@link GoetyClientWandFocusCacheMixin} and {@code touhou_little_maid_spell}'s
 *       {@code @Inject(method = "findFocus", at = @At("HEAD"))} by injecting at {@code ordinal = 0}
 *       of {@code findWand} inside {@code findFocus}.</li>
 *   <li>{@code RevelationFix}'s {@code @Inject(method = "getLevels", at = @At("RETURN"))} by keeping
 *       original {@code IRETURN} sites in {@code getLevels} intact via paired {@code @Redirect}s.</li>
 * </ul>
 */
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
        ItemStack main = livingEntity.m_21205_();
        if (main.m_41720_() instanceof IWand) {
            return main;
        }
        ItemStack off = livingEntity.m_21206_();
        if (off.m_41720_() instanceof IWand) {
            return off;
        }
        return ItemStack.f_41583_;
    }

    /**
     * @author Stannum
     * @reason Read the requested hand slot once instead of twice per findWandOnHand call.
     */
    @Overwrite(remap = false)
    public static ItemStack findWandOnHand(LivingEntity livingEntity, InteractionHand hand) {
        ItemStack held = livingEntity.m_21120_(hand);
        return held.m_41720_() instanceof IWand ? held : ItemStack.f_41583_;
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
        if (wand.m_41619_()) {
            cir.setReturnValue(ItemStack.f_41583_);
            return;
        }
        ItemStack focus = IWand.getFocus(wand);
        cir.setReturnValue(focus.m_41619_() ? ItemStack.f_41583_ : focus);
    }

    /**
     * @author Stannum
     * @reason Collapse 3 findWandOnHand + 2 IWand.getFocus calls into 1 each.
     */
    @Overwrite(remap = false)
    public static ItemStack findFocusOnHand(LivingEntity livingEntity, InteractionHand hand) {
        ItemStack wand = WandUtil.findWandOnHand(livingEntity, hand);
        if (wand.m_41619_()) {
            return ItemStack.f_41583_;
        }
        ItemStack focus = IWand.getFocus(wand);
        return focus.m_41619_() ? ItemStack.f_41583_ : focus;
    }

    /**
     * @author Stannum
     * @reason Invoke IFocus.getSpell() once instead of twice.
     */
    @Overwrite(remap = false)
    public static ISpell getSpell(LivingEntity livingEntity) {
        if (WandUtil.findFocus(livingEntity).m_41720_() instanceof IFocus focus) {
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
        if (WandUtil.findFocusOnHand(livingEntity, hand).m_41720_() instanceof IFocus focus) {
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
        return !focus.m_41619_() && focus.m_41793_();
    }

    @Redirect(
            method = "getLevels(Lnet/minecraft/world/item/enchantment/Enchantment;"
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
        if (focus.m_41619_() || !focus.m_41793_()) {
            return false;
        }
        STANNUM_STASHED_FOCUS.set(focus);
        return true;
    }

    @Redirect(
            method = "getLevels(Lnet/minecraft/world/item/enchantment/Enchantment;"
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
