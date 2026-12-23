package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.ally.spider.AbstractSpiderServant;
import com.Polarice3.Goety.common.entities.neutral.VampireBat;
import com.Polarice3.Goety.common.entities.projectiles.AbstractCyclone;
import io.github.stannummc.stannum.compat.goety.entity.GoetyUuidLookup;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.ref.WeakReference;
import java.util.UUID;

@Mixin(value = {AbstractSpiderServant.class, VampireBat.class, AbstractCyclone.class}, remap = false)
public abstract class GoetyEntityAuxOwnerCacheMixin {

    @Unique
    private WeakReference<LivingEntity> stannum$cachedOwnerRef;

    @Unique
    private UUID stannum$cachedOwnerUuid;

    @Unique
    private int stannum$cachedOwnerTick = Integer.MIN_VALUE;

    @Inject(method = "setOwnerId", at = @At("HEAD"))
    private void stannum$invalidateAuxOwnerCache(UUID uuid, CallbackInfo ci) {
        if (uuid == null || !uuid.equals(this.stannum$cachedOwnerUuid)) {
            this.stannum$cachedOwnerRef = null;
            this.stannum$cachedOwnerUuid = null;
            this.stannum$cachedOwnerTick = Integer.MIN_VALUE;
        }
    }

    @Redirect(
            method = "getTrueOwner",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/utils/EntityFinder;getLivingEntityByUuiD(Ljava/util/UUID;)Lnet/minecraft/world/entity/LivingEntity;"))
    private LivingEntity stannum$resolveAuxTrueOwner(UUID uuid) {
        if (uuid == null) {
            return null;
        }
        Entity self = (Entity) (Object) this;
        if (GoetyUuidLookup.isCachedOwnerValid(
                self,
                uuid,
                this.stannum$cachedOwnerUuid,
                this.stannum$cachedOwnerTick,
                this.stannum$cachedOwnerRef)) {
            return this.stannum$cachedOwnerRef != null ? this.stannum$cachedOwnerRef.get() : null;
        }
        LivingEntity resolved = GoetyUuidLookup.resolveLivingEntity(self.m_9236_(), uuid);
        this.stannum$cachedOwnerUuid = uuid;
        this.stannum$cachedOwnerTick = self.f_19797_;
        this.stannum$cachedOwnerRef = resolved != null ? new WeakReference<>(resolved) : null;
        return resolved;
    }
}
