package io.github.stannummc.stannum.compat.eclipticseasons;

import io.github.stannummc.stannum.compat.OptimizationWarnings;

import com.teamtea.eclipticseasons.api.constant.solar.Season;
import com.teamtea.eclipticseasons.api.constant.solar.SolarTerm;
import com.teamtea.eclipticseasons.api.util.EclipticUtil;
import com.teamtea.eclipticseasons.client.color.season.BiomeColorsHandler;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.ForgeConfigSpec;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.ref.WeakReference;

/**
 * Time-bounded (~250ms) volatile config and season snapshot for Ecliptic Seasons (0.10.x and 0.15.x),
 * eliminating repeated {@link ForgeConfigSpec.ConfigValue#get()} contention across chunk-meshing worker threads.
 *
 * Direct references to {@code com.teamtea.eclipticseasons.*} are isolated inside {@link Bridge}
 * and version-divergent config fields/methods are resolved via {@link MethodHandle}s in {@code Bridge.<clinit>}
 * so callers remain safe across 0.10.x, 0.15.x, and packs where Ecliptic Seasons is absent.
 */
public final class EclipticSeasonsCompat {
    public static final long REFRESH_INTERVAL_NS = 250_000_000L;
    private static final long REFRESH_INTERVAL_MS = REFRESH_INTERVAL_NS / 1_000_000L;

    private static final boolean PRESENT = detectEclipticSeasons();
    private static volatile Snapshot cached;
    private static volatile FlagOverride flagOverride;
    private static volatile boolean bypassDisabled;

    private EclipticSeasonsCompat() {}

    private static boolean detectEclipticSeasons() {
        try {
            return Class.forName(
                    "com.teamtea.eclipticseasons.config.ClientConfig",
                    false,
                    EclipticSeasonsCompat.class.getClassLoader()) != null;
        } catch (Throwable absent) {
            return false;
        }
    }

    public static boolean isPresent() {
        return PRESENT;
    }

    public static boolean isReady() {
        if (flagOverride != null) {
            return true;
        }
        return PRESENT && currentSnapshot().cacheable;
    }

    /**
     * Single-snapshot equivalent of {@code isReady() && !isSnowyWinter()} for per-block meshing fast paths.
     */
    public static boolean isReadyWithoutSnowyWinter() {
        FlagOverride override = flagOverride;
        if (override != null) {
            if (override.snowyWinter != null) {
                return !override.snowyWinter;
            }
            return !PRESENT || !currentSnapshot().snowyWinter;
        }
        if (!PRESENT) {
            return false;
        }
        Snapshot snap = currentSnapshot();
        return snap.cacheable && !snap.snowyWinter;
    }

    public static boolean isSnowyWinter() {
        FlagOverride override = flagOverride;
        if (override != null && override.snowyWinter != null) {
            return override.snowyWinter;
        }
        if (!PRESENT) {
            return false;
        }
        return currentSnapshot().snowyWinter;
    }

    public static boolean isFlowerOnGrass() {
        FlagOverride override = flagOverride;
        if (override != null && override.flowerOnGrass != null) {
            return override.flowerOnGrass;
        }
        if (!PRESENT) {
            return false;
        }
        return currentSnapshot().flowerOnGrass;
    }

    public static boolean isSeasonalColorEnabled() {
        FlagOverride override = flagOverride;
        if (override != null && override.seasonalGrassColorChange != null) {
            return override.seasonalGrassColorChange;
        }
        if (!PRESENT) {
            return false;
        }
        return currentSnapshot().seasonalGrassColorChange;
    }

    public static boolean isLeavesSeasonalColorEnabled() {
        FlagOverride override = flagOverride;
        if (override != null) {
            boolean grass = override.seasonalGrassColorChange != null && override.seasonalGrassColorChange;
            boolean extend = override.seasonalColorChangeExtend == null || override.seasonalColorChangeExtend;
            return grass && extend;
        }
        if (!PRESENT) {
            return false;
        }
        Snapshot snap = currentSnapshot();
        return snap.seasonalGrassColorChange && snap.seasonalColorChangeExtend;
    }

