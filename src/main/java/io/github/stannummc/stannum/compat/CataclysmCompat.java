package io.github.stannummc.stannum.compat;

import com.github.L_Ender.cataclysm.entity.effect.ScreenShake_Entity;
import net.minecraft.client.Camera;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.registries.RegistryObject;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.InputStream;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Per-tick particle/audio budgets, reusable mutable positions, and per-{@link Level}
 * {@code ScreenShake_Entity} live index for L_Ender's Cataclysm.
 *
 * Uses {@link WeakReference} for both cached level slots and tracked entities so values never
 * strongly retain {@link Level} keys across world switches or disconnects.
 */
public final class CataclysmCompat {
    public static final boolean VOID_RUNE_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.cataclysmFastVoidRune", "true"));
    public static final boolean VOID_FORGE_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.cataclysmFastVoidForge", "true"));
    public static final boolean SCREEN_SHAKE_INDEX_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.cataclysmScreenShakeIndex", "true"));
    public static final boolean FAST_CAPABILITY_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.cataclysmFastCapabilities", "true"));
    public static final boolean FAST_ITEM_RENDERER_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.cataclysmFastItemRenderer", "true"));

    public static final int PRIMARY_RUNE_DEBRIS = 40;
    public static final int SECONDARY_RUNE_DEBRIS = 12;
    public static final int PRIMARY_RUNES_PER_TICK = 2;
    public static final int MAX_DEBRIS_PER_TICK = 240;
    public static final int MAX_RISING_SOUNDS_PER_TICK = 4;

    public static final class MutablePosPair {
        public final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        public final BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos();
    }

    private record CachedLevelSlot(
            WeakReference<Object> levelRef,
            CopyOnWriteArrayList<WeakReference<Object>> entities
    ) {}

    private static final Object BUDGET_LOCK = new Object();
    private static long debrisGameTime = Long.MIN_VALUE;
    private static int debrisRunesInTick;
    private static int debrisEmittedInTick;

    private static long soundGameTime = Long.MIN_VALUE;
    private static int soundsEmittedInTick;

    private static final Map<Object, CopyOnWriteArrayList<WeakReference<Object>>> SHAKES_BY_LEVEL =
            new WeakHashMap<>(4);
    private static volatile CachedLevelSlot cachedClientSlot;

    private static final ThreadLocal<MutablePosPair> POS_PAIR =
            ThreadLocal.withInitial(MutablePosPair::new);

    private CataclysmCompat() {}

    public static MutablePosPair borrowPosPair() {
        return POS_PAIR.get();
    }

    public static int acquireVoidRuneDebrisBudget(long gameTime) {
        synchronized (BUDGET_LOCK) {
            if (gameTime != debrisGameTime) {
                debrisGameTime = gameTime;
                debrisRunesInTick = 0;
                debrisEmittedInTick = 0;
            }
            int runeIndex = debrisRunesInTick++;
            int remaining = MAX_DEBRIS_PER_TICK - debrisEmittedInTick;
            if (remaining <= 0) {
                return 0;
            }
            int desired = runeIndex < PRIMARY_RUNES_PER_TICK
                    ? PRIMARY_RUNE_DEBRIS
                    : SECONDARY_RUNE_DEBRIS;
            int granted = Math.min(desired, remaining);
            debrisEmittedInTick += granted;
            return granted;
        }
    }

    public static boolean acquireVoidRuneSoundSlot(long gameTime) {
        synchronized (BUDGET_LOCK) {
            if (gameTime != soundGameTime) {
                soundGameTime = gameTime;
                soundsEmittedInTick = 0;
            }
            if (soundsEmittedInTick >= MAX_RISING_SOUNDS_PER_TICK) {
                return false;
            }
            soundsEmittedInTick++;
            return true;
        }
    }

    public static void resetBudgets() {
        synchronized (BUDGET_LOCK) {
            debrisGameTime = Long.MIN_VALUE;
            debrisRunesInTick = 0;
            debrisEmittedInTick = 0;
            soundGameTime = Long.MIN_VALUE;
            soundsEmittedInTick = 0;
        }
    }

