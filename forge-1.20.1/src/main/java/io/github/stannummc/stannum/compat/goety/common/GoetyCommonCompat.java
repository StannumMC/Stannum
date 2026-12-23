package io.github.stannummc.stannum.compat.goety.common;

import com.Polarice3.Goety.common.blocks.entities.BrewCauldronBlockEntity;
import com.Polarice3.Goety.common.blocks.entities.NecroBrazierBlockEntity;
import com.Polarice3.Goety.common.blocks.entities.SoulCandlestickBlockEntity;
import com.Polarice3.Goety.common.capabilities.lichdom.ILichdom;
import com.Polarice3.Goety.common.capabilities.lichdom.LichImp;
import com.Polarice3.Goety.common.capabilities.lichdom.LichProvider;
import com.Polarice3.Goety.common.capabilities.misc.IMisc;
import com.Polarice3.Goety.common.capabilities.misc.MiscImp;
import com.Polarice3.Goety.common.capabilities.misc.MiscProvider;
import com.Polarice3.Goety.common.capabilities.soulenergy.ISoulEnergy;
import com.Polarice3.Goety.common.capabilities.soulenergy.SEImp;
import com.Polarice3.Goety.common.capabilities.soulenergy.SEProvider;
import com.Polarice3.Goety.common.entities.ally.illager.SpellcasterIllagerServant;
import com.Polarice3.Goety.common.ritual.RitualChecker;
import com.Polarice3.Goety.init.ModTags;
import com.Polarice3.Goety.utils.EffectsUtil;
import com.Polarice3.Goety.utils.MobUtil;
import com.Polarice3.Goety.utils.SEHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.LevelEvent;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Shared runtime caches, lazy dual-version {@link MethodHandle} bridges, and zero-allocation helpers
 * for Goety {@code 2.5.49.3} and {@code 2.5.60.6}.
 *
 * <p>Safe to register {@link #onLevelUnload(LevelEvent.Unload)} unconditionally even when Goety is not installed:
 * class initialization touches zero Goety classes and zero bootstrapped Minecraft registries.
 */
public final class GoetyCommonCompat {

    private static final Map<Level, Skeleton> DUMMY_SKELETONS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<Boolean> IN_LICH_EFFECT_CHECK = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static final Map<Level, Map<EntityType<?>, Entity>> DUMMY_ENTITIES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ConcurrentHashMap<EntityType<?>, Boolean> IS_MOB_TYPE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<EntityType<?>, Boolean> IS_SPELLCASTER_ILLAGER = new ConcurrentHashMap<>();

    static {
        GoetyLevelCleanup.register(GoetyCommonCompat::clearLevel, GoetyCommonCompat::clearAll);
    }

    // Pre-parsed UUIDs (pure JDK java.util.UUID, zero Minecraft/Goety class loading)
    private static final UUID UUID_TWO_HAND_SCYTHE = UUID.fromString("0c091f42-8c6d-4fde-96e9-148115731cbf");
    private static final UUID UUID_SCYTHE_OR_CHARGE_SPEED_1 = UUID.fromString("d4818bbc-54ed-4ecf-95a3-a15fbf71b31d");
    private static final UUID UUID_TWO_HAND_HAMMER = UUID.fromString("3f0d53a8-f075-4d27-a0b7-a4d923542d4f");
    private static final UUID UUID_GLOVE_HAMMER = UUID.fromString("39c01496-8161-4fde-ac2c-0bea379ceb37");
    private static final UUID UUID_DARK_STAFF = UUID.fromString("6dc7952d-11a6-4bf4-954b-b527b35787c6");
    private static final UUID UUID_ITEM_ARMOR = UUID.fromString("17cb060f-0465-412e-abe7-a9c397b2e548");
    private static final UUID UUID_ITEM_TOUGHNESS = UUID.fromString("c3c510ca-76eb-4eb5-9f69-6763b7e40be2");
    private static final UUID UUID_POTION_ARMOR = UUID.fromString("3e4b414b-466c-4b90-8a92-a878e2542bb8");
    private static final UUID UUID_CHARGE_ATTACK_1 = UUID.fromString("4bf0a8e3-a8f8-4bf6-95d2-f0ddbadd793e");
    private static final UUID UUID_CHARGE_SPEED_2 = UUID.fromString("e8ea9f21-c671-4a61-a297-db8fa50f3d13");
    private static final UUID UUID_CHARGE_ATTACK_2 = UUID.fromString("a55e53d6-dd6a-41e8-8c1f-8f548887ed30");
    private static final UUID UUID_LICH_BLOOD_RES = UUID.fromString("1d0bd7da-03e8-4b25-be6d-014d73689417");
    private static final UUID UUID_LICH_HOLY_WEAK = UUID.fromString("5290681e-7020-4de5-bba2-a659242d45a9");

    /**
     * Lazy holder for optional Goety 2.5.60.6 handles — loaded only when Goety BlockEntities/Rituals actually tick.
     */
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

    /**
     * Lazy holder for Goety 2.5.49.3 static {@link AttributeModifier} singletons.
     */
    private static final class LegacyModifierPool {
        private record Entry(
                UUID id,
                String name,
                double amount,
                AttributeModifier.Operation operation,
                AttributeModifier modifier
        ) {
            static Entry of(UUID id, String name, double amount, AttributeModifier.Operation operation) {
                return new Entry(id, name, amount, operation, new AttributeModifier(id, name, amount, operation));
            }
        }

        static final Entry[] ENTRIES = new Entry[]{
                Entry.of(UUID_TWO_HAND_SCYTHE, "Two Handed Scythe", 0.25D, AttributeModifier.Operation.MULTIPLY_TOTAL),
                Entry.of(UUID_SCYTHE_OR_CHARGE_SPEED_1, "Scythe Proficiency", 0.5D, AttributeModifier.Operation.MULTIPLY_TOTAL),
                Entry.of(UUID_TWO_HAND_HAMMER, "Two Handed Hammer", 0.25D, AttributeModifier.Operation.MULTIPLY_TOTAL),
                Entry.of(UUID_GLOVE_HAMMER, "Hammer Proficiency", 0.5D, AttributeModifier.Operation.MULTIPLY_TOTAL),
                Entry.of(UUID_DARK_STAFF, "Dark Staff Proficiency", 0.25D, AttributeModifier.Operation.MULTIPLY_TOTAL),
                Entry.of(UUID_ITEM_ARMOR, "Increase Armor", 4.0D, AttributeModifier.Operation.ADDITION),
                Entry.of(UUID_ITEM_TOUGHNESS, "Increase Toughness", 4.0D, AttributeModifier.Operation.ADDITION),
                Entry.of(UUID_POTION_ARMOR, "Increase Armor", 2.0D, AttributeModifier.Operation.MULTIPLY_TOTAL),
                Entry.of(UUID_SCYTHE_OR_CHARGE_SPEED_1, "Charged Speed I", 0.1D, AttributeModifier.Operation.MULTIPLY_TOTAL),
                Entry.of(UUID_CHARGE_ATTACK_1, "Charged Attack I", 0.1D, AttributeModifier.Operation.MULTIPLY_TOTAL),
                Entry.of(UUID_CHARGE_SPEED_2, "Charged Speed II", 0.25D, AttributeModifier.Operation.MULTIPLY_TOTAL),
                Entry.of(UUID_CHARGE_ATTACK_2, "Charged Attack II", -0.15D, AttributeModifier.Operation.MULTIPLY_TOTAL),
                Entry.of(UUID_LICH_BLOOD_RES, "Lich Blood Resistance", 0.5D, AttributeModifier.Operation.ADDITION),
                Entry.of(UUID_LICH_HOLY_WEAK, "Lich Holy Weakness", -0.5D, AttributeModifier.Operation.ADDITION)
        };

        private LegacyModifierPool() {
        }
    }

    private GoetyCommonCompat() {
    }

    public static void clearLevel(LevelAccessor accessor) {
        if (accessor instanceof Level level) {
            DUMMY_SKELETONS.remove(level);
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
        DUMMY_SKELETONS.clear();
        synchronized (DUMMY_ENTITIES) {
            DUMMY_ENTITIES.clear();
        }
    }

    // =========================================================================
    // 1. Capability Helpers & O(1) Ally / Grudge / Grounded Membership
    // =========================================================================

    public static ISoulEnergy getSECapability(Player player) {
        if (player == null) {
            return new SEImp();
        }
        ISoulEnergy cap = player.getCapability(SEProvider.CAPABILITY).orElse(null);
        return cap != null ? cap : new SEImp();
    }

    public static IMisc getMiscCapability(LivingEntity entity) {
        if (entity == null) {
            return new MiscImp();
        }
        IMisc cached = GoetyLivingTickCache.peek(entity);
        if (cached != null) {
            return cached;
        }
        IMisc cap = entity.getCapability(MiscProvider.CAPABILITY).orElse(null);
        return cap != null ? cap : new MiscImp();
    }

    public static ILichdom getLichCapability(Player player) {
        if (player == null) {
            return new LichImp();
        }
        ILichdom cap = player.getCapability(LichProvider.CAPABILITY).orElse(null);
        return cap != null ? cap : new LichImp();
    }

    public static boolean isGrudgedFast(Player owner, LivingEntity target) {
        if (owner == null || target == null) {
            return false;
        }
        ISoulEnergy cap = SEHelper.getCapability(owner);
        if (target != owner) {
            UUID targetId = target.m_20148_();
            if (!targetId.equals(owner.m_20148_())) {
                Set<UUID> uuids = cap.grudgeList();
                if (!uuids.isEmpty() && uuids.contains(targetId)) {
                    return true;
                }
            }
        }
        List<EntityType<?>> types = cap.grudgeTypeList();
        return !types.isEmpty() && types.contains(target.m_6095_());
    }

    public static boolean isAllyFast(Player owner, LivingEntity target) {
        if (owner == null || target == null) {
            return false;
        }
        ISoulEnergy cap = SEHelper.getCapability(owner);
        if (target != owner) {
            UUID targetId = target.m_20148_();
            if (!targetId.equals(owner.m_20148_())) {
                Set<UUID> uuids = cap.allyList();
                if (!uuids.isEmpty() && uuids.contains(targetId)) {
                    return true;
                }
            }
        }
        List<EntityType<?>> types = cap.allyTypeList();
        return !types.isEmpty() && types.contains(target.m_6095_());
    }

    public static boolean isGroundedFast(Player owner, LivingEntity target) {
        if (owner == null || target == null) {
            return false;
        }
        ISoulEnergy cap = SEHelper.getCapability(owner);
        if (target != owner) {
            UUID targetId = target.m_20148_();
            if (!targetId.equals(owner.m_20148_())) {
                Set<UUID> uuids = cap.groundedList();
                if (!uuids.isEmpty() && uuids.contains(targetId)) {
                    return true;
                }
            }
        }
        List<EntityType<?>> types = cap.groundedTypeList();
        return !types.isEmpty() && types.contains(target.m_6095_());
    }

    public static void setTicksInAirThrottled(Player player, int tick) {
        if (player == null) {
            return;
        }
        ISoulEnergy cap = SEHelper.getCapability(player);
        int prev = cap.getTicksInAir();
        if (prev == tick) {
            return;
        }
        cap.setTicksInAir(tick);
        // Client only tests getTicksInAir(player) > 2 (double-jump) and > 0 (landing reset),
        // and SoulEnergyEvents already ticks locally on client. Only send SEUpdatePacket on boundary transitions.
        if ((prev == 0) != (tick == 0) || (prev > 2) != (tick > 2)) {
            SEHelper.sendSEUpdatePacket(player);
        }
    }

    // =========================================================================
    // 2. Dual-Version BlockEntity & Ritual Bridges
    // =========================================================================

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

    // =========================================================================
    // 3. Cached Dummy Entities & Bounded Area Queries
    // =========================================================================

    public static boolean canAffectLichCached(MobEffectInstance effectInstance, Level world) {
        if (effectInstance == null) {
            return false;
        }
        if (EffectsUtil.is(effectInstance.m_19544_(), ModTags.Effects.LICH_IMMUNE)) {
            return false;
        }
        if (world == null || IN_LICH_EFFECT_CHECK.get()) {
            return new Skeleton(EntityType.f_20524_, world).m_7301_(effectInstance);
        }
        IN_LICH_EFFECT_CHECK.set(Boolean.TRUE);
        try {
            Skeleton dummy;
            synchronized (DUMMY_SKELETONS) {
                dummy = DUMMY_SKELETONS.get(world);
                if (dummy == null) {
                    dummy = new Skeleton(EntityType.f_20524_, world);
                    DUMMY_SKELETONS.put(world, dummy);
                }
            }
            Map<MobEffect, MobEffectInstance> active = dummy.m_21221_();
            if (!active.isEmpty()) {
                active.clear();
            }
            return dummy.m_7301_(effectInstance);
        } finally {
            IN_LICH_EFFECT_CHECK.set(Boolean.FALSE);
        }
    }

    public static List<LivingEntity> addEffectToAllAroundBounded(
            ServerLevel level,
            Entity source,
            Vec3 pos,
            double radius,
            MobEffectInstance instance,
            int margin
    ) {
        List<LivingEntity> affected = new ArrayList<>();
        if (level == null || pos == null || instance == null || radius < 0.0D) {
            return affected;
        }
        MobEffect effect = instance.m_19544_();
        double padXZ = radius + 4.0D;
        double padY = radius + 6.0D;
        AABB searchBox = new AABB(
                pos.f_82479_ - padXZ, pos.f_82480_ - padY, pos.f_82481_ - padXZ,
                pos.f_82479_ + padXZ, pos.f_82480_ + padY, pos.f_82481_ + padXZ
        );
        List<LivingEntity> candidates = level.m_6443_(LivingEntity.class, searchBox, EntitySelector.f_20406_);
        for (int i = 0, size = candidates.size(); i < size; i++) {
            LivingEntity livingEntity = candidates.get(i);
            if (!MobUtil.areAllies(source, livingEntity) && pos.m_82509_(livingEntity.m_20182_(), radius)) {
                MobEffectInstance current = livingEntity.m_21124_(effect);
                if (current == null
                        || current.m_19564_() < instance.m_19564_()
                        || current.m_267633_(margin - 1)) {
                    affected.add(livingEntity);
                }
            }
        }
        for (int i = 0, size = affected.size(); i < size; i++) {
            livingEntityAddEffectCopy(affected.get(i), instance, source);
        }
        return affected;
    }

    private static void livingEntityAddEffectCopy(LivingEntity target, MobEffectInstance template, Entity source) {
        target.m_147207_(new MobEffectInstance(template), source);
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
            Entity created = entityType.m_20615_(level);
            perLevel.put(entityType, created);
            if (created != null) {
                IS_MOB_TYPE.putIfAbsent(entityType, Boolean.valueOf(created instanceof Mob));
                IS_SPELLCASTER_ILLAGER.putIfAbsent(entityType, Boolean.valueOf(created instanceof SpellcasterIllagerServant));
            }
            return created;
        }
    }

    // =========================================================================
    // 4. Legacy 2.5.49.3 UUID & AttributeModifier Constant Pool
    // =========================================================================

    public static UUID resolveLegacyUuid(String raw) {
        if (raw == null) {
            return null;
        }
        return switch (raw) {
            case "0c091f42-8c6d-4fde-96e9-148115731cbf" -> UUID_TWO_HAND_SCYTHE;
            case "d4818bbc-54ed-4ecf-95a3-a15fbf71b31d" -> UUID_SCYTHE_OR_CHARGE_SPEED_1;
            case "3f0d53a8-f075-4d27-a0b7-a4d923542d4f" -> UUID_TWO_HAND_HAMMER;
            case "39c01496-8161-4fde-ac2c-0bea379ceb37" -> UUID_GLOVE_HAMMER;
            case "6dc7952d-11a6-4bf4-954b-b527b35787c6" -> UUID_DARK_STAFF;
            case "17cb060f-0465-412e-abe7-a9c397b2e548" -> UUID_ITEM_ARMOR;
            case "c3c510ca-76eb-4eb5-9f69-6763b7e40be2" -> UUID_ITEM_TOUGHNESS;
            case "3e4b414b-466c-4b90-8a92-a878e2542bb8" -> UUID_POTION_ARMOR;
            case "4bf0a8e3-a8f8-4bf6-95d2-f0ddbadd793e" -> UUID_CHARGE_ATTACK_1;
            case "e8ea9f21-c671-4a61-a297-db8fa50f3d13" -> UUID_CHARGE_SPEED_2;
            case "a55e53d6-dd6a-41e8-8c1f-8f548887ed30" -> UUID_CHARGE_ATTACK_2;
            case "1d0bd7da-03e8-4b25-be6d-014d73689417" -> UUID_LICH_BLOOD_RES;
            case "5290681e-7020-4de5-bba2-a659242d45a9" -> UUID_LICH_HOLY_WEAK;
            default -> UUID.fromString(raw);
        };
    }

    public static AttributeModifier resolveLegacyModifier(
            UUID id,
            String name,
            double amount,
            AttributeModifier.Operation operation
    ) {
        for (LegacyModifierPool.Entry entry : LegacyModifierPool.ENTRIES) {
            if ((entry.id == id || entry.id.equals(id))
                    && entry.operation == operation
                    && Double.compare(entry.amount, amount) == 0
                    && entry.name.equals(name)) {
                return entry.modifier;
            }
        }
        return new AttributeModifier(id, name, amount, operation);
    }
}
