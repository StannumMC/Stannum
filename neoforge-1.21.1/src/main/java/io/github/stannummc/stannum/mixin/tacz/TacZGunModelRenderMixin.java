package io.github.stannummc.stannum.mixin.tacz;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemDisplayContext;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.resource.index.ClientAttachmentIndex;
import com.tacz.guns.util.RenderHelper;
import io.github.stannummc.stannum.compat.tacz.TacZGunRenderCache;
import io.github.stannummc.stannum.compat.tacz.TacZLeafPoseReuse;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.EnumMap;
import java.util.Objects;
import java.util.Set;

@Pseudo
@Mixin(value = BedrockGunModel.class, remap = false)
abstract class TacZGunModelRenderMixin {
    @Unique
    private static final String RENDER_11 = "render(Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;"
            + "Lnet/minecraft/client/renderer/RenderType;IIFFFF"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;)V";

    @Shadow @Final private EnumMap<AttachmentType, ItemStack> currentAttachmentItem;
    @Shadow @Final private Set<String> adapterToRender;
    @Shadow private ItemStack currentGunItem;
    @Shadow private int currentExtendMagLevel;

    @Unique private boolean stannum$cacheValid;
    @Unique private int stannum$level;
    @Unique private int stannum$cachedEpoch;
    @Unique private Item stannum$cachedGunItemType;
    @Unique private ResourceLocation stannum$cachedGunId;
    @Unique private final Tag[] stannum$cachedOuterTags = new Tag[6];
    @Shadow private boolean renderMount;
    @Unique private final ItemStack[] stannum$cachedAttachments = new ItemStack[6];
    @Unique private int stannum$cachedExtendMagLevel;
    @Unique private boolean stannum$cachedRenderMount;
    @Unique private final String[] stannum$cachedAdapters = new String[6];
    @Unique private int stannum$cachedAdapterCount;

    @WrapMethod(method = RENDER_11)
    private void stannum$render(PoseStack poses, ItemStack stack, ItemDisplayContext context, RenderType type,
                                 int light, int overlay, float r, float g, float b, float a, MultiBufferSource buffers,
                                 Operation<Void> original) {
        TacZGunRenderCache.beginGunRender();
        try {
            original.call(poses, stack, context, type, light, overlay, r, g, b, a, buffers);
        } finally {
            if (TacZGunRenderCache.endGunRender()) TacZLeafPoseReuse.finishDraw();
        }
    }

    @Redirect(method = RENDER_11, require = 0,
            at = @At(value = "INVOKE",
                    target = "Lcom/tacz/guns/api/item/attachment/AttachmentType;values()"
                            + "[Lcom/tacz/guns/api/item/attachment/AttachmentType;"))
    private AttachmentType[] stannum$resolveAttachmentsCached() {
        ItemStack gunItem = this.currentGunItem;
        if (!TacZGunRenderCache.ATTACHMENT_CACHE_ENABLED || gunItem == null || !RenderSystem.isOnRenderThread()) {
            return AttachmentType.values();
        }
        IGun iGun = IGun.getIGunOrNull(gunItem);
        var level = Minecraft.getInstance().level;
        if (iGun == null || level == null) return AttachmentType.values();

        ResourceLocation gunId = iGun.getGunId(gunItem);
        Item gunItemType = gunItem.getItem();
        int epoch = TacZGunRenderCache.epoch();
        CompoundTag nbt = TacZGunRenderCache.data(gunItem);
        AttachmentType[] types = TacZGunRenderCache.RENDER_ATTACHMENT_TYPES;
        String[] keys = TacZGunRenderCache.RENDER_ATTACHMENT_KEYS;

        boolean hit = this.stannum$cacheValid
                && this.stannum$cachedEpoch == epoch
                && this.stannum$level == System.identityHashCode(level)
                && this.stannum$cachedGunItemType == gunItemType
                && Objects.equals(this.stannum$cachedGunId, gunId);

        if (hit) {
            for (int i = 0; i < 6; i++) {
                Tag outer = nbt.get(keys[i]);
                if (this.stannum$cachedOuterTags[i] != outer) {
                    hit = false;
                    break;
                }
            }
        }

        if (hit) {
            this.currentExtendMagLevel = this.stannum$cachedExtendMagLevel;
            this.renderMount = this.stannum$cachedRenderMount;
            for (int i = 0; i < 6; i++) {
                this.currentAttachmentItem.put(types[i], this.stannum$cachedAttachments[i]);
            }
            for (int i = 0, n = this.stannum$cachedAdapterCount; i < n; i++) {
                this.adapterToRender.add(this.stannum$cachedAdapters[i]);
            }
            return TacZGunRenderCache.EMPTY_ATTACHMENT_TYPES;
        }

        this.stannum$cacheValid = false;
        int extendMagLevel = 0;
        boolean renderMount = this.renderMount;
        int adapterCount = 0;
        for (int i = 0; i < 6; i++) {
            AttachmentType type = types[i];
            Tag outer = nbt.get(keys[i]);
            this.stannum$cachedOuterTags[i] = outer;

            ItemStack attachmentItem = iGun.getAttachment(level.registryAccess(), gunItem, type);
            if (attachmentItem.isEmpty()) {
                attachmentItem = iGun.getBuiltinAttachment(gunItem, type);
            }
            this.stannum$cachedAttachments[i] = attachmentItem;
            this.currentAttachmentItem.put(type, attachmentItem);

            IAttachment attachment = IAttachment.getIAttachmentOrNull(attachmentItem);
            if (attachment != null) {
                ClientAttachmentIndex index =
                        TimelessAPI.getClientAttachmentIndex(attachment.getAttachmentId(attachmentItem)).orElse(null);
                if (index != null) {
                    if (type == AttachmentType.EXTENDED_MAG) {
                        extendMagLevel = index.getData().getExtendedMagLevel();
                    }
                    if (type == AttachmentType.SCOPE) {
                        renderMount = index.isShowMount();
                    }
                    String adapterNode = index.getAdapterNodeName();
                    if (adapterNode != null) {
                        this.stannum$cachedAdapters[adapterCount++] = adapterNode;
                        this.adapterToRender.add(adapterNode);
                    }
                }
            }
        }

        this.stannum$level = System.identityHashCode(level);
        this.stannum$cachedEpoch = epoch;
        this.stannum$cachedGunItemType = gunItemType;
        this.stannum$cachedGunId = gunId;
        this.stannum$cachedExtendMagLevel = extendMagLevel;
        this.stannum$cachedRenderMount = renderMount;
        this.stannum$cachedAdapterCount = adapterCount;
        this.stannum$cacheValid = true;
        this.currentExtendMagLevel = extendMagLevel;
        this.renderMount = renderMount;
        return TacZGunRenderCache.EMPTY_ATTACHMENT_TYPES;
    }

    @Redirect(method = RENDER_11, require = 0,
            at = @At(value = "INVOKE",
                    target = "Lcom/tacz/guns/util/RenderHelper;disableItemEntityStencilTest()V"))
    private void stannum$disableStencilIfUsed() {
        if (TacZGunRenderCache.shouldCleanupStencil()) {
            RenderHelper.disableItemEntityStencilTest();
        }
    }

    @Redirect(method = RENDER_11, require = 0,
            at = @At(value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/systems/RenderSystem;clearStencil(I)V"))
    private void stannum$clearStencilValueIfUsed(int stencil) {
        if (TacZGunRenderCache.shouldCleanupStencil()) {
            RenderSystem.clearStencil(stencil);
        }
    }

    @Redirect(method = RENDER_11, require = 0,
            at = @At(value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/systems/RenderSystem;clear(IZ)V"))
    private void stannum$clearStencilBufferIfUsed(int mask, boolean checkError) {
        if (TacZGunRenderCache.consumeStencilActive()) {
            RenderSystem.clear(mask, checkError);
        }
    }
}
