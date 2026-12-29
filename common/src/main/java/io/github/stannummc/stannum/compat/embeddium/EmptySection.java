package io.github.stannummc.stannum.compat.embeddium;

import net.minecraft.world.level.block.state.BlockState;
import java.util.Arrays;

/** Initialized on the first empty section. Only the immutable air state is shared between workers. */
public final class EmptySection {
    private static volatile BlockState[] air;

    private EmptySection() {}

    public static void fill(Object[] target, Object value) {
        if (target != null && target.getClass() == BlockState[].class && target.length == 4096
                && value instanceof BlockState state) {
            // The matched GETSTATIC supplies WorldSlice.EMPTY_BLOCK_STATE. Racing workers can
            // prepare identical templates, but only publish fully initialized arrays.
            BlockState[] template = air;
            if (template == null) {
                template = new BlockState[4096];
                Arrays.fill(template, state);
                air = template;
            }
            if (template[0] == state) {
                System.arraycopy(template, 0, target, 0, template.length);
                return;
            }
        }
        Arrays.fill(target, value);
    }
}
