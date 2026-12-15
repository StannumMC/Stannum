package io.github.stannummc.stannum.mixin.tacz;

import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.api.item.gun.AbstractGunItem;
import com.tacz.guns.api.item.nbt.GunItemDataAccessor;
import com.tacz.guns.item.ModernKineticGunItem;
import io.github.stannummc.stannum.compat.tacz.TacZGunRenderCache;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(value = ModernKineticGunItem.class, remap = false)
abstract class TacZGunDataAccessorMixin extends AbstractGunItem implements GunItemDataAccessor {
    private TacZGunDataAccessorMixin(Properties properties) {
        super(properties);
    }

    @Override
    public ResourceLocation getGunId(ItemStack gun) {
        return TacZGunRenderCache.getGunId(gun);
    }

    @Override
    public ResourceLocation getGunDisplayId(ItemStack gun) {
        return TacZGunRenderCache.getGunDisplayId(gun);
    }

    @Override
    public CompoundTag getAttachmentTag(ItemStack gun, AttachmentType type) {
        if (!TacZGunRenderCache.ID_CACHE_ENABLED && !TacZGunRenderCache.ATTACHMENT_CACHE_ENABLED) {
            if (!allowAttachmentType(gun, type)) {
                return null;
            }
            CompoundTag nbt = gun.m_41784_();
            String key = GUN_ATTACHMENT_BASE + type.name();
            if (nbt.m_128425_(key, 10)) {
                CompoundTag allItemStackTag = nbt.m_128469_(key);
                if (allItemStackTag.m_128425_("tag", 10)) {
                    return allItemStackTag.m_128469_("tag");
                }
            }
            return null;
        }
        CompoundTag nbt = gun.m_41783_();
        if (nbt == null) {
            return null;
        }
        Tag outer = nbt.m_128423_(TacZGunRenderCache.attachmentKey(type));
        if (!(outer instanceof CompoundTag allItemStackTag)) {
            return null;
        }
        Tag inner = allItemStackTag.m_128423_("tag");
        if (!(inner instanceof CompoundTag innerCompound)) {
            return null;
        }
        return allowAttachmentType(gun, type) ? innerCompound : null;
    }

    @Override
    public ItemStack getAttachment(ItemStack gun, AttachmentType type) {
        if (!TacZGunRenderCache.ID_CACHE_ENABLED && !TacZGunRenderCache.ATTACHMENT_CACHE_ENABLED) {
            if (!allowAttachmentType(gun, type)) {
                return ItemStack.f_41583_;
            }
            CompoundTag nbt = gun.m_41784_();
            String key = GUN_ATTACHMENT_BASE + type.name();
            if (nbt.m_128425_(key, 10)) {
                return ItemStack.m_41712_(nbt.m_128469_(key));
            }
            return ItemStack.f_41583_;
        }
        CompoundTag nbt = gun.m_41783_();
        if (nbt == null) {
            return ItemStack.f_41583_;
        }
        Tag outer = nbt.m_128423_(TacZGunRenderCache.attachmentKey(type));
        if (!(outer instanceof CompoundTag attachmentCompound)) {
            return ItemStack.f_41583_;
        }
        return allowAttachmentType(gun, type) ? ItemStack.m_41712_(attachmentCompound) : ItemStack.f_41583_;
    }

    @Override
    public ResourceLocation getAttachmentId(ItemStack gun, AttachmentType type) {
        CompoundTag attachmentTag = getAttachmentTag(gun, type);
        if (attachmentTag != null) {
            return TacZGunRenderCache.getAttachmentIdFromTag(attachmentTag);
        }
        return DefaultAssets.EMPTY_ATTACHMENT_ID;
    }
}
