package io.github.stannummc.stannum.compat;

import net.minecraft.world.item.ItemDisplayContext;

import java.util.Arrays;

/**
 * Allocation-free, deoptimization-free thread-local context stack for {@code a_belated_gift}'s
 * {@code BladeRenderContext}.
 *
 * <p>Replaces the upstream {@code ThreadLocal<Deque<ItemDisplayContext>>} (which called
 * {@code CONTEXTS.remove()} on every empty exit and triggered tens of thousands of HotSpot C2
 * {@code unstable_if/none} uncommon traps on {@code ctx == ItemDisplayContext.GUI}) with:
 * <ul>
 *   <li>a permanent per-thread array stack with a bottom sentinel at index {@code 0}
 *       ({@code item = null, staticFlag = 1}) that never calls {@code ThreadLocal.remove()};</li>
 *   <li>a branch-free cached {@code int topStaticLighting} field ({@code 0}/{@code 1}) read directly
 *       by {@code supportsStaticLighting()} with zero conditional branches and zero boxing;</li>
 *   <li>branchless ordinal bit-math for {@code FIXED}/{@code GUI} matching, preserving exact
 *       semantics for {@code null}, all vanilla display contexts, and custom Forge-extended enum
 *       values.</li>
 * </ul>
 */
public final class BelatedGiftBladeContextCompat {
    public static final String PROPERTY = "stannum.belatedGiftFastContext";
    public static final String TARGET = "cn.star.a_belated_gift.client.render.BladeRenderContext";

    private static final boolean ENABLED_BY_PROPERTY =
            Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));
    private static volatile boolean disabled = !ENABLED_BY_PROPERTY;
    private static volatile boolean warmed;

    private static final ThreadLocal<ContextStack> STACK = ThreadLocal.withInitial(ContextStack::new);

    @SuppressWarnings("unused")
    private static volatile int warmSink;

    private BelatedGiftBladeContextCompat() {}

    public static boolean isEnabled() {
        return !disabled;
    }

    /**
     * Pushes {@code context} onto the thread-local stack.
     *
     * @return {@code true} if handled; {@code false} to fall back to the original {@code BladeRenderContext.enter}.
     */
    public static boolean tryEnter(ItemDisplayContext context) {
        if (disabled) {
            return false;
        }
        try {
            if (!warmed) {
                warmOnce();
            }
            pushOnStack(STACK.get(), context, Ordinals.FIXED, Ordinals.GUI);
            return true;
        } catch (Throwable failure) {
            trip(failure);
            return false;
        }
    }

    /**
     * Pops the top entry (underflow-safe, never removes the {@link ThreadLocal} entry).
     *
     * @return {@code true} if handled; {@code false} to fall back to the original {@code BladeRenderContext.exit}.
     */
    public static boolean tryExit() {
        if (disabled) {
            return false;
        }
        try {
            popFromStack(STACK.get());
            return true;
        } catch (Throwable failure) {
            trip(failure);
            return false;
        }
    }

    /**
     * Reads the branch-free cached static-lighting flag for the current top context.
     *
     * @return {@code 1} for {@code true}, {@code 0} for {@code false}, or {@code -1} to fall back
     *         to the original {@code BladeRenderContext.supportsStaticLighting}.
     */
    public static int trySupportsStaticLighting() {
        if (disabled) {
            return -1;
        }
        try {
            return STACK.get().topStaticLighting;
        } catch (Throwable failure) {
            trip(failure);
            return -1;
        }
    }

    /** Returns the current top {@link ItemDisplayContext}, or {@code null} when empty. */
    public static ItemDisplayContext current() {
        if (disabled) {
            return null;
        }
        try {
            ContextStack stack = STACK.get();
            return stack.items[stack.depth];
        } catch (Throwable failure) {
            trip(failure);
            return null;
        }
    }

    private static void pushOnStack(ContextStack stack, ItemDisplayContext context, int fixedOrd, int guiOrd) {
        int slot = stack.depth + 1;
        ItemDisplayContext[] items = stack.items;
        int[] flags = stack.staticFlags;
        if (slot >= items.length) {
            int nextLen = items.length << 1;
            items = Arrays.copyOf(items, nextLen);
            flags = Arrays.copyOf(flags, nextLen);
            stack.items = items;
            stack.staticFlags = flags;
        }
        int flag = computeStaticFlag(context, fixedOrd, guiOrd);
        items[slot] = context;
        flags[slot] = flag;
        stack.depth = slot;
        stack.topStaticLighting = flag;
    }

    private static void popFromStack(ContextStack stack) {
        int d = stack.depth;
        if (d > 0) {
            stack.items[d] = null;
            int prev = d - 1;
            stack.depth = prev;
            stack.topStaticLighting = stack.staticFlags[prev];
        }
    }

    /**
     * Returns {@code 1} iff {@code context == null || context == FIXED || context == GUI}, else {@code 0}.
     * Uses branchless bit-math for the enum ordinal comparison so C2 never emits {@code unstable_if}
     * traps across arbitrary display-context transitions.
     */
    private static int computeStaticFlag(ItemDisplayContext context, int fixedOrd, int guiOrd) {
        if (context == null) {
            return 1;
        }
        int ord = context.ordinal();
        int d1 = ord ^ fixedOrd;
        int d2 = ord ^ guiOrd;
        return (((d1 | -d1) & (d2 | -d2)) >>> 31) ^ 1;
    }

    private static void warmOnce() {
        if (warmed) {
            return;
        }
        synchronized (BelatedGiftBladeContextCompat.class) {
            if (warmed || disabled) {
                return;
            }
            int fixedOrd = Ordinals.FIXED;
            int guiOrd = Ordinals.GUI;
            ContextStack scratch = new ContextStack();
            ItemDisplayContext[] samples = new ItemDisplayContext[] {
                    null,
                    ItemDisplayContext.FIXED,
                    ItemDisplayContext.GUI,
                    ItemDisplayContext.FIRST_PERSON_RIGHT_HAND,
                    ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                    ItemDisplayContext.GROUND
            };
            int sink = 0;
            for (int i = 0; i < 6000; i++) {
                pushOnStack(scratch, samples[i % samples.length], fixedOrd, guiOrd);
                sink ^= scratch.topStaticLighting;
                if ((i & 7) == 0) {
                    pushOnStack(scratch, samples[(i + 1) % samples.length], fixedOrd, guiOrd);
                    sink ^= scratch.topStaticLighting;
                    popFromStack(scratch);
                }
                popFromStack(scratch);
                if ((i & 31) == 0) {
                    // Also profile underflow popFromStack(depth == 0) so C2 never traps on empty exit().
                    popFromStack(scratch);
                }
            }
            warmSink = sink;
            warmed = true;
        }
    }

    private static void trip(Throwable failure) {
        disabled = true;
        OptimizationWarnings.fallback("belatedGiftFastContext", TARGET, failure);
    }

    private static final class Ordinals {
        static final int FIXED = ItemDisplayContext.FIXED.ordinal();
        static final int GUI = ItemDisplayContext.GUI.ordinal();
    }

    private static final class ContextStack {
        // Index 0 is a permanent bottom sentinel (item = null, staticFlag = 1).
        // Live entries reside at indices 1..depth; depth == 0 represents an empty stack.
        ItemDisplayContext[] items = new ItemDisplayContext[8];
        int[] staticFlags = new int[8];
        int depth;
        int topStaticLighting = 1;

        ContextStack() {
            this.staticFlags[0] = 1;
        }
    }
}
