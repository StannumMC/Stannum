package io.github.stannummc.stannum.compat.goety.common;

import com.Polarice3.Goety.common.blocks.entities.BrewCauldronBlockEntity;
import com.Polarice3.Goety.common.blocks.entities.NecroBrazierBlockEntity;
import com.Polarice3.Goety.common.blocks.entities.SoulCandlestickBlockEntity;
import com.Polarice3.Goety.common.entities.ally.illager.SpellcasterIllagerServant;
import com.Polarice3.Goety.common.ritual.RitualChecker;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

public final class GoetyCommonCompat {


    private static final Map<Level, Map<EntityType<?>, Entity>> DUMMY_ENTITIES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ConcurrentHashMap<EntityType<?>, Boolean> IS_MOB_TYPE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<EntityType<?>, Boolean> IS_SPELLCASTER_ILLAGER = new ConcurrentHashMap<>();

    static {
        GoetyLevelCleanup.register(GoetyCommonCompat::clearLevel, GoetyCommonCompat::clearAll);
    }

    static final class VersionBridge {
        static final Class<?> SOUL_CANDLE_INTERFACE;
        static final MethodHandle SOUL_CANDLE_GET_SOULS;
        static final MethodHandle BREW_IS_CRAFTING_GETTER;
        static final MethodHandle BREW_RECIPE_GETTER;
        static final MethodHandle BRAZIER_PLAY_SOUND_GETTER;
        static final MethodHandle RITUAL_CHECKER_BE_PREDICATE_GETTER;
        static final MethodHandle RITUAL_CHECKER_IS_CORRECT_BE;

        static {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            ClassLoader loader = VersionBridge.class.getClassLoader();

            Class<?> candleItf = null;
            MethodHandle candleGetSouls = null;
            try {
                candleItf = Class.forName("com.Polarice3.Goety.api.blocks.entities.ISoulCandle", false, loader);
                candleGetSouls = lookup.findVirtual(candleItf, "getSouls", MethodType.methodType(int.class))
                        .asType(MethodType.methodType(int.class, Object.class));
            } catch (Throwable ignored) {
            }
            SOUL_CANDLE_INTERFACE = candleItf;
            SOUL_CANDLE_GET_SOULS = candleGetSouls;

            MethodHandle brewIsCrafting = null;
            MethodHandle brewRecipe = null;
            try {
                brewIsCrafting = lookup.findGetter(BrewCauldronBlockEntity.class, "isCrafting", boolean.class);
            } catch (Throwable ignored) {
            }
            try {
                Class<?> recipeCls = Class.forName("com.Polarice3.Goety.common.crafting.CauldronRecipe", false, loader);
                brewRecipe = lookup.findGetter(BrewCauldronBlockEntity.class, "recipe", recipeCls)
                        .asType(MethodType.methodType(Object.class, BrewCauldronBlockEntity.class));
            } catch (Throwable ignored) {
            }
            BREW_IS_CRAFTING_GETTER = brewIsCrafting;
            BREW_RECIPE_GETTER = brewRecipe;

            MethodHandle brazierPlaySound = null;
            try {
                brazierPlaySound = lookup.findGetter(NecroBrazierBlockEntity.class, "playSound", boolean.class);
            } catch (Throwable ignored) {
            }
            BRAZIER_PLAY_SOUND_GETTER = brazierPlaySound;

            MethodHandle rcBePred = null;
            MethodHandle rcIsCorrectBe = null;
            try {
                rcBePred = lookup.findGetter(RitualChecker.class, "blockEntityPredicate", Predicate.class);
                rcIsCorrectBe = lookup.findVirtual(
                        RitualChecker.class,
                        "isCorrectBlockEntity",
                        MethodType.methodType(boolean.class, BlockEntity.class, BlockPos.class)
                );
            } catch (Throwable ignored) {
            }
            RITUAL_CHECKER_BE_PREDICATE_GETTER = rcBePred;
            RITUAL_CHECKER_IS_CORRECT_BE = rcIsCorrectBe;
        }

        private VersionBridge() {
        }
    }

    private GoetyCommonCompat() {
    }

    public static void clearLevel(LevelAccessor accessor) {
        if (accessor instanceof Level level) {
            Map<EntityType<?>, Entity> map = DUMMY_ENTITIES.remove(level);
            if (map != null) {
                map.clear();
            }
        }
    }

    public static void onLevelUnload(LevelEvent.Unload event) {
        GoetyRitualStructureCache.clearLevel(event.getLevel());
        clearLevel(event.getLevel());
    }

