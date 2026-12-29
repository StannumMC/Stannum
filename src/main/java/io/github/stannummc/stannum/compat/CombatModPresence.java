package io.github.stannummc.stannum.compat;

import java.lang.ref.WeakReference;

/** Forge builds its private file index once per completed scan. Keep neither mod files nor old loaders alive. */
public final class CombatModPresence {
    private record Entry(WeakReference<Object> owner, boolean present) {}

    private static volatile Entry better;
    private static volatile Entry epic;

    private CombatModPresence() {}

    public static int lookup(Object list, String id) {
        Entry entry = "bettercombat".equals(id) ? better : "epicfight".equals(id) ? epic : null;
        if (list == null || entry == null || !entry.owner.refersTo(list)) return -1;
        return entry.present ? 1 : 0;
    }

    public static boolean publish(boolean answer, Object list, String id) {
        if ("bettercombat".equals(id)) better = new Entry(new WeakReference<>(list), answer);
        else if ("epicfight".equals(id)) epic = new Entry(new WeakReference<>(list), answer);
        return answer;
    }
}
