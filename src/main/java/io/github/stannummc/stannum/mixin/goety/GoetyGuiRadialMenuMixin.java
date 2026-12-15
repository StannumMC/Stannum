package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.gui.radial.GenericRadialMenu;
import com.mojang.blaze3d.vertex.BufferBuilder;
import io.github.stannummc.stannum.compat.goety.render.GoetyParticleBatcher;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GenericRadialMenu.class, remap = false)
public abstract class GoetyGuiRadialMenuMixin {
    // 2.5 degrees in radians (~0.04363323 rad -> ~144 sections around full circle)
    private static final float STANNUM$RADIAL_STEP = 2.5F * ((float) Math.PI / 180.0F);

    @Inject(
            method = "drawPieArc(Lcom/mojang/blaze3d/vertex/BufferBuilder;FFFFFFFI)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void stannum$fastDrawPieArc(
            BufferBuilder buffer,
            float x,
            float y,
            float z,
            float radiusIn,
            float radiusOut,
            float startAngle,
            float endAngle,
            int color,
            CallbackInfo ci) {
        if (!GoetyParticleBatcher.FAST_MATH_ENABLED) {
            return;
        }
        float angle = endAngle - startAngle;
        int sections = Math.max(1, Mth.m_14167_(angle / STANNUM$RADIAL_STEP));

        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        int a = (color >> 24) & 0xFF;

        float slice = angle / sections;
        float cos1 = Mth.m_14089_(startAngle);
        float sin1 = Mth.m_14031_(startAngle);
        float pos1InX = x + radiusIn * cos1;
        float pos1InY = y + radiusIn * sin1;
        float pos1OutX = x + radiusOut * cos1;
        float pos1OutY = y + radiusOut * sin1;

        for (int i = 0; i < sections; i++) {
            float angle2 = startAngle + (i + 1) * slice;
            float cos2 = Mth.m_14089_(angle2);
            float sin2 = Mth.m_14031_(angle2);

            float pos2OutX = x + radiusOut * cos2;
            float pos2OutY = y + radiusOut * sin2;
            float pos2InX = x + radiusIn * cos2;
            float pos2InY = y + radiusIn * sin2;

            buffer.m_5483_(pos1OutX, pos1OutY, z).m_6122_(r, g, b, a).m_5752_();
            buffer.m_5483_(pos1InX, pos1InY, z).m_6122_(r, g, b, a).m_5752_();
            buffer.m_5483_(pos2InX, pos2InY, z).m_6122_(r, g, b, a).m_5752_();
            buffer.m_5483_(pos2OutX, pos2OutY, z).m_6122_(r, g, b, a).m_5752_();

            pos1InX = pos2InX;
            pos1InY = pos2InY;
            pos1OutX = pos2OutX;
            pos1OutY = pos2OutY;
        }
        ci.cancel();
    }
}
