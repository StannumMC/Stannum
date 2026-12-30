package io.github.stannummc.stannum.compat.goety.render;

import com.Polarice3.Goety.Goety;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.stannummc.stannum.compat.OptimizationWarnings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Render-pass-scoped frame caches for Goety {@code WandUtil.findFocus}, {@code CommandHorn.getEntities},
 * {@code TotemFinder.FindTotem}, {@code ClientEvents.RenderWorldLast} cube map, and {@code 2.5.60.6}
 * {@code ModRenderType.enchantSwirl} / {@code EnchantLayer}.
 *
 * Strictly active ONLY on the render thread while {@link #inRenderPass} is {@code true}
 * ({@code RenderTickEvent.Phase.START} to {@code END}), so client ticks, server ticks, and packet
 * handlers always run uncached upstream logic.
 */
public final class GoetyRenderFrameCache {
    public static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.goetyRenderFrameCache", "true"));
    public static final boolean DIRECT_PLAYER_HANDS = Boolean.parseBoolean(
            System.getProperty("stannum.goetyDirectPlayerHands", "true"));

    private static final String SOULS_ULTRA_HEAVY_CLASS = "net.soulsweaponry.items.IUltraHeavy";
    private static final String SOULS_PLAYER_MIXIN_CLASS = "net.soulsweaponry.mixin.PlayerEntityMixin";

    private static volatile boolean directHandsDisabled;
    private static volatile boolean soulsHeavyResolved;
    private static volatile Class<?> soulsUltraHeavyClass;
    private static final boolean PLAYER_EQUIP_SAFE = detectPlayerEquipSafe();
    private static final ClassValue<Boolean> OVERRIDES_GET_ITEM_BY_SLOT = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return detectOverridesGetItemBySlot(type);
        }
    };

    private record SwirlFrameKey(
            ResourceLocation swirl,
            ResourceLocation mask,
            int uBits,
            int vBits,
            int scaleUBits,
            int scaleVBits
    ) {}

    private static boolean inRenderPass;
    private static long renderFrameEpoch = 1L;

    // WandUtil.findFocus cache for local player during active render frame
    private static long focusEpoch;
    private static WeakReference<LivingEntity> focusPlayerRef = new WeakReference<>(null);
    private static ItemStack focusMainHand;
    private static CompoundTag focusMainTag;
    private static ItemStack focusOffHand;
    private static CompoundTag focusOffTag;
    private static ItemStack cachedFocus = ItemStack.f_41583_;
    private static boolean computingFocus;

    // CommandHorn.getEntities cache for local player during active render frame
    private static long hornEpoch;
    private static WeakReference<Player> hornPlayerRef = new WeakReference<>(null);
    private static WeakReference<Level> hornLevelRef = new WeakReference<>(null);
    private static List<LivingEntity> cachedHornEntities;
    private static boolean computingHorn;

    // TotemFinder.FindTotem cache for local player during active render frame
    private static long totemEpoch;
    private static WeakReference<Player> totemPlayerRef = new WeakReference<>(null);
    private static ItemStack cachedTotem = ItemStack.f_41583_;

    // Scratch HashMap for ClientEvents.RenderWorldLast
    private static final HashMap<BlockPos, Object> RENDER_WORLD_CUBES = new HashMap<>(8);

    // 2.5.60.6 EnchantLayer & ModRenderType.enchantSwirl caches
    private static final Map<EntityType<?>, ResourceLocation> ENCHANT_EYE_TEXTURES = new ConcurrentHashMap<>(32);
    private static long swirlCacheEpoch;
    private static final Map<SwirlFrameKey, RenderType> SWIRL_FRAME_TYPES = new HashMap<>(8);
    private static final Matrix4f SWIRL_SCRATCH_MATRIX = new Matrix4f();

    private GoetyRenderFrameCache() {}

    public static void onRenderTickStart() {
        if (RenderSystem.isOnRenderThread()) {
            inRenderPass = true;
            renderFrameEpoch++;
            if (!SWIRL_FRAME_TYPES.isEmpty()) {
                SWIRL_FRAME_TYPES.clear();
            }
        }
    }

    public static void onRenderTickEnd() {
        if (RenderSystem.isOnRenderThread()) {
            inRenderPass = false;
            releaseFrameReferences();
            if (!SWIRL_FRAME_TYPES.isEmpty()) {
                SWIRL_FRAME_TYPES.clear();
            }
        }
    }

    private static void releaseFrameReferences() {
        if (focusMainHand != null) {
            focusMainHand = focusOffHand = null;
            focusMainTag = focusOffTag = null;
            cachedFocus = ItemStack.f_41583_;
        }
        // The original list may still be in use by the caller.
        if (cachedHornEntities != null) cachedHornEntities = null;
        if (cachedTotem != ItemStack.f_41583_) cachedTotem = ItemStack.f_41583_;
    }

    public static void clearAll() {
        inRenderPass = false;
        renderFrameEpoch++;
        focusEpoch = 0L;
        focusPlayerRef.clear();
        hornEpoch = 0L;
        hornPlayerRef.clear();
        hornLevelRef.clear();
        totemEpoch = 0L;
        totemPlayerRef.clear();
        releaseFrameReferences();
        RENDER_WORLD_CUBES.clear();
        SWIRL_FRAME_TYPES.clear();
    }

    public static boolean canUseRenderFrameCacheFor(LivingEntity entity) {
        if (!ENABLED || entity == null || !inRenderPass || !RenderSystem.isOnRenderThread()) {
            return false;
        }
        return entity == Minecraft.m_91087_().f_91074_;
    }

    public static boolean isComputingFocus() {
        return computingFocus;
    }

    public static ItemStack findFocusCached(LivingEntity entity, Function<LivingEntity, ItemStack> original) {
        if (computingFocus || !canUseRenderFrameCacheFor(entity)) {
            return original.apply(entity);
        }
        long epoch = renderFrameEpoch;
        ItemStack main = readMainHandDirectOrFallback(entity);
        ItemStack off = readOffHandDirectOrFallback(entity, main);
        if (main.m_41619_() && off.m_41619_()) {
            return ItemStack.f_41583_;
        }
        CompoundTag mainTag = main.m_41783_();
        CompoundTag offTag = off.m_41783_();
        if (focusEpoch == epoch
                && focusPlayerRef.refersTo(entity)
                && main == focusMainHand
                && mainTag == focusMainTag
                && off == focusOffHand
                && offTag == focusOffTag) {
            return cachedFocus;
        }
        computingFocus = true;
        try {
            ItemStack computed = original.apply(entity);
            if (!inRenderPass || epoch != renderFrameEpoch) return computed != null ? computed : ItemStack.f_41583_;
            focusEpoch = epoch;
            if (!focusPlayerRef.refersTo(entity)) focusPlayerRef = new WeakReference<>(entity);
            focusMainHand = main;
            focusMainTag = mainTag;
            focusOffHand = off;
            focusOffTag = offTag;
            cachedFocus = computed != null ? computed : ItemStack.f_41583_;
            return cachedFocus;
        } finally {
            computingFocus = false;
        }
    }

    /**
     * Reads mainhand stack directly from {@link Inventory#m_36056_()} for unmodified {@link Player}s
     * to avoid triggering cancellable Mixin {@code CallbackInfoReturnable} allocations on
     * {@code Player.m_6844_(EquipmentSlot)} (e.g. SoulsWeaponry {@code interceptGetEquippedStackHead}).
     */
    public static ItemStack readMainHandDirectOrFallback(LivingEntity entity) {
        if (DIRECT_PLAYER_HANDS && !directHandsDisabled && entity instanceof Player player
                && canReadPlayerHandsDirectly(player)) {
            try {
                Inventory inv = player.m_150109_();
                if (inv != null) {
                    ItemStack stack = inv.m_36056_();
                    if (stack != null) {
                        return stack;
                    }
                }
            } catch (Throwable failure) {
                tripDirectHands(failure);
            }
        }
        return entity.m_21205_();
    }

    /**
     * Reads offhand stack directly from {@link Inventory#f_35976_} when SoulsWeaponry's {@code IUltraHeavy}
     * override/side-effect cannot apply, falling back to {@link LivingEntity#m_21206_()} otherwise.
     */
    public static ItemStack readOffHandDirectOrFallback(LivingEntity entity, ItemStack main) {
        if (DIRECT_PLAYER_HANDS && !directHandsDisabled && entity instanceof Player player
                && canReadPlayerHandsDirectly(player)) {
            try {
                Inventory inv = player.m_150109_();
                if (inv != null && inv.f_35976_ != null && !inv.f_35976_.isEmpty()) {
                    ItemStack stack = inv.f_35976_.get(0);
                    if (stack != null) {
                        if (needsUltraHeavyOffhandFallback(main, stack)) {
                            return entity.m_21206_();
                        }
                        return stack;
                    }
                }
            } catch (Throwable failure) {
                tripDirectHands(failure);
            }
        }
        return entity.m_21206_();
    }

    private static boolean canReadPlayerHandsDirectly(Player player) {
        return PLAYER_EQUIP_SAFE && !OVERRIDES_GET_ITEM_BY_SLOT.get(player.getClass());
    }

    private static boolean needsUltraHeavyOffhandFallback(ItemStack main, ItemStack off) {
        if ((main == null || main.m_41619_()) && (off == null || off.m_41619_())) {
            return false;
        }
        Class<?> ultraHeavy = resolveUltraHeavyClass();
        if (ultraHeavy == null) {
            return false;
        }
        if (main != null && !main.m_41619_() && ultraHeavy.isInstance(main.m_41720_())) {
            return true;
        }
        return off != null && !off.m_41619_() && ultraHeavy.isInstance(off.m_41720_());
    }

    private static Class<?> resolveUltraHeavyClass() {
        if (soulsHeavyResolved) {
            return soulsUltraHeavyClass;
        }
        synchronized (GoetyRenderFrameCache.class) {
            if (soulsHeavyResolved) {
                return soulsUltraHeavyClass;
            }
            try {
                if (isModLoadedSafe("bettercombat") || isModLoadedSafe("epicfight")) {
                    soulsUltraHeavyClass = null;
                } else {
                    soulsUltraHeavyClass = Class.forName(
                            SOULS_ULTRA_HEAVY_CLASS, false, GoetyRenderFrameCache.class.getClassLoader());
                }
            } catch (ClassNotFoundException ignored) {
                soulsUltraHeavyClass = null;
            } catch (Throwable failure) {
                tripDirectHands(failure);
                soulsUltraHeavyClass = null;
            } finally {
                soulsHeavyResolved = true;
            }
            return soulsUltraHeavyClass;
        }
    }

    private static boolean isModLoadedSafe(String modId) {
        try {
            ClassLoader cl = GoetyRenderFrameCache.class.getClassLoader();
            Class<?> modListClass = Class.forName("net.minecraftforge.fml.ModList", false, cl);
            Object modList = modListClass.getMethod("get").invoke(null);
            if (modList != null) {
                return Boolean.TRUE.equals(modListClass.getMethod("isLoaded", String.class).invoke(modList, modId));
            }
        } catch (Throwable ignored) {
        }
        try {
            ClassLoader cl = GoetyRenderFrameCache.class.getClassLoader();
            Class<?> fmlLoader = Class.forName("net.minecraftforge.fml.loading.FMLLoader", false, cl);
            Object loadingModList = fmlLoader.getMethod("getLoadingModList").invoke(null);
            if (loadingModList != null) {
                return loadingModList.getClass().getMethod("getModFileById", String.class)
                        .invoke(loadingModList, modId) != null;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean detectOverridesGetItemBySlot(Class<?> playerClass) {
        if (playerClass == Player.class) {
            return false;
        }
        try {
            Method method = playerClass.getMethod("m_6844_", EquipmentSlot.class);
            return method.getDeclaringClass() != Player.class;
        } catch (NoSuchMethodException ignored) {
            try {
                Method method = playerClass.getMethod("getItemBySlot", EquipmentSlot.class);
                return method.getDeclaringClass() != Player.class;
            } catch (NoSuchMethodException ignoredAgain) {
                return true;
            }
        } catch (Throwable failure) {
            return true;
        }
    }

    private static boolean detectPlayerEquipSafe() {
        try {
            boolean soulsMixinPresent = isClassResourcePresent(SOULS_PLAYER_MIXIN_CLASS);
            int knownSoulsHandlers = 0;
            for (Method method : Player.class.getDeclaredMethods()) {
                String name = method.getName();
                if (name.indexOf('$') < 0) {
                    continue;
                }
                Class<?>[] params = method.getParameterTypes();
                boolean mentionsEquip = name.contains("$m_6844_") || name.contains("$getItemBySlot")
                        || name.contains("GetEquippedStack");
                boolean equipCirSignature = params.length >= 2
                        && params[0] == EquipmentSlot.class
                        && params[1] == CallbackInfoReturnable.class;
                if (!mentionsEquip && !equipCirSignature) {
                    continue;
                }
                if (soulsMixinPresent
                        && params.length == 2
                        && equipCirSignature
                        && name.startsWith("handler$")
                        && name.endsWith("$interceptGetEquippedStackHead")
                        && knownSoulsHandlers == 0) {
                    knownSoulsHandlers++;
                    continue;
                }
                return false;
            }
            return true;
        } catch (Throwable failure) {
            return false;
        }
    }

    private static boolean isClassResourcePresent(String binaryName) {
        ClassLoader loader = GoetyRenderFrameCache.class.getClassLoader();
        return loader != null && loader.getResource(binaryName.replace('.', '/') + ".class") != null;
    }

    private static void tripDirectHands(Throwable failure) {
        directHandsDisabled = true;
        OptimizationWarnings.fallback("GoetyRenderFrameCache.directPlayerHands", "Player.getItemBySlot", failure);
    }

    // Test hooks (not used at runtime)
    public static void setUltraHeavyClassForTest(Class<?> ultraHeavyClass) {
        soulsUltraHeavyClass = ultraHeavyClass;
        soulsHeavyResolved = true;
    }

    public static void resetDirectHandsForTest() {
        directHandsDisabled = false;
        soulsHeavyResolved = false;
        soulsUltraHeavyClass = null;
    }

    public static boolean isDirectHandsDisabledForTest() {
        return directHandsDisabled;
    }

    public static void tryCacheCommandHorn(
            Level level, Player player, CallbackInfoReturnable<List<LivingEntity>> callback,
            BiFunction<Level, Player, List<LivingEntity>> original) {
        // Called at HEAD. A bypass must leave this call uncancelled; invoking the method here would re-enter HEAD.
        if (computingHorn || !canUseRenderFrameCacheFor(player) || level == null || level != player.m_9236_()) {
            return;
        }
        long epoch = renderFrameEpoch;
        if (hornEpoch == epoch
                && hornPlayerRef.refersTo(player)
                && hornLevelRef.refersTo(level)
                && cachedHornEntities != null) {
            callback.setReturnValue(cachedHornEntities);
            return;
        }
        List<LivingEntity> computed;
        computingHorn = true;
        try {
            computed = original.apply(level, player);
        } finally {
            computingHorn = false;
        }
        if (epoch == renderFrameEpoch && inRenderPass) {
            if (!hornPlayerRef.refersTo(player)) hornPlayerRef = new WeakReference<>(player);
            if (!hornLevelRef.refersTo(level)) hornLevelRef = new WeakReference<>(level);
            hornEpoch = epoch;
            cachedHornEntities = computed;
        }
        callback.setReturnValue(computed);
    }

    public static ItemStack findTotemCached(Player player, Function<Player, ItemStack> original) {
        if (!canUseRenderFrameCacheFor(player)) {
            return original.apply(player);
        }
        long epoch = renderFrameEpoch;
        if (totemEpoch == epoch && totemPlayerRef.refersTo(player)) {
            return cachedTotem;
        }
        ItemStack computed = original.apply(player);
        if (!inRenderPass || epoch != renderFrameEpoch) return computed != null ? computed : ItemStack.f_41583_;
        totemEpoch = epoch;
        if (!totemPlayerRef.refersTo(player)) totemPlayerRef = new WeakReference<>(player);
        cachedTotem = computed != null ? computed : ItemStack.f_41583_;
        return cachedTotem;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static HashMap borrowRenderWorldCubesMap() {
        if (RenderSystem.isOnRenderThread()) {
            RENDER_WORLD_CUBES.clear();
            return RENDER_WORLD_CUBES;
        }
        return new HashMap<>();
    }

    public static ResourceLocation getEnchantEyeTexture(EntityType<?> entityType) {
        return ENCHANT_EYE_TEXTURES.computeIfAbsent(entityType, type -> {
            String path = type.m_20675_().replace("entity.", "").replace('.', '/');
            return Goety.location("textures/entity/enchant_eyes/" + path + ".png");
        });
    }

    public static Matrix4f borrowSwirlScratchMatrix() {
        return RenderSystem.isOnRenderThread() ? SWIRL_SCRATCH_MATRIX.identity() : new Matrix4f();
    }

    public static RenderType lookupFrameEnchantSwirl(
            ResourceLocation swirl,
            ResourceLocation mask,
            float u,
            float v,
            float scaleU,
            float scaleV) {
        if (!ENABLED || swirl == null || mask == null || !inRenderPass || !RenderSystem.isOnRenderThread()) {
            return null;
        }
        if (swirlCacheEpoch != renderFrameEpoch) {
            SWIRL_FRAME_TYPES.clear();
            swirlCacheEpoch = renderFrameEpoch;
        }
        return SWIRL_FRAME_TYPES.get(new SwirlFrameKey(
                swirl, mask,
                Float.floatToRawIntBits(u),
                Float.floatToRawIntBits(v),
                Float.floatToRawIntBits(scaleU),
                Float.floatToRawIntBits(scaleV)));
    }

    public static void storeFrameEnchantSwirl(
            ResourceLocation swirl,
            ResourceLocation mask,
            float u,
            float v,
            float scaleU,
            float scaleV,
            RenderType created) {
        if (!ENABLED || created == null || swirl == null || mask == null
                || !inRenderPass || !RenderSystem.isOnRenderThread()) {
            return;
        }
        if (swirlCacheEpoch != renderFrameEpoch) {
            SWIRL_FRAME_TYPES.clear();
            swirlCacheEpoch = renderFrameEpoch;
        }
        if (SWIRL_FRAME_TYPES.size() < 64) {
            SWIRL_FRAME_TYPES.put(new SwirlFrameKey(
                    swirl, mask,
                    Float.floatToRawIntBits(u),
                    Float.floatToRawIntBits(v),
                    Float.floatToRawIntBits(scaleU),
                    Float.floatToRawIntBits(scaleV)), created);
        }
    }
}
