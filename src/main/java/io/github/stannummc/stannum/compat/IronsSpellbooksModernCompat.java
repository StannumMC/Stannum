package io.github.stannummc.stannum.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fluids.FluidStack;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * MethodHandle-backed JEI potion recipe fast path for Iron's Spells 'n Spellbooks 3.16+
 * ({@code AlchemistCauldronRecipeMaker#getPotionRecipes}).
 *
 * Hoists {@code getBrewingReagents()}, {@code Item#m_7968_()} ({@code getDefaultInstance}), and
 * {@code Ingredient#m_43929_} ({@code Ingredient.of}) once per recipe-registration pass instead of
 * rebuilding the distinct reagent stream and wrapper objects ~180 times across every potion bottle variant,
 * while preserving exact output elements and ordering.
 */
public final class IronsSpellbooksModernCompat {
    public static final String SERVER_CONFIGS_CLASS =
            "io.redspace.ironsspellbooks.config.ServerConfigs";
    public static final String RECIPE_MAKER_CLASS =
            "io.redspace.ironsspellbooks.jei.AlchemistCauldronRecipeMaker";
    public static final String JEI_RECIPE_CLASS =
            "io.redspace.ironsspellbooks.jei.AlchemistCauldronJeiRecipe";
    public static final String FLUID_HELPER_CLASS =
            "io.redspace.ironsspellbooks.api.backwards_compat.FluidHelper";
    public static final String POTION_FLUID_CLASS =
            "io.redspace.ironsspellbooks.fluids.PotionFluid";

    private static volatile Binding cachedBinding;

    private IronsSpellbooksModernCompat() {}

    @FunctionalInterface
    public interface ThrowingBiFunction<A, B, R> {
        R apply(A a, B b) throws Throwable;
    }

    @FunctionalInterface
    public interface ThrowingFunction<A, R> {
        R apply(A a) throws Throwable;
    }

    @FunctionalInterface
    public interface RecipeAssembler<I, F, S, T> {
        T create(I itemIn, F fluidIn, List<F> results, S byproduct) throws Throwable;
    }

    public static boolean isBindingUsable(ClassLoader loader) {
        return loader != null && bindingFor(loader).usable;
    }

    public static MethodHandle jeiRecipeConstructor(ClassLoader loader) {
        return loader == null ? null : bindingFor(loader).newJeiRecipe;
    }

    /**
     * Builds the optimized potion recipe stream for {@code AlchemistCauldronRecipeMaker#getPotionRecipes},
     * or returns {@code null} if any modern Iron's Spells handle is unavailable so the caller falls back
     * to the upstream implementation.
     */
    @SuppressWarnings("unchecked")
    public static <T> Stream<T> getPotionRecipes(Class<?> recipeMakerClass) {
        if (recipeMakerClass == null) {
            return null;
        }
        Binding binding = bindingFor(recipeMakerClass.getClassLoader());
        if (!binding.usable) {
            return null;
        }
        final boolean allowed;
        try {
            ForgeConfigSpec.ConfigValue<?> configValue =
                    (ForgeConfigSpec.ConfigValue<?>) binding.allowCauldronBrewing.invokeExact();
            allowed = Boolean.TRUE.equals(configValue.get());
        } catch (Throwable unexpected) {
            return null;
        }
        if (!allowed) {
            return Stream.empty();
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc == null || mc.f_91073_ == null) {
            return Stream.empty();
        }

        try {
            Stream<Item> reagentStream = (Stream<Item>) binding.getBrewingReagents.invokeExact();
            if (reagentStream == null) {
                return null;
            }
            List<T> built = collectPotionRecipes(
                    BuiltInRegistries.f_256980_.m_203611_(),
                    Items.f_42589_,
                    Items.f_42736_,
                    Items.f_42739_,
                    (bottle, holder) -> (ItemStack) binding.createPotionStack.invokeExact(bottle, (Holder<?>) holder),
                    reagentStream,
                    Item::m_7968_,
                    item -> Ingredient.m_43929_(item),
                    PotionBrewing::m_43508_,
                    PotionBrewing::m_43529_,
                    stack -> (FluidStack) binding.potionFluidFrom.invokeExact(stack),
                    (ing, fluidIn, results, byproduct) ->
                            (T) binding.newJeiRecipe.invokeExact(ing, fluidIn, results, byproduct),
                    ItemStack.f_41583_
            );
            return built.stream();
        } catch (Throwable unexpected) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    public static <P, B, R, S, I, F, T> List<T> collectPotionRecipes(
            Stream<? extends P> potionHolders,
            B regularBottle,
            B splashBottle,
            B lingeringBottle,
            ThrowingBiFunction<B, P, S> createPotionStack,
            Stream<R> reagentStream,
            Function<R, S> defaultStackFn,
            Function<R, I> ingredientFn,
            BiPredicate<S, S> hasMixFn,
            BiFunction<S, S, S> mixFn,
            ThrowingFunction<S, F> potionFluidFrom,
            RecipeAssembler<I, F, S, T> recipeAssembler,
            S emptyByproduct
    ) throws Throwable {
        List<R> rawReagents = reagentStream.toList();
        if (rawReagents.isEmpty()) {
            return List.of();
        }
        int maxReagents = rawReagents.size();
        S[] reagentStacks = (S[]) new Object[maxReagents];
        I[] reagentIngredients = (I[]) new Object[maxReagents];
        int reagentCount = 0;
        for (int i = 0; i < maxReagents; i++) {
            R reagent = rawReagents.get(i);
            if (reagent != null) {
                reagentStacks[reagentCount] = defaultStackFn.apply(reagent);
                reagentIngredients[reagentCount] = ingredientFn.apply(reagent);
                reagentCount++;
            }
        }
        if (reagentCount == 0) {
            return List.of();
        }

        List<? extends P> holders = potionHolders.toList();
        if (holders.isEmpty()) {
            return List.of();
        }

        List<T> recipes = new ArrayList<>(holders.size() * 3);
        for (int h = 0, hSize = holders.size(); h < hSize; h++) {
            P holder = holders.get(h);
            S regular = createPotionStack.apply(regularBottle, holder);
            S splash = createPotionStack.apply(splashBottle, holder);
            S lingering = createPotionStack.apply(lingeringBottle, holder);

            appendMatchingRecipes(regular, reagentCount, reagentStacks, reagentIngredients,
                    hasMixFn, mixFn, potionFluidFrom, recipeAssembler, emptyByproduct, recipes);
            appendMatchingRecipes(splash, reagentCount, reagentStacks, reagentIngredients,
                    hasMixFn, mixFn, potionFluidFrom, recipeAssembler, emptyByproduct, recipes);
            appendMatchingRecipes(lingering, reagentCount, reagentStacks, reagentIngredients,
                    hasMixFn, mixFn, potionFluidFrom, recipeAssembler, emptyByproduct, recipes);
        }
        return recipes;
    }

    private static <S, I, F, T> void appendMatchingRecipes(
            S potion,
            int reagentCount,
            S[] reagentStacks,
            I[] reagentIngredients,
            BiPredicate<S, S> hasMixFn,
            BiFunction<S, S, S> mixFn,
            ThrowingFunction<S, F> potionFluidFrom,
            RecipeAssembler<I, F, S, T> recipeAssembler,
            S emptyByproduct,
            List<T> out
    ) throws Throwable {
        for (int r = 0; r < reagentCount; r++) {
            S reagentStack = reagentStacks[r];
            // Upstream lambda$getPotionRecipes$4: PotionBrewing.hasMix(potion, reagent.getDefaultInstance())
            if (hasMixFn.test(potion, reagentStack)) {
                F fluidIn = potionFluidFrom.apply(potion);
                // Upstream lambda$getPotionRecipes$5: PotionBrewing.mix(reagent.getDefaultInstance(), potion)
                S mixed = mixFn.apply(reagentStack, potion);
                F fluidOut = potionFluidFrom.apply(mixed);
                out.add(recipeAssembler.create(
                        reagentIngredients[r],
                        fluidIn,
                        List.of(fluidOut),
                        emptyByproduct));
            }
        }
    }

    private static Binding bindingFor(ClassLoader loader) {
        Binding current = cachedBinding;
        if (current != null && current.loader == loader) {
            return current;
        }
        Binding resolved = resolveBinding(loader);
        cachedBinding = resolved;
        return resolved;
    }

    private static Binding resolveBinding(ClassLoader loader) {
        if (loader == null) {
            return Binding.unavailable(null);
        }
        try {
            Class<?> serverConfigs = Class.forName(SERVER_CONFIGS_CLASS, false, loader);
            Class<?> recipeMaker = Class.forName(RECIPE_MAKER_CLASS, false, loader);
            Class<?> jeiRecipe = Class.forName(JEI_RECIPE_CLASS, false, loader);
            Class<?> fluidHelper = Class.forName(FLUID_HELPER_CLASS, false, loader);
            Class<?> potionFluid = Class.forName(POTION_FLUID_CLASS, false, loader);

            MethodHandles.Lookup publicLookup = MethodHandles.publicLookup();
            MethodHandle allowBrewing = publicLookup.findStaticGetter(
                            serverConfigs, "ALLOW_CAULDRON_BREWING", ForgeConfigSpec.ConfigValue.class)
                    .asType(MethodType.methodType(ForgeConfigSpec.ConfigValue.class));

            Method reagentsMethod = recipeMaker.getDeclaredMethod("getBrewingReagents");
            reagentsMethod.setAccessible(true);
            MethodHandle getBrewingReagents = MethodHandles.lookup().unreflect(reagentsMethod)
                    .asType(MethodType.methodType(Stream.class));

            MethodHandle createPotionStack = publicLookup.findStatic(
                            fluidHelper, "createItemStack",
                            MethodType.methodType(ItemStack.class, Item.class, Holder.class))
                    .asType(MethodType.methodType(ItemStack.class, Item.class, Holder.class));

            MethodHandle potionFluidFrom = publicLookup.findStatic(
                            potionFluid, "from",
                            MethodType.methodType(FluidStack.class, ItemStack.class))
                    .asType(MethodType.methodType(FluidStack.class, ItemStack.class));

            MethodHandle newJeiRecipe = publicLookup.findConstructor(
                            jeiRecipe,
                            MethodType.methodType(void.class,
                                    Ingredient.class, FluidStack.class, List.class, ItemStack.class))
                    .asType(MethodType.methodType(Object.class,
                            Ingredient.class, FluidStack.class, List.class, ItemStack.class));

            return new Binding(loader, allowBrewing, getBrewingReagents,
                    createPotionStack, potionFluidFrom, newJeiRecipe, true);
        } catch (Throwable incompatible) {
            return Binding.unavailable(loader);
        }
    }

    private record Binding(
            ClassLoader loader,
            MethodHandle allowCauldronBrewing,
            MethodHandle getBrewingReagents,
            MethodHandle createPotionStack,
            MethodHandle potionFluidFrom,
            MethodHandle newJeiRecipe,
            boolean usable
    ) {
        static Binding unavailable(ClassLoader loader) {
            return new Binding(loader, null, null, null, null, null, false);
        }
    }
}
