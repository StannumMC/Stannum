package io.github.stannummc.stannum.mixin.ysm;

import io.github.stannummc.stannum.compat.YsmInventoryPreview;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = CreativeModeInventoryScreen.class, remap = false)
abstract class YsmCreativeInventoryMixin {
    @Redirect(method = "m_7286_(Lnet/minecraft/client/gui/GuiGraphics;FII)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/inventory/InventoryScreen;"
                    + "m_274545_(Lnet/minecraft/client/gui/GuiGraphics;IIIFFLnet/minecraft/world/entity/LivingEntity;)V"))
    private void stannum$drawYsmPreview(GuiGraphics graphics, int x, int y, int scale,
                                        float mouseX, float mouseY, LivingEntity entity) {
        YsmInventoryPreview.render(graphics, x, y, scale, mouseX, mouseY, entity);
    }
}
