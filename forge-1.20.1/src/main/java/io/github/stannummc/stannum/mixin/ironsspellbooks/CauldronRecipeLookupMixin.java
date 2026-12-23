package io.github.stannummc.stannum.mixin.ironsspellbooks;

import io.redspace.ironsspellbooks.block.alchemist_cauldron.AlchemistCauldronRecipe;
import io.redspace.ironsspellbooks.block.alchemist_cauldron.AlchemistCauldronRecipeRegistry;
import io.redspace.ironsspellbooks.block.alchemist_cauldron.CauldronPlatformHelper;
import io.redspace.ironsspellbooks.config.ServerConfigs;
import io.redspace.ironsspellbooks.jei.AlchemistCauldronJeiRecipe;
import io.redspace.ironsspellbooks.jei.AlchemistCauldronRecipeMaker;
import mezz.jei.api.recipe.vanilla.IVanillaRecipeFactory;
import mezz.jei.api.runtime.IIngredientManager;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraftforge.common.brewing.BrewingRecipeRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

@Pseudo
@Mixin(value = AlchemistCauldronRecipeMaker.class, remap = false)
abstract class CauldronRecipeLookupMixin {
    @Shadow private static boolean isIngredient(ItemStack stack) { throw new AssertionError(); }
    @Shadow private static AlchemistCauldronJeiRecipe lambda$getCustomRecipes$2(
            ItemStack ingredient, AlchemistCauldronRecipe recipe) { throw new AssertionError(); }

    @Inject(method = "getCustomRecipes(Lmezz/jei/api/recipe/vanilla/IVanillaRecipeFactory;Lmezz/jei/api/runtime/IIngredientManager;)Ljava/util/stream/Stream;",
            at = @At("HEAD"), cancellable = true)
    private static void stannum$indexCustomRecipes(IVanillaRecipeFactory factory, IIngredientManager ingredients,
                                                   CallbackInfoReturnable<Stream<AlchemistCauldronJeiRecipe>> callback) {
        Map<Item, List<AlchemistCauldronRecipe>> byItem = new IdentityHashMap<>();
        for (AlchemistCauldronRecipe recipe : AlchemistCauldronRecipeRegistry.getRecipes()) {
            byItem.computeIfAbsent(recipe.getIngredient().m_41720_(), item -> new ArrayList<>()).add(recipe);
        }
        callback.setReturnValue(ingredients.getAllItemStacks().stream().flatMap(ingredient ->
                byItem.getOrDefault(ingredient.m_41720_(), List.of()).stream()
                        .filter(recipe -> CauldronPlatformHelper.itemMatches(ingredient, recipe.getIngredient()))
                        .map(recipe -> lambda$getCustomRecipes$2(ingredient, recipe))));
    }

    @Inject(method = "getPotionRecipes(Lmezz/jei/api/recipe/vanilla/IVanillaRecipeFactory;Lmezz/jei/api/runtime/IIngredientManager;)Ljava/util/stream/Stream;",
            at = @At("HEAD"), cancellable = true)
    private static void stannum$indexPotionCandidates(IVanillaRecipeFactory factory, IIngredientManager ingredients,
                                                      CallbackInfoReturnable<Stream<AlchemistCauldronJeiRecipe>> callback) {
        if (!ServerConfigs.ALLOW_CAULDRON_BREWING.get() || Minecraft.m_91087_().f_91073_ == null) {
            callback.setReturnValue(Stream.empty());
            return;
        }
        List<ItemStack> reagents = new ArrayList<>();
        List<ItemStack> potions = new ArrayList<>();
        for (ItemStack stack : ingredients.getAllItemStacks()) {
            if (isIngredient(stack)) {
                reagents.add(stack);
            }
            if (stack.m_41720_() instanceof PotionItem) {
                potions.add(stack);
            }
        }
        callback.setReturnValue(reagents.stream().flatMap(reagent -> potions.stream()
                .filter(potion -> BrewingRecipeRegistry.hasOutput(potion, reagent))
                .map(potion -> new AlchemistCauldronJeiRecipe(
                        List.of(reagent), List.of(BrewingRecipeRegistry.getOutput(potion, reagent)), List.of(potion)))));
    }
}
