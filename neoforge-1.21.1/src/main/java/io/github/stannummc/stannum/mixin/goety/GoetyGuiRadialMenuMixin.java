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
    private static final float STANNUM$RADIAL_STEP = 1.0F / 144.0F;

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
        int sections = Math.max(1, Mth.ceil(angle / STANNUM$RADIAL_STEP));

        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        int a = (color >> 24) & 0xFF;

        float slice = angle / sections;
        float cos1 = (float) Math.cos(startAngle);
        float sin1 = (float) Math.sin(startAngle);
        float pos1InX = x + radiusIn * cos1;
        float pos1InY = y + radiusIn * sin1;
        float pos1OutX = x + radiusOut * cos1;
        float pos1OutY = y + radiusOut * sin1;

        for (int i = 0; i < sections; i++) {
            float angle2 = startAngle + (i + 1) * slice;
            float cos2 = (float) Math.cos(angle2);
            float sin2 = (float) Math.sin(angle2);

            float pos2OutX = x + radiusOut * cos2;
            float pos2OutY = y + radiusOut * sin2;
            float pos2InX = x + radiusIn * cos2;
            float pos2InY = y + radiusIn * sin2;

            buffer.addVertex(pos1OutX, pos1OutY, z).setColor(r, g, b, a);
            buffer.addVertex(pos1InX, pos1InY, z).setColor(r, g, b, a);
            buffer.addVertex(pos2InX, pos2InY, z).setColor(r, g, b, a);
            buffer.addVertex(pos2OutX, pos2OutY, z).setColor(r, g, b, a);

            pos1InX = pos2InX;
            pos1InY = pos2InY;
            pos1OutX = pos2OutX;
            pos1OutY = pos2OutY;
        }
        ci.cancel();
    }
}
