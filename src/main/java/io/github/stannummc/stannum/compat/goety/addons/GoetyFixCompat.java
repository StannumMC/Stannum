package io.github.stannummc.stannum.compat.goety.addons;

/**
 * Fast per-class {@link ClassValue} cache for {@code goety-apostle-fix}'s {@code PlayerLeakFixer},
 * avoiding repeated {@code entity.getClass().getName().contains("goety_cataclysm")} string scans
 * across every loaded server entity on player logout and periodic 600-tick sweeps.
 */
public final class GoetyFixCompat {
    private static final ClassValue<Boolean> GOETY_CATACLYSM_ENTITY_CLASS = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return type.getName().contains("goety_cataclysm");
        }
    };

    private GoetyFixCompat() {
    }

    public static boolean isGoetyCataclysmEntity(Object entity) {
        return entity != null && GOETY_CATACLYSM_ENTITY_CLASS.get(entity.getClass());
    }
}