    public static boolean isSmootherSeasonalColorEnabled() {
        FlagOverride override = flagOverride;
        if (override != null && override.smootherSeasonalGrassColorChange != null) {
            return override.smootherSeasonalGrassColorChange;
        }
        if (!PRESENT) {
            return false;
        }
        return currentSnapshot().smootherSeasonalGrassColorChange;
    }

    public static boolean isSpring(Level level) {
        FlagOverride override = flagOverride;
        if (override != null && override.spring != null) {
            return override.spring;
        }
        if (!PRESENT || level == null) {
            return false;
        }
        Snapshot snap = currentSnapshot();
        WeakReference<Level> ref = snap.springLevelRef;
        if (ref != null && ref.get() == level) {
            return snap.spring;
        }
        boolean spring = Bridge.isSpringNow(level);
        if (snap.cacheable) {
            cached = new Snapshot(
                    snap.timestampMs,
                    snap.snowyWinter,
                    snap.flowerOnGrass,
                    snap.seasonalGrassColorChange,
                    snap.seasonalColorChangeExtend,
                    snap.smootherSeasonalGrassColorChange,
                    new WeakReference<>(level),
                    spring,
                    true);
        }
        return spring;
    }

    public static boolean shouldBypassSeasonalColor() {
        FlagOverride override = flagOverride;
        if (override != null) {
            if (override.seasonalGrassColorChange != null) {
                return !override.seasonalGrassColorChange;
            }
            return !PRESENT || !currentSnapshot().seasonalGrassColorChange;
        }
        if (!PRESENT || bypassDisabled) {
            return false;
        }
        try {
            Snapshot snap = currentSnapshot();
            return snap.cacheable && !snap.seasonalGrassColorChange;
        } catch (Throwable failure) {
            bypassDisabled = true;
            OptimizationWarnings.fallback("EclipticSeasonsCompat", "shouldBypassSeasonalColor", failure);
            return false;
        }
    }

    public static boolean shouldBypassLeavesSeasonalColor() {
        FlagOverride override = flagOverride;
        if (override != null) {
            boolean grass = override.seasonalGrassColorChange != null && override.seasonalGrassColorChange;
            boolean extend = override.seasonalColorChangeExtend == null || override.seasonalColorChangeExtend;
            return !(grass && extend);
        }
        if (!PRESENT || bypassDisabled) {
            return false;
        }
        try {
            Snapshot snap = currentSnapshot();
            return snap.cacheable && !(snap.seasonalGrassColorChange && snap.seasonalColorChangeExtend);
        } catch (Throwable failure) {
            bypassDisabled = true;
            OptimizationWarnings.fallback("EclipticSeasonsCompat", "shouldBypassLeavesSeasonalColor", failure);
            return false;
        }
    }

    public static boolean isPositionInvariantFoliageResolver(ColorResolver resolver) {
        if (resolver == null) {
            return false;
        }
        FlagOverride override = flagOverride;
        if (override != null && override.customFoliageResolver == resolver) {
            return override.seasonalGrassColorChange == null || !override.seasonalGrassColorChange;
        }
        return PRESENT && shouldBypassSeasonalColor() && Bridge.isFoliageResolver(resolver);
    }

    public static boolean isPositionInvariantGrassResolver(ColorResolver resolver) {
        if (resolver == null) {
            return false;
        }
        FlagOverride override = flagOverride;
        if (override != null && override.customGrassResolver == resolver) {
            return override.seasonalGrassColorChange == null || !override.seasonalGrassColorChange;
        }
        return PRESENT && shouldBypassSeasonalColor() && Bridge.isGrassResolver(resolver);
    }

