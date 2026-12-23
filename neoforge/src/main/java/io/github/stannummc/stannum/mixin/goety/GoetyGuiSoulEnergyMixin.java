package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.Goety;
import com.Polarice3.Goety.client.gui.overlay.SoulEnergyGui;
import com.Polarice3.Goety.utils.SEHelper;
import com.Polarice3.Goety.utils.TotemFinder;
import io.github.stannummc.stannum.compat.goety.render.GoetyModelCache;
import io.github.stannummc.stannum.compat.goety.render.GoetyRenderFrameCache;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = SoulEnergyGui.class, remap = false)
public abstract class GoetyGuiSoulEnergyMixin {
    @Redirect(
            method = "drawHUD",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/Goety;location(Ljava/lang/String;)Lnet/minecraft/resources/ResourceLocation;"
            ),
            remap = false
    )
    private static ResourceLocation stannum$cachedSoulGuiLocation(String path) {
        if (GoetyModelCache.ENABLED) {
            return GoetyModelCache.resolveGoetyGuiLocation(path);
        }
        return Goety.location(path);
    }

    @Redirect(
            method = "drawHUD",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/resources/ResourceLocation;fromNamespaceAndPath(Ljava/lang/String;Ljava/lang/String;)Lnet/minecraft/resources/ResourceLocation;"
            ),
            remap = false
    )
    private static ResourceLocation stannum$cachedSoulBarResourceLocation(
            String namespace, String path) {
        if (GoetyModelCache.ENABLED
                && "goety".equals(namespace)
                && "textures/gui/soul_energy_bar.png".equals(path)) {
            return GoetyModelCache.SOUL_ENERGY_BAR_TEXTURE;
        }
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
    }

    @Redirect(
            method = "drawHUD",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/utils/TotemFinder;FindTotem(Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/item/ItemStack;"
            ),
            remap = false
    )
    private static ItemStack stannum$skipTotemScanWhenArcaActive(Player player) {
        if (GoetyRenderFrameCache.ENABLED && player != null && SEHelper.getSEActive(player)) {
            return ItemStack.EMPTY;
        }
        return GoetyRenderFrameCache.findTotemCached(player, TotemFinder::FindTotem);
    }
}
