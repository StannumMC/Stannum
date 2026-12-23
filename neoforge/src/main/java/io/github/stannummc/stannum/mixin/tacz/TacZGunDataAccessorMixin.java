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
        if (!allowAttachmentType(gun, type)) return null;
        Tag outer = TacZGunRenderCache.data(gun).get(TacZGunRenderCache.attachmentKey(type));
        if (!(outer instanceof CompoundTag stack) || !(stack.get("components") instanceof CompoundTag components)) {
            return null;
        }
        String key = net.minecraft.core.component.DataComponents.CUSTOM_DATA.toString();
        return components.contains(key) ? components.getCompound(key).copy() : null;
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