    /**
     * Allocation-free, headless-safe HSB-to-ARGB conversion that is 100% bit-for-bit identical
     * to {@code java.awt.Color.getHSBColor(hue, saturation, brightness).getRGB()}.
     */
    public static int hsbToRgb(float hue, float saturation, float brightness) {
        int r = 0;
        int g = 0;
        int b = 0;
        if (saturation == 0.0F) {
            r = g = b = (int) (brightness * 255.0F + 0.5F);
        } else {
            float h = (hue - (float) Math.floor(hue)) * 6.0F;
            float f = h - (float) Math.floor(h);
            float p = brightness * (1.0F - saturation);
            float q = brightness * (1.0F - saturation * f);
            float t = brightness * (1.0F - (saturation * (1.0F - f)));
            switch ((int) h) {
                case 0 -> {
                    r = (int) (brightness * 255.0F + 0.5F);
                    g = (int) (t * 255.0F + 0.5F);
                    b = (int) (p * 255.0F + 0.5F);
                }
                case 1 -> {
                    r = (int) (q * 255.0F + 0.5F);
                    g = (int) (brightness * 255.0F + 0.5F);
                    b = (int) (p * 255.0F + 0.5F);
                }
                case 2 -> {
                    r = (int) (p * 255.0F + 0.5F);
                    g = (int) (brightness * 255.0F + 0.5F);
                    b = (int) (t * 255.0F + 0.5F);
                }
                case 3 -> {
                    r = (int) (p * 255.0F + 0.5F);
                    g = (int) (q * 255.0F + 0.5F);
                    b = (int) (brightness * 255.0F + 0.5F);
                }
                case 4 -> {
                    r = (int) (t * 255.0F + 0.5F);
                    g = (int) (p * 255.0F + 0.5F);
                    b = (int) (brightness * 255.0F + 0.5F);
                }
                case 5 -> {
                    r = (int) (brightness * 255.0F + 0.5F);
                    g = (int) (p * 255.0F + 0.5F);
                    b = (int) (q * 255.0F + 0.5F);
                }
                default -> {
                }
            }
        }
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    public static void setTestOverride(Boolean snowyWinter, Boolean flowerOnGrass,
                                       Boolean seasonalGrassColorChange, Boolean spring,
                                       ColorResolver customGrassResolver, ColorResolver customFoliageResolver) {
        setTestOverride(snowyWinter, flowerOnGrass, seasonalGrassColorChange, null, null,
                spring, customGrassResolver, customFoliageResolver);
    }

    public static void setTestOverride(Boolean snowyWinter, Boolean flowerOnGrass,
                                       Boolean seasonalGrassColorChange, Boolean seasonalColorChangeExtend,
                                       Boolean smootherSeasonalGrassColorChange, Boolean spring,
                                       ColorResolver customGrassResolver, ColorResolver customFoliageResolver) {
        flagOverride = new FlagOverride(
                snowyWinter,
                flowerOnGrass,
                seasonalGrassColorChange,
                seasonalColorChangeExtend,
                smootherSeasonalGrassColorChange,
                spring,
                customGrassResolver,
                customFoliageResolver);
    }

    public static void clearTestOverride() {
        flagOverride = null;
        cached = null;
        bypassDisabled = false;
    }

    private static Snapshot currentSnapshot() {
        long nowMs = System.currentTimeMillis();
        Snapshot snap = cached;
        if (snap != null && snap.cacheable) {
            long elapsed = nowMs - snap.timestampMs;
            if (elapsed >= 0L && elapsed < REFRESH_INTERVAL_MS) {
                return snap;
            }
        }
        return refreshSnapshotCold(nowMs, snap);
    }

    private static Snapshot refreshSnapshotCold(long nowMs, Snapshot previous) {
        Snapshot refreshed = Bridge.readSnapshot(nowMs, previous);
        if (refreshed.cacheable) {
            cached = refreshed;
        }
        return refreshed;
    }

    private record Snapshot(
            long timestampMs,
            boolean snowyWinter,
            boolean flowerOnGrass,
            boolean seasonalGrassColorChange,
            boolean seasonalColorChangeExtend,
            boolean smootherSeasonalGrassColorChange,
            WeakReference<Level> springLevelRef,
            boolean spring,
            boolean cacheable
    ) {}

    private record FlagOverride(
            Boolean snowyWinter,
            Boolean flowerOnGrass,
            Boolean seasonalGrassColorChange,
            Boolean seasonalColorChangeExtend,
            Boolean smootherSeasonalGrassColorChange,
            Boolean spring,
            ColorResolver customGrassResolver,
            ColorResolver customFoliageResolver
    ) {}

    private static final class Bridge {
        private static final MethodHandle IS_SNOWY_WINTER;
        private static final MethodHandle COMMON_SPEC_GETTER;
        private static final MethodHandle SPEC_IS_LOADED;
        private static final MethodHandle SNOWY_SPEC_GETTER;
        private static final MethodHandle FLOWER_SPEC_GETTER;
        private static final MethodHandle SEASONAL_GRASS_SPEC_GETTER;
        private static final MethodHandle SEASONAL_EXTEND_SPEC_GETTER;
        private static final MethodHandle SMOOTHER_COLOR_SPEC_GETTER;

        static {
            ClassLoader cl = Bridge.class.getClassLoader();
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();

            IS_SNOWY_WINTER = findStaticMethod(
                    lookup, cl, "com.teamtea.eclipticseasons.config.CommonConfig", "isSnowyWinter", boolean.class);
            MethodHandle commonSpecGetter = null;
            MethodHandle specLoaded = null;
            try {
                Class<?> specClass = Class.forName("net.minecraftforge.common.ForgeConfigSpec", false, cl);
                MethodHandle rawGetter = findStaticGetter(
                        lookup, cl, "com.teamtea.eclipticseasons.config.CommonConfig", "COMMON_CONFIG", specClass);
                if (rawGetter != null) {
                    commonSpecGetter = rawGetter.asType(MethodType.methodType(Object.class));
                }
                specLoaded = lookup.findVirtual(specClass, "isLoaded", MethodType.methodType(boolean.class))
                        .asType(MethodType.methodType(boolean.class, Object.class));
            } catch (Throwable ignored) {
            }
            COMMON_SPEC_GETTER = commonSpecGetter;
            SPEC_IS_LOADED = specLoaded;

            MethodHandle snowySpec = findBooleanSpecGetter(
                    lookup, cl, "com.teamtea.eclipticseasons.config.CommonConfig$Snow", "snowyWinter");
            if (snowySpec == null) {
                snowySpec = findBooleanSpecGetter(
                        lookup, cl, "com.teamtea.eclipticseasons.config.CommonConfig$Season", "snowyWinter");
            }
            SNOWY_SPEC_GETTER = snowySpec;

            String rendererClass = "com.teamtea.eclipticseasons.config.ClientConfig$Renderer";
            FLOWER_SPEC_GETTER = findBooleanSpecGetter(lookup, cl, rendererClass, "flowerOnGrass");
            SEASONAL_GRASS_SPEC_GETTER = findBooleanSpecGetter(lookup, cl, rendererClass, "seasonalGrassColorChange");
            SEASONAL_EXTEND_SPEC_GETTER = findBooleanSpecGetter(lookup, cl, rendererClass, "seasonalColorChangeExtend");
            SMOOTHER_COLOR_SPEC_GETTER = findBooleanSpecGetter(lookup, cl, rendererClass, "smootherSeasonalGrassColorChange");
        }

        private Bridge() {}

        private static MethodHandle findStaticMethod(
                MethodHandles.Lookup lookup, ClassLoader cl, String className, String methodName, Class<?> returnType
        ) {
            try {
                Class<?> owner = Class.forName(className, false, cl);
                return lookup.findStatic(owner, methodName, MethodType.methodType(returnType));
            } catch (Throwable absent) {
                return null;
            }
        }

        private static <T> MethodHandle findStaticGetter(
                MethodHandles.Lookup lookup, ClassLoader cl, String className, String fieldName, Class<T> fieldType
        ) {
            try {
                Class<?> owner = Class.forName(className, false, cl);
                return lookup.findStaticGetter(owner, fieldName, fieldType);
            } catch (Throwable absent) {
                return null;
            }
        }

        private static MethodHandle findBooleanSpecGetter(
                MethodHandles.Lookup lookup, ClassLoader cl, String className, String fieldName
        ) {
            return findStaticGetter(lookup, cl, className, fieldName, ForgeConfigSpec.BooleanValue.class);
        }

        static Snapshot readSnapshot(long now, Snapshot previous) {
            Boolean snowyBox = readSnowyWinterOrNull();
            Boolean flowerBox = readSpecBooleanOrNull(FLOWER_SPEC_GETTER);
            Boolean seasonalBox = readSpecBooleanOrNull(SEASONAL_GRASS_SPEC_GETTER);
            Boolean extendBox = SEASONAL_EXTEND_SPEC_GETTER != null
                    ? readSpecBooleanOrNull(SEASONAL_EXTEND_SPEC_GETTER)
                    : Boolean.TRUE;
            Boolean smootherBox = SMOOTHER_COLOR_SPEC_GETTER != null
                    ? readSpecBooleanOrNull(SMOOTHER_COLOR_SPEC_GETTER)
                    : Boolean.FALSE;

            boolean allLoaded = snowyBox != null
                    && flowerBox != null
                    && seasonalBox != null
                    && extendBox != null
                    && smootherBox != null;
            boolean snowy = snowyBox != null ? snowyBox : true;
            boolean flower = flowerBox != null ? flowerBox : true;
            boolean seasonalColor = seasonalBox != null ? seasonalBox : true;
            boolean seasonalExtend = extendBox != null ? extendBox : true;
            boolean smootherColor = smootherBox != null ? smootherBox : false;

            WeakReference<Level> prevRef = previous == null ? null : previous.springLevelRef;
            Level prevLevel = prevRef == null ? null : prevRef.get();
            boolean spring = false;
            WeakReference<Level> nextRef = null;
            if (prevLevel != null && snowyBox != null) {
                spring = isSpringNow(prevLevel);
                nextRef = prevRef;
            }
            return new Snapshot(
                    now, snowy, flower, seasonalColor, seasonalExtend, smootherColor, nextRef, spring, allLoaded);
        }

        private static Boolean readSnowyWinterOrNull() {
            if (SNOWY_SPEC_GETTER != null) {
                Boolean fromSpec = readSpecBooleanOrNull(SNOWY_SPEC_GETTER);
                if (fromSpec != null) {
                    return fromSpec;
                }
                return null;
            }
            if (IS_SNOWY_WINTER != null) {
                try {
                    if (COMMON_SPEC_GETTER != null && SPEC_IS_LOADED != null) {
                        Object commonSpec = (Object) COMMON_SPEC_GETTER.invokeExact();
                        if (commonSpec != null && !(boolean) SPEC_IS_LOADED.invokeExact(commonSpec)) {
                            return null;
                        }
                    }
                    return (boolean) IS_SNOWY_WINTER.invokeExact();
                } catch (Throwable unloaded) {
                    return null;
                }
            }
            return null;
        }

        private static Boolean readSpecBooleanOrNull(MethodHandle specGetter) {
            if (specGetter == null) {
                return null;
            }
            try {
                ForgeConfigSpec.BooleanValue spec = (ForgeConfigSpec.BooleanValue) specGetter.invokeExact();
                return spec != null ? spec.get() : null;
            } catch (Throwable unloaded) {
                return null;
            }
        }

        static boolean isSpringNow(Level level) {
            try {
                SolarTerm term = EclipticUtil.getNowSolarTerm(level);
                return term == null || term.getSeason() == Season.SPRING;
            } catch (Throwable ignored) {
                return true;
            }
        }

        static boolean isFoliageResolver(ColorResolver resolver) {
            try {
                return resolver == BiomeColorsHandler.FOLIAGE_COLOR;
            } catch (Throwable ignored) {
                return false;
            }
        }

        static boolean isGrassResolver(ColorResolver resolver) {
            try {
                return resolver == BiomeColorsHandler.GRASS_COLOR;
            } catch (Throwable ignored) {
                return false;
            }
        }
    }
}
