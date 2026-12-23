package io.github.stannummc.stannum.compat;

import net.minecraft.resources.ResourceLocation;

/** The translated component remains fresh; only the language-independent lookup key is shared. */
public final class VillagerNameKeys {
    private record Entry(String entityKey, ResourceLocation profession, String translationKey) {}
    private static final ThreadLocal<Entry[]> KEYS = ThreadLocal.withInitial(() -> new Entry[32]);

    private VillagerNameKeys() {}

    public static String resolve(String entityKey, ResourceLocation profession) {
        var entries = KEYS.get();
        int slot = (System.identityHashCode(profession) ^ System.identityHashCode(entityKey)) & (entries.length - 1);
        Entry hit = entries[slot];
        if (hit != null && hit.profession == profession && hit.entityKey == entityKey) return hit.translationKey;
        String namespace = profession.m_135827_();
        String key = "minecraft".equals(namespace) ? entityKey + "." + profession.m_135815_()
                : entityKey + "." + namespace + "." + profession.m_135815_();
        entries[slot] = new Entry(entityKey, profession, key);
        return key;
    }
}
