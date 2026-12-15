package io.github.stannummc.stannum.mixin.superbwarfare;

import com.atsuishio.superbwarfare.client.renderer.CustomGunRenderer;
import com.atsuishio.superbwarfare.item.gun.GunGeoItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.compat.superbwarfare.SuperbWarfareCompat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.core.animatable.GeoAnimatable;

import java.util.Set;

@Pseudo
@Mixin(value = CustomGunRenderer.class, remap = false)
public abstract class SuperbWarfareCustomGunRendererMixin<T extends GunGeoItem & GeoAnimatable> {
    @Unique
    private Set<GeoBone> stannum$illuminatedSubtree;

    @Inject(method = "renderIlluminatedBones", at = @At("HEAD"), cancellable = true, remap = false)
    private void stannum$skipEmptyIlluminatedPass(BakedGeoModel model, PoseStack poseStack,
                                                  MultiBufferSource bufferSource, T animatable,
                                                  RenderType renderType, VertexConsumer buffer,
                                                  float partialTick, int packedLight, int packedOverlay,
                                                  float red, float green, float blue, float alpha,
                                                  CallbackInfo ci) {
        Set<GeoBone> subtree = SuperbWarfareCompat.getIlluminatedSubtreeBones(model);
        if (subtree.isEmpty()) {
            this.stannum$illuminatedSubtree = null;
            ci.cancel();
            return;
        }
        this.stannum$illuminatedSubtree = subtree;
    }

    @Inject(method = "renderIlluminatedBones", at = @At("RETURN"), remap = false)
    private void stannum$clearIlluminatedSubtree(BakedGeoModel model, PoseStack poseStack,
                                                 MultiBufferSource bufferSource, T animatable,
                                                 RenderType renderType, VertexConsumer buffer,
                                                 float partialTick, int packedLight, int packedOverlay,
                                                 float red, float green, float blue, float alpha,
                                                 CallbackInfo ci) {
        this.stannum$illuminatedSubtree = null;
    }

    @Inject(method = "illuminatedRender", at = @At("HEAD"), cancellable = true, remap = false)
    private void stannum$pruneDeadIlluminatedSubtree(PoseStack poseStack, T animatable, GeoBone bone,
                                                     RenderType renderType, MultiBufferSource bufferSource,
                                                     VertexConsumer buffer, float partialTick, int packedLight,
                                                     int packedOverlay, float red, float green, float blue,
                                                     float alpha, CallbackInfo ci) {
        Set<GeoBone> subtree = this.stannum$illuminatedSubtree;
        if (subtree != null && !subtree.contains(bone)) {
            ci.cancel();
        }
    }
}
