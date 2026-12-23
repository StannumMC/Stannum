package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.gui.overlay.CurrentFocusGui;
import com.Polarice3.Goety.client.gui.screen.inventory.FocusRadialMenuScreen;
import com.Polarice3.Goety.config.MainConfig;
import com.Polarice3.Goety.utils.WandUtil;
import io.github.stannummc.stannum.compat.goety.render.GoetyRenderFrameCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CurrentFocusGui.class, remap = false)
public abstract class GoetyGuiCurrentFocusMixin {
    @Shadow
    @Final
    private static Minecraft minecraft;

    @Inject(method = "drawHUD", at = @At("HEAD"), cancellable = true, remap = false)
    private static void stannum$drawHudSingleFocusLookup(
            GuiGraphics guiGraphics, DeltaTracker deltaTracker,
            CallbackInfo ci) {
        if (!GoetyRenderFrameCache.ENABLED) {
            return;
        }
        if (minecraft.player == null
                || minecraft.gameMode == null
                || minecraft.gameMode.getPlayerMode() == GameType.SPECTATOR
                || minecraft.screen instanceof FocusRadialMenuScreen
                || !MainConfig.FocusGuiShow.get()) {
            ci.cancel();
            return;
        }
        ItemStack focus = WandUtil.findFocus(minecraft.player);
        if (focus == null || focus.isEmpty()) {
            ci.cancel();
            return;
        }
        int screenWidth = guiGraphics.guiWidth();
        int screenHeight = guiGraphics.guiHeight();
        int x = ((screenWidth - 16) / 2) + MainConfig.FocusGuiHorizontal.get();
        int y = (screenHeight - 52) + MainConfig.FocusGuiVertical.get();
        guiGraphics.pose().pushPose();
        try {
            guiGraphics.renderFakeItem(focus, x, y);
            guiGraphics.renderItemDecorations(minecraft.font, focus, x, y);
        } finally {
            guiGraphics.pose().popPose();
        }
        ci.cancel();
    }
}
