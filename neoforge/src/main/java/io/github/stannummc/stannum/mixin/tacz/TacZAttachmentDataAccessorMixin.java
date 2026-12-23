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
    public int getLaserColor(ItemStack attachmentStack) {
        CompoundTag data = TacZGunRenderCache.data(attachmentStack);
        return data.contains(LASER_COLOR_TAG, 3) ? data.getInt(LASER_COLOR_TAG) : 0xFF0000;
    }
}
