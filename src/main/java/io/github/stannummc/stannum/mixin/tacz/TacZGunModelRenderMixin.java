package io.github.stannummc.stannum.mixin.tacz;

import com.mojang.blaze3d.systems.RenderSystem;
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
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.EnumMap;
import java.util.Objects;
import java.util.Set;

@Pseudo
@Mixin(value = BedrockGunModel.class, remap = false)
abstract class TacZGunModelRenderMixin {
    @Unique
    private static final String RENDER_6 = "render(Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;"
            + "Lnet/minecraft/client/renderer/RenderType;II)V";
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
    @Unique private int stannum$cachedEpoch;
    @Unique private Item stannum$cachedGunItemType;
    @Unique private ResourceLocation stannum$cachedGunId;
    @Unique private final Tag[] stannum$cachedOuterTags = new Tag[6];
    @Unique private final Tag[] stannum$cachedIdTags = new Tag[6];
    @Unique private final Tag[] stannum$cachedInnerTags = new Tag[6];
    @Unique private final Tag[] stannum$cachedAttachmentIdTags = new Tag[6];
    @Unique private final ItemStack[] stannum$cachedAttachments = new ItemStack[6];
    @Unique private int stannum$cachedExtendMagLevel;
    @Unique private boolean stannum$cachedRenderMount;
    @Unique private final String[] stannum$cachedAdapters = new String[6];
    @Unique private int stannum$cachedAdapterCount;

    @Inject(method = {RENDER_6, RENDER_11}, at = @At("HEAD"), require = 0)
    private void stannum$beginGunRender(CallbackInfo ci) {
        TacZGunRenderCache.beginGunRender();
    }

    @Inject(method = {RENDER_6, RENDER_11}, at = @At("RETURN"), require = 0)
    private void stannum$endGunRender(CallbackInfo ci) {
        if (TacZGunRenderCache.endGunRender()) {
            TacZLeafPoseReuse.finishDraw();
        }
    }

