package io.github.stannummc.stannum.mixin.goetydargui;

import com.luoyanyuchen.goetydargui.ritual.DarkAltarMenu;
import com.luoyanyuchen.goetydargui.ritual.client.DarkAltarScreen;
import io.github.stannummc.stannum.compat.goety.addons.GoetyDarGuiCompat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces ~1,450 per-frame {@code GuiGraphics.fill} calls in {@link DarkAltarScreen#m_7286_}
 * with a single pre-baked {@code DynamicTexture} blit while preserving dynamic header/inventory
 * text and live altar item rendering.
 */
@Mixin(value = DarkAltarScreen.class, remap = false)
public abstract class GoetyDarGuiScreenBakeMixin extends AbstractContainerScreen<DarkAltarMenu> {

    protected GoetyDarGuiScreenBakeMixin(DarkAltarMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
    }

    @Shadow(remap = false)
    private void renderAltarItem(GuiGraphics g, int x, int y) {
    }

    @Inject(
            method = "m_7286_(Lnet/minecraft/client/gui/GuiGraphics;FII)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void stannum$renderBakedDarkAltarBg(
            GuiGraphics g, float partialTick, int mouseX, int mouseY, CallbackInfo ci) {
        int x = this.f_97735_;
        int y = this.f_97736_;
        if (GoetyDarGuiCompat.renderBakedBackground(g, this.f_96547_, this.f_169604_, x, y)) {
            this.renderAltarItem(g, x, y);
            ci.cancel();
        }
    }
}
