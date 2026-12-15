package io.github.stannummc.stannum.mixin.tacz;

import com.tacz.guns.api.item.nbt.AttachmentItemDataAccessor;
import com.tacz.guns.item.AttachmentItem;
import io.github.stannummc.stannum.compat.tacz.TacZGunRenderCache;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(value = AttachmentItem.class, remap = false)
abstract class TacZAttachmentDataAccessorMixin extends Item implements AttachmentItemDataAccessor {
    private TacZAttachmentDataAccessorMixin(Properties properties) {
        super(properties);
    }

    @Override
    public ResourceLocation getAttachmentId(ItemStack attachmentStack) {
        return TacZGunRenderCache.getAttachmentId(attachmentStack);
    }

    @Deprecated
    @Override
    public ResourceLocation getSkinId(ItemStack attachmentStack) {
        return TacZGunRenderCache.getAttachmentSkinId(attachmentStack);
    }

    @Override
    public int getZoomNumber(ItemStack attachmentStack) {
        if (!TacZGunRenderCache.ID_CACHE_ENABLED) {
            return AttachmentItemDataAccessor.getZoomNumberFromTag(attachmentStack.m_41784_());
        }
        return AttachmentItemDataAccessor.getZoomNumberFromTag(attachmentStack.m_41783_());
    }

    @Override
    public boolean hasCustomLaserColor(ItemStack attachmentStack) {
        if (!TacZGunRenderCache.ID_CACHE_ENABLED) {
            return attachmentStack.m_41784_().m_128425_(LASER_COLOR_TAG, 3);
        }
        CompoundTag nbt = attachmentStack.m_41783_();
        return nbt != null && nbt.m_128425_(LASER_COLOR_TAG, 3);
    }

    @Override
    public int getLaserColor(ItemStack attachmentStack) {
        if (!TacZGunRenderCache.ID_CACHE_ENABLED) {
            CompoundTag nbt = attachmentStack.m_41784_();
            return hasCustomLaserColor(attachmentStack) ? nbt.m_128451_(LASER_COLOR_TAG) : 0xFF0000;
        }
        CompoundTag nbt = attachmentStack.m_41783_();
        if (nbt == null || !nbt.m_128425_(LASER_COLOR_TAG, 3)) {
            return 0xFF0000;
        }
        return nbt.m_128451_(LASER_COLOR_TAG);
    }
}
