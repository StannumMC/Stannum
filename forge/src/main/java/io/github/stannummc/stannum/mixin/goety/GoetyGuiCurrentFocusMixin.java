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
import net.minecraftforge.client.gui.overlay.ForgeGui;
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
            ForgeGui gui,
            GuiGraphics guiGraphics,
            float partialTicks,
            int screenWidth,
            int screenHeight,
            CallbackInfo ci) {
        if (!GoetyRenderFrameCache.ENABLED) {
            return;
        }
        if (minecraft.f_91074_ == null
                || minecraft.f_91072_ == null
                || minecraft.f_91072_.m_105295_() == GameType.SPECTATOR
                || minecraft.f_91080_ instanceof FocusRadialMenuScreen
                || !MainConfig.FocusGuiShow.get()) {
            ci.cancel();
            return;
        }
        ItemStack focus = WandUtil.findFocus(minecraft.f_91074_);
        if (focus == null || focus.m_41619_()) {
            ci.cancel();
            return;
        }
        int x = ((screenWidth - 16) / 2) + MainConfig.FocusGuiHorizontal.get();
        int y = (screenHeight - 52) + MainConfig.FocusGuiVertical.get();
        guiGraphics.m_280168_().m_85836_();
        guiGraphics.m_280168_().m_85841_(1.0F, 1.0F, 1.0F);
        guiGraphics.m_280203_(focus, x, y);
        guiGraphics.m_280370_(minecraft.f_91062_, focus, x, y);
        guiGraphics.m_280168_().m_85849_();
        ci.cancel();
    }
}
