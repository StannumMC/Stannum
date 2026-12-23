package io.github.stannummc.stannum.mixin.ironsspellbooks;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.alchemy.PotionBrewing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;
import java.util.stream.Stream;

@Pseudo
@Mixin(targets = "io.redspace.ironsspellbooks.jei.AlchemistCauldronRecipeMaker", remap = false)
abstract class CauldronRecipeLookupModernMixin {
    @Shadow private static Stream<Item> getBrewingReagents(PotionBrewing brewing) {
        throw new AssertionError();
    }

    @Unique private static final ThreadLocal<List<Item>> STANNUM_REAGENTS = new ThreadLocal<>();

    // The stream is lazy. Scope the snapshot to collection, not creation, of the JEI recipe list.
    @Redirect(method = "getRecipes", at = @At(value = "INVOKE",
            target = "Ljava/util/stream/Stream;toList()Ljava/util/List;"))
    private static List<?> stannum$collect(Stream<?> stream) {
        var previous = STANNUM_REAGENTS.get();
        STANNUM_REAGENTS.set(List.of());
        try {
            return stream.toList();
        } finally {
            if (previous == null) STANNUM_REAGENTS.remove();
            else STANNUM_REAGENTS.set(previous);
        }
    }

    @Redirect(method = "lambda$getPotionRecipes$5", at = @At(value = "INVOKE",
            target = "Lio/redspace/ironsspellbooks/jei/AlchemistCauldronRecipeMaker;getBrewingReagents(Lnet/minecraft/world/item/alchemy/PotionBrewing;)Ljava/util/stream/Stream;"))
    private static Stream<Item> stannum$brewingReagents(PotionBrewing brewing) {
        var reagents = STANNUM_REAGENTS.get();
        if (reagents == null) return getBrewingReagents(brewing);
        if (reagents.isEmpty()) {
            reagents = getBrewingReagents(brewing).toList();
            STANNUM_REAGENTS.set(reagents);
        }
        return reagents.stream();
    }
}
