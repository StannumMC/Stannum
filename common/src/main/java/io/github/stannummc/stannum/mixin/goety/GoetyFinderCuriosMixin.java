package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.utils.CuriosFinder;
import io.github.stannummc.stannum.compat.goety.entity.GoetyOwnerCrownCache;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CuriosFinder.class, remap = false)
public abstract class GoetyFinderCuriosMixin {

    @Unique
    private static void stannum$tryGet(LivingEntity entity, int bit, CallbackInfoReturnable<Boolean> cir) {
        if (entity instanceof Player player) {
            int cached = GoetyOwnerCrownCache.getCached(player, bit);
            if (cached >= 0) {
                cir.setReturnValue(cached == 1);
            }
        }
    }

    @Unique
    private static void stannum$store(LivingEntity entity, int bit, CallbackInfoReturnable<Boolean> cir) {
        if (entity instanceof Player player) {
            GoetyOwnerCrownCache.putCached(player, bit, cir.getReturnValueZ());
        }
    }

    @Inject(method = "hasFrostCrown", at = @At("HEAD"), cancellable = true)
    private static void stannum$headFrostCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_FROST_CROWN, cir);
    }

    @Inject(method = "hasFrostCrown", at = @At("RETURN"))
    private static void stannum$retFrostCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_FROST_CROWN, cir);
    }

    @Inject(method = "hasWindCrown", at = @At("HEAD"), cancellable = true)
    private static void stannum$headWindCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_WIND_CROWN, cir);
    }

    @Inject(method = "hasWindCrown", at = @At("RETURN"))
    private static void stannum$retWindCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_WIND_CROWN, cir);
    }

    @Inject(method = "hasStormCrown", at = @At("HEAD"), cancellable = true)
    private static void stannum$headStormCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_STORM_CROWN, cir);
    }

    @Inject(method = "hasStormCrown", at = @At("RETURN"))
    private static void stannum$retStormCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_STORM_CROWN, cir);
    }

    @Inject(method = "hasWildCrown", at = @At("HEAD"), cancellable = true)
    private static void stannum$headWildCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_WILD_CROWN, cir);
    }

    @Inject(method = "hasWildCrown", at = @At("RETURN"))
    private static void stannum$retWildCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_WILD_CROWN, cir);
    }

    @Inject(method = "hasAmethystNecklace", at = @At("HEAD"), cancellable = true)
    private static void stannum$headAmethystNecklace(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_AMETHYST_NECKLACE, cir);
    }

    @Inject(method = "hasAmethystNecklace", at = @At("RETURN"))
    private static void stannum$retAmethystNecklace(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_AMETHYST_NECKLACE, cir);
    }

    @Inject(method = "hasNetherCrown", at = @At("HEAD"), cancellable = true)
    private static void stannum$headNetherCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_NETHER_CROWN, cir);
    }

    @Inject(method = "hasNetherCrown", at = @At("RETURN"))
    private static void stannum$retNetherCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_NETHER_CROWN, cir);
    }

    @Inject(method = "hasAbyssCrown", at = @At("HEAD"), cancellable = true)
    private static void stannum$headAbyssCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_ABYSS_CROWN, cir);
    }

    @Inject(method = "hasAbyssCrown", at = @At("RETURN"))
    private static void stannum$retAbyssCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_ABYSS_CROWN, cir);
    }

    @Inject(method = "hasVoidCrown", at = @At("HEAD"), cancellable = true)
    private static void stannum$headVoidCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_VOID_CROWN, cir);
    }

    @Inject(method = "hasVoidCrown", at = @At("RETURN"))
    private static void stannum$retVoidCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_VOID_CROWN, cir);
    }

    @Inject(method = "hasUndeadCrown", at = @At("HEAD"), cancellable = true)
    private static void stannum$headUndeadCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_UNDEAD_CROWN, cir);
    }

    @Inject(method = "hasUndeadCrown", at = @At("RETURN"))
    private static void stannum$retUndeadCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_UNDEAD_CROWN, cir);
    }

    @Inject(method = "hasNecroCrown", at = @At("HEAD"), cancellable = true)
    private static void stannum$headNecroCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_NECRO_CROWN, cir);
    }

    @Inject(method = "hasNecroCrown", at = @At("RETURN"))
    private static void stannum$retNecroCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_NECRO_CROWN, cir);
    }

    @Inject(method = "hasNamelessCrown", at = @At("HEAD"), cancellable = true)
    private static void stannum$headNamelessCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_NAMELESS_CROWN, cir);
    }

    @Inject(method = "hasNamelessCrown", at = @At("RETURN"))
    private static void stannum$retNamelessCrown(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_NAMELESS_CROWN, cir);
    }

    @Inject(method = "hasAbyssRobes", at = @At("HEAD"), cancellable = true)
    private static void stannum$headAbyssRobes(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_ABYSS_ROBES, cir);
    }

    @Inject(method = "hasAbyssRobes", at = @At("RETURN"))
    private static void stannum$retAbyssRobes(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_ABYSS_ROBES, cir);
    }

    @Inject(method = "hasWildRobe", at = @At("HEAD"), cancellable = true)
    private static void stannum$headWildRobe(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_WILD_ROBE, cir);
    }

    @Inject(method = "hasWildRobe", at = @At("RETURN"))
    private static void stannum$retWildRobe(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_WILD_ROBE, cir);
    }

    @Inject(method = "hasGeoRobe", at = @At("HEAD"), cancellable = true)
    private static void stannum$headGeoRobe(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_GEO_ROBE, cir);
    }

    @Inject(method = "hasGeoRobe", at = @At("RETURN"))
    private static void stannum$retGeoRobe(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_GEO_ROBE, cir);
    }

    @Inject(method = "hasFrostRobes", at = @At("HEAD"), cancellable = true)
    private static void stannum$headFrostRobes(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_FROST_ROBES, cir);
    }

    @Inject(method = "hasFrostRobes", at = @At("RETURN"))
    private static void stannum$retFrostRobes(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_FROST_ROBES, cir);
    }

    @Inject(method = "hasWindRobes", at = @At("HEAD"), cancellable = true)
    private static void stannum$headWindRobes(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_WIND_ROBES, cir);
    }

    @Inject(method = "hasWindRobes", at = @At("RETURN"))
    private static void stannum$retWindRobes(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_WIND_ROBES, cir);
    }

    @Inject(method = "hasWindyRobes", at = @At("HEAD"), cancellable = true)
    private static void stannum$headWindyRobes(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_WINDY_ROBES, cir);
    }

    @Inject(method = "hasWindyRobes", at = @At("RETURN"))
    private static void stannum$retWindyRobes(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_WINDY_ROBES, cir);
    }

    @Inject(method = "hasStormRobes", at = @At("HEAD"), cancellable = true)
    private static void stannum$headStormRobes(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_STORM_ROBES, cir);
    }

    @Inject(method = "hasStormRobes", at = @At("RETURN"))
    private static void stannum$retStormRobes(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_STORM_ROBES, cir);
    }

    @Inject(method = "hasNetherRobe", at = @At("HEAD"), cancellable = true)
    private static void stannum$headNetherRobe(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_NETHER_ROBE, cir);
    }

    @Inject(method = "hasNetherRobe", at = @At("RETURN"))
    private static void stannum$retNetherRobe(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_NETHER_ROBE, cir);
    }

    @Inject(method = "hasVoidRobe", at = @At("HEAD"), cancellable = true)
    private static void stannum$headVoidRobe(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_VOID_ROBE, cir);
    }

    @Inject(method = "hasVoidRobe", at = @At("RETURN"))
    private static void stannum$retVoidRobe(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_VOID_ROBE, cir);
    }

    @Inject(method = "hasUndeadCape", at = @At("HEAD"), cancellable = true)
    private static void stannum$headUndeadCape(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_UNDEAD_CAPE, cir);
    }

    @Inject(method = "hasUndeadCape", at = @At("RETURN"))
    private static void stannum$retUndeadCape(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_UNDEAD_CAPE, cir);
    }

    @Inject(method = "hasNecroCape", at = @At("HEAD"), cancellable = true)
    private static void stannum$headNecroCape(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_NECRO_CAPE, cir);
    }

    @Inject(method = "hasNecroCape", at = @At("RETURN"))
    private static void stannum$retNecroCape(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_NECRO_CAPE, cir);
    }

    @Inject(method = "hasNamelessCape", at = @At("HEAD"), cancellable = true)
    private static void stannum$headNamelessCape(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_NAMELESS_CAPE, cir);
    }

    @Inject(method = "hasNamelessCape", at = @At("RETURN"))
    private static void stannum$retNamelessCape(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_NAMELESS_CAPE, cir);
    }

    @Inject(method = "hasUnholyHat", at = @At("HEAD"), cancellable = true)
    private static void stannum$headUnholyHat(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_UNHOLY_HAT, cir);
    }

    @Inject(method = "hasUnholyHat", at = @At("RETURN"))
    private static void stannum$retUnholyHat(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_UNHOLY_HAT, cir);
    }

    @Inject(method = "hasUnholyRobe", at = @At("HEAD"), cancellable = true)
    private static void stannum$headUnholyRobe(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_UNHOLY_ROBE, cir);
    }

    @Inject(method = "hasUnholyRobe", at = @At("RETURN"))
    private static void stannum$retUnholyRobe(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_UNHOLY_ROBE, cir);
    }

    @Inject(method = "hasDarkRobe", at = @At("HEAD"), cancellable = true)
    private static void stannum$headDarkRobe(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_DARK_ROBE, cir);
    }

    @Inject(method = "hasDarkRobe", at = @At("RETURN"))
    private static void stannum$retDarkRobe(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_DARK_ROBE, cir);
    }

    @Inject(method = "hasMagicHat", at = @At("HEAD"), cancellable = true)
    private static void stannum$headMagicHat(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_MAGIC_HAT, cir);
    }

    @Inject(method = "hasMagicHat", at = @At("RETURN"))
    private static void stannum$retMagicHat(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_MAGIC_HAT, cir);
    }

    @Inject(method = "hasIllusionRobe", at = @At("HEAD"), cancellable = true)
    private static void stannum$headIllusionRobe(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_ILLUSION_ROBE, cir);
    }

    @Inject(method = "hasIllusionRobe", at = @At("RETURN"))
    private static void stannum$retIllusionRobe(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_ILLUSION_ROBE, cir);
    }

    @Inject(method = "hasWitchHat", at = @At("HEAD"), cancellable = true)
    private static void stannum$headWitchHat(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_WITCH_HAT, cir);
    }

    @Inject(method = "hasWitchHat", at = @At("RETURN"))
    private static void stannum$retWitchHat(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_WITCH_HAT, cir);
    }

    @Inject(method = "hasWitchRobe", at = @At("HEAD"), cancellable = true)
    private static void stannum$headWitchRobe(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_WITCH_ROBE, cir);
    }

    @Inject(method = "hasWitchRobe", at = @At("RETURN"))
    private static void stannum$retWitchRobe(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_WITCH_ROBE, cir);
    }

    @Inject(method = "hasWarlockRobe", at = @At("HEAD"), cancellable = true)
    private static void stannum$headWarlockRobe(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$tryGet(e, GoetyOwnerCrownCache.BIT_WARLOCK_ROBE, cir);
    }

    @Inject(method = "hasWarlockRobe", at = @At("RETURN"))
    private static void stannum$retWarlockRobe(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
        stannum$store(e, GoetyOwnerCrownCache.BIT_WARLOCK_ROBE, cir);
    }
}
