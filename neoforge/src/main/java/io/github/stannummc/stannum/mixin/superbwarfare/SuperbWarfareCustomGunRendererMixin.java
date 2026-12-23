package io.github.stannummc.stannum.mixin.superbwarfare;

import com.atsuishio.superbwarfare.client.renderer.CustomGunRenderer;
import com.atsuishio.superbwarfare.item.gun.GunGeoItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.Set;

@Pseudo
@Mixin(value = CustomGunRenderer.class, remap = false)
public abstract class SuperbWarfareCustomGunRendererMixin<T extends GunGeoItem> {
    @Unique private final Set<GeoBone> stannum$activeBones = new ReferenceOpenHashSet<>();
    @Unique private int stannum$depth;

    // Tracking flags can change between draws. Retain each tracked bone and its parent chain.
    @Unique
    private static boolean stannum$mark(GeoBone bone, Set<GeoBone> active) {
        boolean needed = bone.isTrackingMatrices() || bone.getName().endsWith("_illuminated");
        var children = bone.getChildBones();
        for (int i = 0; i < children.size(); i++) needed |= stannum$mark(children.get(i), active);
        if (needed) active.add(bone);
        return needed;
    }

    @WrapMethod(method = "renderIlluminatedBones")
    private void stannum$prunePass(BakedGeoModel model, PoseStack poseStack, MultiBufferSource source,
                                   T item, RenderType type, VertexConsumer buffer, float partialTick,
                                   int light, int overlay, int color, Operation<Void> original) {
        boolean nested = stannum$depth++ != 0;
        try {
            if (!nested) {
                for (GeoBone root : model.topLevelBones()) stannum$mark(root, stannum$activeBones);
            }
            // Always keep upstream preRender, texture updates and pose cleanup.
            original.call(model, poseStack, source, item, type, buffer, partialTick, light, overlay, color);
        } finally {
            if (!nested) stannum$activeBones.clear();
            stannum$depth--;
        }
    }

    @Inject(method = "illuminatedRender", at = @At("HEAD"), cancellable = true, remap = false)
    private void stannum$pruneDeadIlluminatedSubtree(PoseStack poseStack, T animatable, GeoBone bone,
                                                     RenderType renderType, MultiBufferSource bufferSource,
                                                     VertexConsumer buffer, float partialTick, int packedLight,
                                                     int packedOverlay, int color, CallbackInfo ci) {
        if (stannum$depth == 1 && !stannum$activeBones.contains(bone)) {
            ci.cancel();
        }
    }
}
