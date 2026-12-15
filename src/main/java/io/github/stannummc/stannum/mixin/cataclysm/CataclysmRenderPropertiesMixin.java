package io.github.stannummc.stannum.mixin.cataclysm;

import com.github.L_Ender.cataclysm.client.render.CMItemstackRenderer;
import com.github.L_Ender.cataclysm.client.render.item.CMItemRenderProperties;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.stannummc.stannum.compat.CataclysmCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.ref.WeakReference;

/**
 * Upstream {@code CMItemRenderProperties#getCustomRenderer()} unconditionally allocates a fresh
 * {@code new CMItemstackRenderer()} on every single frame for every Cataclysm 3D weapon/shield/item,
 * re-baking all Cataclysm skull {@code ModelPart} trees and triggering full Entity Model Features (EMF)
 * model wrapping (~6-7 ms CPU per item per frame).
 *
 * Caches a single render-thread instance keyed weakly to the active {@link EntityModelSet} and
 * {@link BlockEntityRenderDispatcher} so resource-pack reloads ({@code F3+T}) automatically rebuild once.
 */
@Pseudo
@Mixin(value = CMItemRenderProperties.class, remap = false)
public abstract class CataclysmRenderPropertiesMixin {
    @Unique private static CMItemstackRenderer stannum$cachedRenderer;
    @Unique private static WeakReference<EntityModelSet> stannum$modelSetRef;
    @Unique private static WeakReference<BlockEntityRenderDispatcher> stannum$dispatcherRef;

    @Inject(
            method = "getCustomRenderer()Lnet/minecraft/client/renderer/BlockEntityWithoutLevelRenderer;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void stannum$reuseSingletonRenderer(CallbackInfoReturnable<BlockEntityWithoutLevelRenderer> cir) {
        if (!CataclysmCompat.FAST_ITEM_RENDERER_ENABLED || !RenderSystem.isOnRenderThread()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc == null) {
            return;
        }
        EntityModelSet modelSet = mc.m_167973_();
        BlockEntityRenderDispatcher dispatcher = mc.m_167982_();
        if (modelSet == null || dispatcher == null) {
            return;
        }
        CMItemstackRenderer cached = stannum$cachedRenderer;
        if (cached != null
                && stannum$modelSetRef != null && stannum$modelSetRef.get() == modelSet
                && stannum$dispatcherRef != null && stannum$dispatcherRef.get() == dispatcher) {
            cir.setReturnValue(cached);
            return;
        }
        CMItemstackRenderer created = new CMItemstackRenderer();
        stannum$cachedRenderer = created;
        stannum$modelSetRef = new WeakReference<>(modelSet);
        stannum$dispatcherRef = new WeakReference<>(dispatcher);
        cir.setReturnValue(created);
    }
}
