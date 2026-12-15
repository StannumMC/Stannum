package io.github.stannummc.stannum.compat.goety.common;

import net.minecraft.world.level.LevelAccessor;
import net.minecraftforge.event.level.LevelEvent;

import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Goety-free world-unload lifecycle dispatcher.
 *
 * <p>Contains zero references to {@code com.Polarice3.Goety.*} in its constant pool, so
 * {@code MinecraftForge.EVENT_BUS.addListener(GoetyLevelCleanup::onLevelUnload)} is 100% safe
 * even when Goety is not installed. {@link GoetyCommonCompat} and {@link GoetyRitualStructureCache}
 * self-register their cleanup callbacks when first touched by an active Goety Mixin.
 */
public final class GoetyLevelCleanup {

    private static final CopyOnWriteArrayList<Consumer<LevelAccessor>> UNLOAD_HOOKS = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<Runnable> CLEAR_ALL_HOOKS = new CopyOnWriteArrayList<>();

    private GoetyLevelCleanup() {
    }

    public static void register(Consumer<LevelAccessor> onUnload, Runnable onClearAll) {
        if (onUnload != null) {
            UNLOAD_HOOKS.add(onUnload);
        }
        if (onClearAll != null) {
            CLEAR_ALL_HOOKS.add(onClearAll);
        }
    }

    public static void onLevelUnload(LevelEvent.Unload event) {
        if (UNLOAD_HOOKS.isEmpty()) {
            return;
        }
        LevelAccessor level = event.getLevel();
        for (Consumer<LevelAccessor> hook : UNLOAD_HOOKS) {
            hook.accept(level);
        }
    }

    public static void clearAll() {
        for (Runnable hook : CLEAR_ALL_HOOKS) {
            hook.run();
        }
    }
}