    public static void clearAll() {
        GoetyRitualStructureCache.clearAll();
        synchronized (DUMMY_ENTITIES) {
            DUMMY_ENTITIES.clear();
        }
    }

    public static boolean hasSoulCandleSouls(BlockEntity be) {
        if (be instanceof SoulCandlestickBlockEntity soulCandle) {
            return soulCandle.getSouls() > 0;
        }
        Class<?> candleItf = VersionBridge.SOUL_CANDLE_INTERFACE;
        MethodHandle getSouls = VersionBridge.SOUL_CANDLE_GET_SOULS;
        if (candleItf != null && getSouls != null && candleItf.isInstance(be)) {
            try {
                return (int) getSouls.invokeExact((Object) be) > 0;
            } catch (Throwable ignored) {
                return false;
            }
        }
        return false;
    }

    public static boolean isBrewCauldronCrafting(BrewCauldronBlockEntity cauldron) {
        MethodHandle getter = VersionBridge.BREW_IS_CRAFTING_GETTER;
        if (getter == null || cauldron == null) {
            return false;
        }
        try {
            return (boolean) getter.invokeExact(cauldron);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static Object getBrewCauldronRecipe(BrewCauldronBlockEntity cauldron) {
        MethodHandle getter = VersionBridge.BREW_RECIPE_GETTER;
        if (getter == null || cauldron == null) {
            return null;
        }
        try {
            return getter.invokeExact(cauldron);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isBrazierPlayingSound(NecroBrazierBlockEntity brazier) {
        MethodHandle getter = VersionBridge.BRAZIER_PLAY_SOUND_GETTER;
        if (getter == null || brazier == null) {
            return false;
        }
        try {
            return (boolean) getter.invokeExact(brazier);
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    public static Predicate<BlockEntity> getRitualBlockEntityPredicate(RitualChecker checker) {
        MethodHandle getter = VersionBridge.RITUAL_CHECKER_BE_PREDICATE_GETTER;
        if (getter == null || checker == null) {
            return null;
        }
        try {
            return (Predicate<BlockEntity>) getter.invokeExact(checker);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean invokeIsCorrectBlockEntity(RitualChecker checker, BlockEntity be, BlockPos pos) {
        MethodHandle mh = VersionBridge.RITUAL_CHECKER_IS_CORRECT_BE;
        if (mh == null || checker == null) {
            return false;
        }
        try {
            return (boolean) mh.invokeExact(checker, be, pos);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isMobEntityType(EntityType<?> entityType, Level level) {
        if (entityType == null) {
            return false;
        }
        Boolean cached = IS_MOB_TYPE.get(entityType);
        if (cached != null) {
            return cached.booleanValue();
        }
        if (level == null) {
            return false;
        }
        Entity created = getOrCreateDummyEntity(entityType, level);
        boolean isMob = created instanceof Mob;
        if (created != null) {
            IS_MOB_TYPE.putIfAbsent(entityType, Boolean.valueOf(isMob));
        }
        return isMob;
    }

    public static boolean isSpellcasterIllagerType(EntityType<?> entityType, Level level) {
        if (entityType == null) {
            return false;
        }
        Boolean cached = IS_SPELLCASTER_ILLAGER.get(entityType);
        if (cached != null) {
            return cached.booleanValue();
        }
        if (level == null) {
            return false;
        }
        Entity created = getOrCreateDummyEntity(entityType, level);
        boolean isSpellcaster = created instanceof SpellcasterIllagerServant;
        if (created != null) {
            IS_SPELLCASTER_ILLAGER.putIfAbsent(entityType, Boolean.valueOf(isSpellcaster));
        }
        return isSpellcaster;
    }

    public static Entity getOrCreateDummyEntity(EntityType<?> entityType, Level level) {
        if (entityType == null || level == null) {
            return null;
        }
        synchronized (DUMMY_ENTITIES) {
            Map<EntityType<?>, Entity> perLevel = DUMMY_ENTITIES.computeIfAbsent(level, k -> new HashMap<>());
            Entity existing = perLevel.get(entityType);
            if (existing != null || perLevel.containsKey(entityType)) {
                return existing;
            }
            Entity created = entityType.create(level);
            perLevel.put(entityType, created);
            if (created != null) {
                IS_MOB_TYPE.putIfAbsent(entityType, Boolean.valueOf(created instanceof Mob));
                IS_SPELLCASTER_ILLAGER.putIfAbsent(entityType, Boolean.valueOf(created instanceof SpellcasterIllagerServant));
            }
            return created;
        }
    }
}
