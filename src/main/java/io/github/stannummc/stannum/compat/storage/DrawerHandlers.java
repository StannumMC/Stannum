package io.github.stannummc.stannum.compat.storage;

import java.util.ArrayList;
import java.util.List;

public final class DrawerHandlers {
    private DrawerHandlers() {}

    // Check the final runtime method, including overrides introduced by other transformations.
    private static final ClassValue<Boolean> IDENTITY = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            switch (type.getName()) {
                case "com.buuz135.functionalstorage.block.tile.DrawerTile$1",
                     "com.buuz135.functionalstorage.block.tile.CompactingDrawerTile$1",
                     "com.buuz135.functionalstorage.block.tile.SimpleCompactingDrawerTile$1",
                     "com.buuz135.functionalstorage.inventory.EnderInventoryHandler":
                    try {
                        return type.getMethod("equals", Object.class).getDeclaringClass() == Object.class;
                    } catch (NoSuchMethodException | SecurityException | NoClassDefFoundError ignored) {
                        return false;
                    }
                default:
                    return false;
            }
        }
    };

    public static void remember(Object selector, int position) {
        if (selector instanceof HandlerPosition known) known.stannum$handlerPosition(position);
    }

    public static boolean contains(List<?> handlers, Object handler, Object selector) {
        if (handlers != null && handlers.getClass() == ArrayList.class
                && selector instanceof HandlerPosition known && handler != null) {
            int position = known.stannum$handlerPosition();
            if (position > 0 && position <= handlers.size()
                    && handlers.get(position - 1) == handler && IDENTITY.get(handler.getClass())) return true;
        }
        // A moved or duplicated handler can still be present. Never rebuild or retry here.
        return handlers.contains(handler);
    }
}
