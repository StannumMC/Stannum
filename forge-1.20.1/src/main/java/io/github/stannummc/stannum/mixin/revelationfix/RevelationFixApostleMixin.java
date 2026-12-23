package io.github.stannummc.stannum.mixin.revelationfix;

import com.Polarice3.Goety.common.entities.boss.Apostle;
import com.Polarice3.Goety.common.entities.hostile.cultists.SpellCastingCultist;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import z1gned.goetyrevelation.util.ApollyonAbilityHelper;

/**
 * Reuses the translated Apostle title and skips setting the same Component again.
 * RevelationFix 4.0 resolves translations in the title helper, so a language reload must refresh the cached title.
 */
@Mixin(value = Apostle.class, priority = 2000, remap = false)
public abstract class RevelationFixApostleMixin extends SpellCastingCultist {
    @Unique
    private static final String TICK_ABILITY = "@stannum:merged(com.mega.revelationfix.mixin.gr.ApostleMixin"
            + "#tickAbility(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V)";
    @Unique
    private static final String TITLE_COMPONENT = "@stannum:merged(com.mega.revelationfix.mixin.gr.ApostleMixin"
            + "#allTitlesApostle_1_20_1$getNameComponent()Lnet/minecraft/network/chat/Component;)";

    @Unique
    private int stannum$cachedTitleNumber = Integer.MIN_VALUE;
    @Unique
    private boolean stannum$cachedInNether;
    @Unique
    private boolean stannum$cachedAddedToWorld;
    @Unique
    private Language stannum$cachedLanguage;
    @Unique
    private Component stannum$cachedTitleComponent;

    protected RevelationFixApostleMixin(EntityType<? extends SpellCastingCultist> type, Level level) {
        super(type, level);
    }

    @Shadow(remap = false)
    public abstract boolean isInNether();

    @Dynamic("Merged onto Apostle by RevelationFix ApostleMixin (allTitlesApostle_1_20_1$getNameComponent)")
    @Inject(
            method = TITLE_COMPONENT,
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void stannum$returnCachedTitleComponent(CallbackInfoReturnable<Component> cir) {
        if (this.stannum$cachedTitleComponent != null && this instanceof ApollyonAbilityHelper helper) {
            int title = helper.allTitleApostle$getTitleNumber();
            boolean inNether = this.isInNether();
            boolean added = this.isAddedToWorld();
            if (title == this.stannum$cachedTitleNumber
                    && inNether == this.stannum$cachedInNether
                    && added == this.stannum$cachedAddedToWorld
                    && this.stannum$cachedLanguage == Language.m_128107_()) {
                cir.setReturnValue(this.stannum$cachedTitleComponent);
            }
        }
    }

    @Dynamic("Merged onto Apostle by RevelationFix ApostleMixin (allTitlesApostle_1_20_1$getNameComponent)")
    @Inject(
            method = TITLE_COMPONENT,
            at = @At("RETURN"),
            require = 0
    )
    private void stannum$storeCachedTitleComponent(CallbackInfoReturnable<Component> cir) {
        Component computed = cir.getReturnValue();
        if (computed != null && this instanceof ApollyonAbilityHelper helper) {
            this.stannum$cachedTitleNumber = helper.allTitleApostle$getTitleNumber();
            this.stannum$cachedInNether = this.isInNether();
            this.stannum$cachedAddedToWorld = this.isAddedToWorld();
            this.stannum$cachedLanguage = Language.m_128107_();
            this.stannum$cachedTitleComponent = computed;
        }
    }

    @Dynamic("Merged onto Apostle by RevelationFix ApostleMixin (@Inject tickAbility)")
    @Redirect(
            method = TICK_ABILITY,
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/common/entities/boss/Apostle;m_6593_(Lnet/minecraft/network/chat/Component;)V"
            ),
            require = 0
    )
    private void stannum$dedupSetCustomName(Apostle self, Component name) {
        if (self.m_7770_() != name) {
            self.m_6593_(name);
        }
    }
}