    @Redirect(method = {RENDER_6, RENDER_11}, require = 0,
            at = @At(value = "INVOKE",
                    target = "Lcom/tacz/guns/api/item/attachment/AttachmentType;values()"
                            + "[Lcom/tacz/guns/api/item/attachment/AttachmentType;"))
    private AttachmentType[] stannum$resolveAttachmentsCached() {
        ItemStack gunItem = this.currentGunItem;
        if (!TacZGunRenderCache.ATTACHMENT_CACHE_ENABLED || gunItem == null || !RenderSystem.isOnRenderThread()) {
            return AttachmentType.values();
        }
        BedrockGunModel self = (BedrockGunModel) (Object) this;
        IGun iGun = IGun.getIGunOrNull(gunItem);
        if (iGun == null) {
            TacZGunRenderCache.setRenderMount(self, false);
            return TacZGunRenderCache.EMPTY_ATTACHMENT_TYPES;
        }

        ResourceLocation gunId = iGun.getGunId(gunItem);
        Item gunItemType = gunItem.m_41720_();
        int epoch = TacZGunRenderCache.epoch();
        CompoundTag nbt = gunItem.m_41783_();
        AttachmentType[] types = TacZGunRenderCache.RENDER_ATTACHMENT_TYPES;
        String[] keys = TacZGunRenderCache.RENDER_ATTACHMENT_KEYS;

        boolean hit = this.stannum$cacheValid
                && this.stannum$cachedEpoch == epoch
                && this.stannum$cachedGunItemType == gunItemType
                && Objects.equals(this.stannum$cachedGunId, gunId);

        if (hit) {
            for (int i = 0; i < 6; i++) {
                Tag outer = nbt != null ? nbt.m_128423_(keys[i]) : null;
                if (this.stannum$cachedOuterTags[i] != outer) {
                    hit = false;
                    break;
                }
                Tag idTag = null;
                Tag inner = null;
                Tag attachmentIdTag = null;
                if (outer instanceof CompoundTag outerCompound) {
                    idTag = outerCompound.m_128423_("id");
                    inner = outerCompound.m_128423_("tag");
                    if (inner instanceof CompoundTag innerCompound) {
                        attachmentIdTag = innerCompound.m_128423_("AttachmentId");
                    }
                }
                if (this.stannum$cachedIdTags[i] != idTag
                        || this.stannum$cachedInnerTags[i] != inner
                        || this.stannum$cachedAttachmentIdTags[i] != attachmentIdTag) {
                    hit = false;
                    break;
                }
            }
        }

        if (hit) {
            this.currentExtendMagLevel = this.stannum$cachedExtendMagLevel;
            TacZGunRenderCache.setRenderMount(self, this.stannum$cachedRenderMount);
            for (int i = 0; i < 6; i++) {
                this.currentAttachmentItem.put(types[i], this.stannum$cachedAttachments[i]);
            }
            for (int i = 0, n = this.stannum$cachedAdapterCount; i < n; i++) {
                this.adapterToRender.add(this.stannum$cachedAdapters[i]);
            }
            return TacZGunRenderCache.EMPTY_ATTACHMENT_TYPES;
        }

        int extendMagLevel = 0;
        boolean renderMount = false;
        int adapterCount = 0;
        for (int i = 0; i < 6; i++) {
            AttachmentType type = types[i];
            Tag outer = nbt != null ? nbt.m_128423_(keys[i]) : null;
            Tag idTag = null;
            Tag inner = null;
            Tag attachmentIdTag = null;
            if (outer instanceof CompoundTag outerCompound) {
                idTag = outerCompound.m_128423_("id");
                inner = outerCompound.m_128423_("tag");
                if (inner instanceof CompoundTag innerCompound) {
                    attachmentIdTag = innerCompound.m_128423_("AttachmentId");
                }
            }
            this.stannum$cachedOuterTags[i] = outer;
            this.stannum$cachedIdTags[i] = idTag;
            this.stannum$cachedInnerTags[i] = inner;
            this.stannum$cachedAttachmentIdTags[i] = attachmentIdTag;

            ItemStack attachmentItem = iGun.getAttachment(gunItem, type);
            if (attachmentItem.m_41619_()) {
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
                        renderMount = TacZGunRenderCache.isShowMount(index);
                    }
                    String adapterNode = index.getAdapterNodeName();
                    if (adapterNode != null) {
                        this.stannum$cachedAdapters[adapterCount++] = adapterNode;
                        this.adapterToRender.add(adapterNode);
                    }
                }
            }
        }

        this.stannum$cachedEpoch = epoch;
        this.stannum$cachedGunItemType = gunItemType;
        this.stannum$cachedGunId = gunId;
        this.stannum$cachedExtendMagLevel = extendMagLevel;
        this.stannum$cachedRenderMount = renderMount;
        this.stannum$cachedAdapterCount = adapterCount;
        this.stannum$cacheValid = true;
        this.currentExtendMagLevel = extendMagLevel;
        TacZGunRenderCache.setRenderMount(self, renderMount);
        return TacZGunRenderCache.EMPTY_ATTACHMENT_TYPES;
    }

    @Redirect(method = {RENDER_6, RENDER_11}, require = 0,
            at = @At(value = "INVOKE",
                    target = "Lcom/tacz/guns/util/RenderHelper;disableItemEntityStencilTest()V"))
    private void stannum$disableStencilIfUsed() {
        if (TacZGunRenderCache.shouldCleanupStencil()) {
            RenderHelper.disableItemEntityStencilTest();
        }
    }

    @Redirect(method = {RENDER_6, RENDER_11}, require = 0,
            at = @At(value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/systems/RenderSystem;clearStencil(I)V"))
    private void stannum$clearStencilValueIfUsed(int stencil) {
        if (TacZGunRenderCache.shouldCleanupStencil()) {
            RenderSystem.clearStencil(stencil);
        }
    }

    @Redirect(method = {RENDER_6, RENDER_11}, require = 0,
            at = @At(value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/systems/RenderSystem;clear(IZ)V"))
    private void stannum$clearStencilBufferIfUsed(int mask, boolean checkError) {
        if (TacZGunRenderCache.consumeStencilActive()) {
            RenderSystem.clear(mask, checkError);
        }
    }
}
