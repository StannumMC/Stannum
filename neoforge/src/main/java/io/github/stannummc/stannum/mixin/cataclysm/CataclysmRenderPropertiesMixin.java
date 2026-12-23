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

@Pseudo
@Mixin(value = CMItemRenderProperties.class, remap = false)
public abstract class CataclysmRenderPropertiesMixin {
    @Unique private static int stannum$generation;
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
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        EntityModelSet modelSet = mc.getEntityModels();
        BlockEntityRenderDispatcher dispatcher = mc.getBlockEntityRenderDispatcher();
        if (modelSet == null || dispatcher == null) {
            return;
        }
        CMItemstackRenderer cached = stannum$cachedRenderer;
        if (cached != null && stannum$generation == CataclysmCompat.rendererGeneration
                && stannum$modelSetRef != null && stannum$modelSetRef.get() == modelSet
                && stannum$dispatcherRef != null && stannum$dispatcherRef.get() == dispatcher) {
            cir.setReturnValue(cached);
            return;
        }
        CMItemstackRenderer created = new CMItemstackRenderer();
        stannum$generation = CataclysmCompat.rendererGeneration;
        stannum$cachedRenderer = created;
        stannum$modelSetRef = new WeakReference<>(modelSet);
        stannum$dispatcherRef = new WeakReference<>(dispatcher);
        cir.setReturnValue(created);
    }
}