    public static void onEntityAdded(Entity entity) {
        if (entity == null || !ScreenShakeBridge.isScreenShake(entity)) {
            return;
        }
        Level level = entity.m_9236_();
        if (level == null || !level.f_46443_) {
            return;
        }
        trackForLevelKey(level, entity, true);
    }

    public static void onEntityRemoved(Entity entity) {
        if (entity == null || !ScreenShakeBridge.isScreenShake(entity)) {
            return;
        }
        Level level = entity.m_9236_();
        if (level == null) {
            return;
        }
        untrackForLevelKey(level, entity);
    }

    public static void onLevelUnload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof Level level)) {
            return;
        }
        unloadLevelKey(level);
        if (level.f_46443_) {
            resetBudgets();
        }
    }

    public static boolean hasActiveScreenShakes(Level level) {
        if (level == null) {
            return false;
        }
        CopyOnWriteArrayList<WeakReference<Object>> list = findList(level, level.f_46443_);
        if (list == null || list.isEmpty()) {
            return false;
        }
        for (WeakReference<Object> ref : list) {
            Object raw = ref.get();
            if (raw instanceof Entity entity && isActiveInLevel(entity, level)) {
                return true;
            }
            list.remove(ref);
        }
        return false;
    }

    public static float computeScreenShakeAmount(Player player, float delta) {
        if (player == null) {
            return 0.0F;
        }
        Level level = player.m_9236_();
        if (level == null) {
            return 0.0F;
        }
        CopyOnWriteArrayList<WeakReference<Object>> list = findList(level, level.f_46443_);
        if (list == null || list.isEmpty()) {
            return 0.0F;
        }
        return ScreenShakeBridge.computeAmount(list, level, player, delta);
    }

    // Package-private lifecycle hooks for deterministic unit testing without full Level bootstrap.
    static void trackForLevelKey(Object levelKey, Object entityObj, boolean cacheSlot) {
        if (levelKey == null || entityObj == null) {
            return;
        }
        CopyOnWriteArrayList<WeakReference<Object>> list = getOrCreateList(levelKey, cacheSlot);
        for (WeakReference<Object> ref : list) {
            Object existing = ref.get();
            if (existing == entityObj) {
                return;
            }
            if (existing == null) {
                list.remove(ref);
            }
        }
        list.add(new WeakReference<>(entityObj));
    }

    static void untrackForLevelKey(Object levelKey, Object entityObj) {
        if (levelKey == null || entityObj == null) {
            return;
        }
        CopyOnWriteArrayList<WeakReference<Object>> list = findList(levelKey, true);
        if (list == null) {
            return;
        }
        for (WeakReference<Object> ref : list) {
            Object existing = ref.get();
            if (existing == null || existing == entityObj) {
                list.remove(ref);
            }
        }
    }

    static void unloadLevelKey(Object levelKey) {
        if (levelKey == null) {
            return;
        }
        synchronized (SHAKES_BY_LEVEL) {
            SHAKES_BY_LEVEL.remove(levelKey);
            CachedLevelSlot slot = cachedClientSlot;
            if (slot != null) {
                Object cached = slot.levelRef.get();
                if (cached == null || cached == levelKey) {
                    cachedClientSlot = null;
                }
            }
        }
    }

    static int countLiveTrackedForKey(Object levelKey) {
        CopyOnWriteArrayList<WeakReference<Object>> list = findList(levelKey, true);
        if (list == null || list.isEmpty()) {
            return 0;
        }
        int live = 0;
        for (WeakReference<Object> ref : list) {
            if (ref.get() != null) {
                live++;
            } else {
                list.remove(ref);
            }
        }
        return live;
    }

    private static CopyOnWriteArrayList<WeakReference<Object>> findList(Object levelKey, boolean checkClientCache) {
        if (levelKey == null) {
            return null;
        }
        if (checkClientCache) {
            CachedLevelSlot slot = cachedClientSlot;
            if (slot != null && slot.levelRef.get() == levelKey) {
                return slot.entities;
            }
        }
        synchronized (SHAKES_BY_LEVEL) {
            CopyOnWriteArrayList<WeakReference<Object>> list = SHAKES_BY_LEVEL.get(levelKey);
            if (list != null && checkClientCache) {
                cachedClientSlot = new CachedLevelSlot(new WeakReference<>(levelKey), list);
            }
            return list;
        }
    }

    private static CopyOnWriteArrayList<WeakReference<Object>> getOrCreateList(
            Object levelKey, boolean updateClientCache) {
        CopyOnWriteArrayList<WeakReference<Object>> existing = findList(levelKey, updateClientCache);
        if (existing != null) {
            return existing;
        }
        synchronized (SHAKES_BY_LEVEL) {
            CopyOnWriteArrayList<WeakReference<Object>> list = SHAKES_BY_LEVEL.computeIfAbsent(
                    levelKey, k -> new CopyOnWriteArrayList<>());
            if (updateClientCache) {
                cachedClientSlot = new CachedLevelSlot(new WeakReference<>(levelKey), list);
            }
            return list;
        }
    }

    static boolean isActiveInLevel(Entity entity, Level level) {
        return entity.m_6084_() && !entity.m_213877_() && entity.isAddedToWorld() && entity.m_9236_() == level;
    }

    public static boolean canUseFastVoidForge() {
        return VoidForgeBridge.AVAILABLE;
    }

    public static int getVoidForgeCooldown() {
        return VoidForgeBridge.getCooldown();
    }

    public static double getVoidRuneDamage() {
        return VoidForgeBridge.getRuneDamage();
    }

    public static SoundEvent resolveVoidForgeSound() {
        return VoidForgeBridge.resolveSound();
    }

    public static boolean canUseFastCameraSetup() {
        return ScreenShakeConfigBridge.AVAILABLE;
    }

    public static boolean isScreenShakeEnabled() {
        return ScreenShakeConfigBridge.isEnabled();
    }

    public static double resolveMountZoom(Entity vehicle) {
        if (vehicle == null) {
            return 0.0D;
        }
        return MountZoomBridge.resolveZoom(vehicle);
    }

    static double resolveMountZoomRaw(Object vehicle) {
        if (vehicle == null) {
            return 0.0D;
        }
        return MountZoomBridge.resolveZoom(vehicle);
    }

    static double resolveMountZoomForClass(Class<?> vehicleClass) {
        if (vehicleClass == null) {
            return 0.0D;
        }
        return MountZoomBridge.resolveZoomForClass(vehicleClass);
    }

    public static boolean canZoomMountCamera() {
        return CameraZoomBridge.AVAILABLE;
    }

    public static void zoomOutMountCamera(Camera camera, double distance) {
        CameraZoomBridge.zoomOut(camera, distance);
    }

    static MethodHandle findStaticGetter(ClassLoader loader, String className, String fieldName, Class<?> fieldType) {
        try {
            Class<?> owner = Class.forName(className, false, loader);
            Field field = owner.getDeclaredField(fieldName);
            if (!Modifier.isStatic(field.getModifiers()) || field.getType() != fieldType) {
                return null;
            }
            field.setAccessible(true);
            return MethodHandles.lookup().unreflectGetter(field);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Class<?> findClassNoInit(ClassLoader loader, String className) {
        try {
            return Class.forName(className, false, loader);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static InputStream openClassResource(ClassLoader loader, String resourcePath) {
        return loader != null
                ? loader.getResourceAsStream(resourcePath)
                : ClassLoader.getSystemResourceAsStream(resourcePath);
    }

    static Boolean inspectVoidForgeUsesModExplosion(ClassLoader loader) {
        String[] resources = {
                "com/github/L_Ender/cataclysm/items/Void_forge.class",
                "com/github/L_Ender/cataclysm/items/void_forge.class"
        };
        String useOnDesc =
                "(Lnet/minecraft/world/item/context/UseOnContext;)Lnet/minecraft/world/InteractionResult;";
        for (String resource : resources) {
            try (InputStream stream = openClassResource(loader, resource)) {
                if (stream == null) {
                    continue;
                }
                boolean[] flags = new boolean[2]; // [0]=ModSounds.EXPLOSION, [1]=SoundEvents.f_11913_
                ClassReader reader = new ClassReader(stream);
                reader.accept(new ClassVisitor(Opcodes.ASM9) {
                    @Override
                    public MethodVisitor visitMethod(
                            int access, String name, String descriptor, String signature, String[] exceptions) {
                        if (!"m_6225_".equals(name) || !useOnDesc.equals(descriptor)) {
                            return null;
                        }
                        return new MethodVisitor(Opcodes.ASM9) {
                            @Override
                            public void visitFieldInsn(int opcode, String owner, String fieldName, String fieldDesc) {
                                if (opcode != Opcodes.GETSTATIC) {
                                    return;
                                }
                                if ("com/github/L_Ender/cataclysm/init/ModSounds".equals(owner)
                                        && "EXPLOSION".equals(fieldName)
                                        && "Lnet/minecraftforge/registries/RegistryObject;".equals(fieldDesc)) {
                                    flags[0] = true;
                                } else if ("net/minecraft/sounds/SoundEvents".equals(owner)
                                        && "f_11913_".equals(fieldName)
                                        && "Lnet/minecraft/sounds/SoundEvent;".equals(fieldDesc)) {
                                    flags[1] = true;
                                }
                            }
                        };
                    }
                }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                if (flags[0] != flags[1]) {
                    return flags[0];
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    record CameraMountScan(boolean clawdianMountZoom, boolean unknownMountCheck) {}

    static CameraMountScan scanCameraSetupMounts(ClassLoader loader) {
        String resource = "com/github/L_Ender/cataclysm/client/event/ClientEvent.class";
        String cameraSetupDesc =
                "(Lnet/minecraftforge/client/event/ViewportEvent$ComputeCameraAngles;)V";
        String maledictusInternal =
                "com/github/L_Ender/cataclysm/entity/InternalAnimationMonster/IABossMonsters/Maledictus/Maledictus_Entity";
        String aptrgangrInternal =
                "com/github/L_Ender/cataclysm/entity/InternalAnimationMonster/Draugar/Aptrgangr_Entity";
        String clawdianInternal =
                "com/github/L_Ender/cataclysm/entity/InternalAnimationMonster/AcropolisMonsters/Clawdian_Entity";

        try (InputStream stream = openClassResource(loader, resource)) {
            if (stream == null) {
                return new CameraMountScan(false, false);
            }
            boolean[] flags = new boolean[2]; // [0]=clawdian, [1]=unknown
            ClassReader reader = new ClassReader(stream);
            reader.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(
                        int access, String name, String descriptor, String signature, String[] exceptions) {
                    if (!"onCameraSetup".equals(name) || !cameraSetupDesc.equals(descriptor)) {
                        return null;
                    }
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitTypeInsn(int opcode, String type) {
                            if (opcode != Opcodes.INSTANCEOF) {
                                return;
                            }
                            if (clawdianInternal.equals(type)) {
                                flags[0] = true;
                            } else if (!maledictusInternal.equals(type) && !aptrgangrInternal.equals(type)) {
                                flags[1] = true;
                            }
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return new CameraMountScan(flags[0], flags[1]);
        } catch (Throwable ignored) {
            return new CameraMountScan(false, false);
        }
    }

    private static final class VoidForgeBridge {
        private static final String CONFIG_331 = "com.github.L_Ender.cataclysm.config.CMCommonConfig$VoidForge";
        private static final String CONFIG_309 = "com.github.L_Ender.cataclysm.config.CMConfig";
        private static final String MOD_SOUNDS = "com.github.L_Ender.cataclysm.init.ModSounds";

        private static final MethodHandle COOLDOWN_GETTER;
        private static final MethodHandle RUNE_DAMAGE_GETTER;
        private static final MethodHandle MOD_EXPLOSION_GETTER;
        static final boolean USES_MOD_EXPLOSION;
        static final boolean AVAILABLE;

        static {
            ClassLoader loader = CataclysmCompat.class.getClassLoader();
            MethodHandle cooldown = findStaticGetter(loader, CONFIG_331, "cooldown", int.class);
            MethodHandle runeDamage = cooldown != null
                    ? findStaticGetter(loader, CONFIG_331, "runeDamage", double.class)
                    : null;
            if (cooldown == null || runeDamage == null) {
                cooldown = findStaticGetter(loader, CONFIG_309, "VoidForgeCooldown", int.class);
                runeDamage = cooldown != null
                        ? findStaticGetter(loader, CONFIG_309, "Voidrunedamage", double.class)
                        : null;
                if (runeDamage == null) {
                    cooldown = null;
                }
            }

            Boolean modExplosion = inspectVoidForgeUsesModExplosion(loader);
            boolean usesModExplosion = Boolean.TRUE.equals(modExplosion);
            MethodHandle explosionGetter = usesModExplosion
                    ? findStaticGetter(loader, MOD_SOUNDS, "EXPLOSION", RegistryObject.class)
                    : null;

            COOLDOWN_GETTER = cooldown;
            RUNE_DAMAGE_GETTER = runeDamage;
            MOD_EXPLOSION_GETTER = explosionGetter;
            USES_MOD_EXPLOSION = usesModExplosion;
            AVAILABLE = cooldown != null
                    && runeDamage != null
                    && modExplosion != null
                    && (!usesModExplosion || explosionGetter != null);
        }

        static int getCooldown() {
            if (!AVAILABLE) {
                return 100;
            }
            try {
                return (int) COOLDOWN_GETTER.invokeExact();
            } catch (Throwable ignored) {
                return 100;
            }
        }

        static double getRuneDamage() {
            if (!AVAILABLE) {
                return 7.0D;
            }
            try {
                return (double) RUNE_DAMAGE_GETTER.invokeExact();
            } catch (Throwable ignored) {
                return 7.0D;
            }
        }

        static SoundEvent resolveSound() {
            if (!AVAILABLE) {
                return null;
            }
            if (!USES_MOD_EXPLOSION) {
                return SoundEvents.f_11913_;
            }
            try {
                RegistryObject<?> holder = (RegistryObject<?>) MOD_EXPLOSION_GETTER.invokeExact();
                if (holder != null && holder.isPresent() && holder.get() instanceof SoundEvent sound) {
                    return sound;
                }
            } catch (Throwable ignored) {
            }
            return null;
        }
    }

    private static final class ScreenShakeConfigBridge {
        private static final String CONFIG_331 = "com.github.L_Ender.cataclysm.config.CMClientConfig";
        private static final String CONFIG_309 = "com.github.L_Ender.cataclysm.config.CMConfig";

        private static final MethodHandle SCREEN_SHAKE_GETTER;
        static final boolean AVAILABLE;

        static {
            ClassLoader loader = CataclysmCompat.class.getClassLoader();
            MethodHandle getter = findStaticGetter(loader, CONFIG_331, "ScreenShake", boolean.class);
            if (getter == null) {
                getter = findStaticGetter(loader, CONFIG_309, "ScreenShake", boolean.class);
            }
            SCREEN_SHAKE_GETTER = getter;
            AVAILABLE = getter != null;
        }

        static boolean isEnabled() {
            if (!AVAILABLE) {
                return false;
            }
            try {
                return (boolean) SCREEN_SHAKE_GETTER.invokeExact();
            } catch (Throwable ignored) {
                return true;
            }
        }
    }

    private static final class MountZoomBridge {
        private static final String MALEDICTUS_NAME =
                "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.IABossMonsters.Maledictus.Maledictus_Entity";
        private static final String APTRGANGR_NAME =
                "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.Draugar.Aptrgangr_Entity";
        private static final String CLAWDIAN_NAME =
                "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.AcropolisMonsters.Clawdian_Entity";

        private static final Class<?> MALEDICTUS_CLASS;
        private static final Class<?> APTRGANGR_CLASS;
        private static final Class<?> CLAWDIAN_CLASS;
        static final boolean AVAILABLE;

        static {
            ClassLoader loader = CataclysmCompat.class.getClassLoader();
            Class<?> maledictus = findClassNoInit(loader, MALEDICTUS_NAME);
            Class<?> aptrgangr = findClassNoInit(loader, APTRGANGR_NAME);
            CameraMountScan scan = scanCameraSetupMounts(loader);
            Class<?> clawdian = scan.clawdianMountZoom ? findClassNoInit(loader, CLAWDIAN_NAME) : null;

            MALEDICTUS_CLASS = maledictus;
            APTRGANGR_CLASS = aptrgangr;
            CLAWDIAN_CLASS = clawdian;
            AVAILABLE = maledictus != null
                    && aptrgangr != null
                    && !scan.unknownMountCheck
                    && (!scan.clawdianMountZoom || clawdian != null);
        }

        static double resolveZoom(Object vehicle) {
            if (vehicle == null) {
                return 0.0D;
            }
            if (!AVAILABLE) {
                return -1.0D;
            }
            if (MALEDICTUS_CLASS.isInstance(vehicle)) {
                return 6.0D;
            }
            if (APTRGANGR_CLASS.isInstance(vehicle)) {
                return 3.0D;
            }
            if (CLAWDIAN_CLASS != null && CLAWDIAN_CLASS.isInstance(vehicle)) {
                return 6.0D;
            }
            return 0.0D;
        }

        static double resolveZoomForClass(Class<?> vehicleClass) {
            if (vehicleClass == null) {
                return 0.0D;
            }
            if (!AVAILABLE) {
                return -1.0D;
            }
            if (MALEDICTUS_CLASS.isAssignableFrom(vehicleClass)) {
                return 6.0D;
            }
            if (APTRGANGR_CLASS.isAssignableFrom(vehicleClass)) {
                return 3.0D;
            }
            if (CLAWDIAN_CLASS != null && CLAWDIAN_CLASS.isAssignableFrom(vehicleClass)) {
                return 6.0D;
            }
            return 0.0D;
        }
    }

    private static final class CameraZoomBridge {
        private static final MethodHandle GET_MAX_ZOOM;
        private static final MethodHandle MOVE;
        static final boolean AVAILABLE;

        static {
            MethodHandle maxZoom = null;
            MethodHandle move = null;
            try {
                Method mMax = Camera.class.getDeclaredMethod("m_90566_", double.class);
                mMax.setAccessible(true);
                maxZoom = MethodHandles.lookup().unreflect(mMax);

                Method mMove = Camera.class.getDeclaredMethod("m_90568_",
                        double.class, double.class, double.class);
                mMove.setAccessible(true);
                move = MethodHandles.lookup().unreflect(mMove);
            } catch (Throwable ignored) {
                maxZoom = null;
                move = null;
            }
            GET_MAX_ZOOM = maxZoom;
            MOVE = move;
            AVAILABLE = maxZoom != null && move != null;
        }

        static void zoomOut(Camera camera, double distance) {
            if (!AVAILABLE || camera == null) {
                return;
            }
            try {
                double zoom = (double) GET_MAX_ZOOM.invokeExact(camera, distance);
                MOVE.invokeExact(camera, -zoom, 0.0D, 0.0D);
            } catch (Throwable ignored) {
            }
        }
    }

    private static final class ScreenShakeBridge {
        static boolean isScreenShake(Entity entity) {
            return entity instanceof ScreenShake_Entity;
        }

        static float computeAmount(List<WeakReference<Object>> refs, Level level, Player player, float delta) {
            float shakeAmount = 0.0F;
            AABB searchBox = null;
            for (WeakReference<Object> ref : refs) {
                Object raw = ref.get();
                if (!(raw instanceof ScreenShake_Entity shake) || !isActiveInLevel(shake, level)) {
                    refs.remove(ref);
                    continue;
                }
                if (searchBox == null) {
                    searchBox = player.m_20191_().m_82377_(20.0D, 20.0D, 20.0D);
                }
                if (shake.m_20191_().m_82381_(searchBox) && shake.m_20270_(player) < shake.getRadius()) {
                    shakeAmount += shake.getShakeAmount(player, delta);
                }
            }
            return shakeAmount > 1.0F ? 1.0F : shakeAmount;
        }
    }
}
