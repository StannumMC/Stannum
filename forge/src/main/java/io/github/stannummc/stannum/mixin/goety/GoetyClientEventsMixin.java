package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.Goety;
import com.Polarice3.Goety.client.events.ClientEvents;
import com.Polarice3.Goety.client.render.model.LichModeModel;
import com.Polarice3.Goety.common.entities.util.CameraShake;
import com.Polarice3.Goety.init.ModTags;
import io.github.stannummc.stannum.compat.goety.render.GoetyEntityRenderTracker;
import io.github.stannummc.stannum.compat.goety.render.GoetyModelCache;
import io.github.stannummc.stannum.compat.goety.render.GoetyRenderFrameCache;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;

@Mixin(value = ClientEvents.class, remap = false)
public abstract class GoetyClientEventsMixin {
    @Inject(method = "renderTick", at = @At("HEAD"), remap = false)
    private static void stannum$trackRenderFrameEpoch(TickEvent.RenderTickEvent event, CallbackInfo ci) {
        if (event.phase == TickEvent.Phase.START) {
            GoetyRenderFrameCache.onRenderTickStart();
        } else {
            GoetyRenderFrameCache.onRenderTickEnd();
        }
    }

    @Redirect(
            method = "onSetupCamera",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;m_45976_(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"
            ),
            remap = false
    )
    private static <T extends Entity> List<T> stannum$skipEmptyCameraShakeScan(
            Level level, Class<T> entityClass, AABB area) {
        if (GoetyEntityRenderTracker.ENTITY_TRACKER_ENABLED
                && entityClass == CameraShake.class
                && !GoetyEntityRenderTracker.hasActiveCameraShakes(level)) {
            return Collections.emptyList();
        }
        return level.m_45976_(entityClass, area);
    }

    @Redirect(
            method = "renderArm",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/Goety;location(Ljava/lang/String;)Lnet/minecraft/resources/ResourceLocation;"
            ),
            remap = false
    )
    private static ResourceLocation stannum$cachedLichArmTexture(String path) {
        if (GoetyModelCache.ENABLED && "textures/entity/lich.png".equals(path)) {
            return GoetyModelCache.LICH_TEXTURE;
        }
        return Goety.location(path);
    }

    @Redirect(
            method = "renderArm",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/model/geom/EntityModelSet;m_171103_(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;"
            ),
            remap = false
    )
    private static ModelPart stannum$cacheLichArmLayer(
            EntityModelSet modelSet, ModelLayerLocation layer) {
        return GoetyModelCache.beginBake(modelSet, layer, LichModeModel.class, 0, LichModeModel::new);
    }

    @Redirect(
            method = "renderArm",
            at = @At(
                    value = "NEW",
                    target = "(Lnet/minecraft/client/model/geom/ModelPart;)Lcom/Polarice3/Goety/client/render/model/LichModeModel;"
            ),
            remap = false
    )
    @SuppressWarnings("rawtypes")
    private static LichModeModel stannum$reuseLichArmModel(ModelPart root) {
        return GoetyModelCache.consumeModel(root, LichModeModel.class, LichModeModel::new);
    }

    @Inject(method = "renderLichHUD", at = @At("HEAD"), cancellable = true, remap = false)
    private static void stannum$fastExitNonFoodOverlay(
            RenderGuiOverlayEvent.Pre event, CallbackInfo ci) {
        if (event.getOverlay() != VanillaGuiOverlay.FOOD_LEVEL.type()
                && event.getOverlay().id() != VanillaGuiOverlay.FOOD_LEVEL.id()) {
            ci.cancel();
        }
    }

    @Inject(method = "onEntityTick", at = @At("HEAD"), cancellable = true, remap = false)
    private static void stannum$filterClientEntityTick(
            LivingEvent.LivingTickEvent event, CallbackInfo ci) {
        LivingEntity entity = event.getEntity();
        if (entity == null || !entity.m_9236_().f_46443_) {
            ci.cancel();
            return;
        }
        if (!GoetyEntityRenderTracker.hasGoetyLineage(entity.getClass())
                && !entity.m_6095_().m_204039_(ModTags.EntityTypes.GLOBAL_MUSIC_BOSS)) {
            ci.cancel();
        }
    }

    @Inject(method = "RenderWorldLast", at = @At("HEAD"), cancellable = true, remap = false)
    private static void stannum$fastExitNonTranslucentStage(
            RenderLevelStageEvent event, CallbackInfo ci) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            ci.cancel();
        }
    }

    @Redirect(
            method = "RenderWorldLast",
            at = @At(value = "NEW", target = "()Ljava/util/HashMap;"),
            remap = false
    )
    @SuppressWarnings("rawtypes")
    private static HashMap stannum$reuseRenderWorldCubesMap() {
        if (GoetyRenderFrameCache.ENABLED) {
            return GoetyRenderFrameCache.borrowRenderWorldCubesMap();
        }
        return new HashMap<>();
    }
}
