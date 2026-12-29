package io.github.stannummc.stannum.compat;

import com.github.exopandora.shouldersurfing.api.client.world.phys.BlockCollisionPredicate;
import com.github.exopandora.shouldersurfing.api.client.world.phys.IObjectPicker;
import com.github.exopandora.shouldersurfing.client.world.phys.ObjectPicker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.function.Function;

/** Only the maxZoom type test may consume the constant miss. The public picker is untouched. */
public interface ZoomClipper {
    BlockHitResult stannum$zoomClip(BlockGetter level, ClipContext context, BlockCollisionPredicate filter);

    static BlockHitResult distance(IObjectPicker picker, BlockGetter level, ClipContext context, BlockCollisionPredicate filter) {
        if (picker instanceof ZoomClipper zoom && picker.getClass() == ObjectPicker.class && context != null
                && context.getClass() == ClipContext.class && plain(context.getFrom()) && plain(context.getTo())) {
            return zoom.stannum$zoomClip(level, context, filter);
        }
        return picker.clip(level, context, filter);
    }

    private static boolean plain(Vec3 v) {
        return v != null && v.getClass() == Vec3.class;
    }

    static Function<ClipContext, BlockHitResult> missFactory() {
        return ignored -> Miss.RESULT;
    }

    final class Miss {
        private static final BlockHitResult RESULT = BlockHitResult.miss(Vec3.ZERO, Direction.DOWN, BlockPos.ZERO);
        private Miss() {}
    }
}
