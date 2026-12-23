package io.github.stannummc.stannum.mixin.culllessleaves;

import dev.isxander.culllessleaves.CullLessLeaves;
import dev.isxander.culllessleaves.compat.Compat;
import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.compat.embeddium.WorldSliceLeafLineAccess;
import io.github.stannummc.stannum.mixin.embeddium.WorldSliceLookup;
import me.jellysquid.mods.sodium.client.SodiumClientMod;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.LeavesBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.isxander.culllessleaves.CullLessLeaves", remap = false)
abstract class CullLessLeavesSliceMixin {
    @Unique private static final long STANNUM_DEPTH_REFRESH_NS = 250_000_000L;
    @Unique private static volatile boolean stannum$depthInitialized;
    @Unique private static volatile long stannum$depthTimestampNs;
    @Unique private static volatile int stannum$cachedDepth = 1;
    @Unique private static volatile boolean stannum$fastDisabled;

    @Unique
    private static int stannum$cachedDepth() {
        long now = System.nanoTime();
        if (stannum$depthInitialized) {
            long elapsed = now - stannum$depthTimestampNs;
            if (elapsed >= 0L && elapsed < STANNUM_DEPTH_REFRESH_NS) {
                return stannum$cachedDepth;
            }
        }
        int depth = stannum$resolveDepth();
        if (depth < 0) {
            return -1;
        }
        stannum$cachedDepth = depth;
        stannum$depthTimestampNs = now;
        stannum$depthInitialized = true;
        return depth;
    }

    @Unique
    private static int stannum$resolveDepth() {
        try {
            Minecraft mc = Minecraft.m_91087_();
            if (mc == null || mc.f_91066_ == null) {
                return -1;
            }
            var config = CullLessLeaves.getConfig();
            if (config == null) {
                return -1;
            }
            boolean fancy;
            var sodiumOpts = SodiumClientMod.options();
            if (sodiumOpts != null && sodiumOpts.quality != null && sodiumOpts.quality.leavesQuality != null) {
                fancy = sodiumOpts.quality.leavesQuality.isFancy(mc.f_91066_.m_232060_().m_231551_());
            } else {
                fancy = Compat.isFancyLeaves();
            }
            return fancy ? config.depth : 1;
        } catch (Throwable uninitialized) {
            return -1;
        }
    }

    /**
     * Zero-allocation fast path invoked directly by {@code CullLessLeavesBytecodePatcher}:
     * returns {@code 1} to cull, {@code 0} to keep face, or {@code -1} to fall through to upstream.
     * Avoids {@code System.nanoTime()} and {@code CallbackInfoReturnable} allocation on every leaf face.
     */
    @Unique
    private static int stannum$tryFastShouldCullSide(BlockGetter world, BlockPos origin, Direction side) {
        if (stannum$fastDisabled || origin == null || side == null) {
            return -1;
        }
        boolean fastLine = world instanceof WorldSliceLeafLineAccess;
        if (!fastLine && !(world instanceof WorldSliceLookup)) {
            return -1;
        }
        int depth = stannum$resolveDepth();
        if (depth < 0) {
            return -1;
        }
        try {
            int x = origin.m_123341_();
            int y = origin.m_123342_();
            int z = origin.m_123343_();
            int stepX = side.m_122429_();
            int stepY = side.m_122430_();
            int stepZ = side.m_122431_();
            if (fastLine) {
                return ((WorldSliceLeafLineAccess) world)
                        .stannum$areLeavesAlongLine(x, y, z, stepX, stepY, stepZ, depth) ? 1 : 0;
            }
            WorldSliceLookup slice = (WorldSliceLookup) world;
            for (int distance = 0; distance < depth; distance++) {
                x += stepX;
                y += stepY;
                z += stepZ;
                var state = slice.stannum$getBlockState(x, y, z);
                if (state == null || !(state.m_60734_() instanceof LeavesBlock)) {
                    return 0;
                }
            }
            return 1;
        } catch (Throwable failure) {
            stannum$fastDisabled = true;
            OptimizationWarnings.fallback("CullLessLeavesSliceMixin", "CullLessLeaves.shouldCullSide", failure);
            return -1;
        }
    }

    @Inject(method = "shouldCullSide(Lnet/minecraft/world/level/BlockGetter;"
            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private static void stannum$sampleLeafLine(BlockGetter world, BlockPos origin, Direction side,
                                               CallbackInfoReturnable<Boolean> callback) {
        if (stannum$fastDisabled || origin == null || side == null) {
            return;
        }
        boolean fastLine = world instanceof WorldSliceLeafLineAccess;
        if (!fastLine && !(world instanceof WorldSliceLookup)) {
            return;
        }
        int depth = stannum$cachedDepth();
        if (depth < 0) {
            return;
        }
        try {
            int x = origin.m_123341_();
            int y = origin.m_123342_();
            int z = origin.m_123343_();
            int stepX = side.m_122429_();
            int stepY = side.m_122430_();
            int stepZ = side.m_122431_();
            if (fastLine) {
                callback.setReturnValue(((WorldSliceLeafLineAccess) world)
                        .stannum$areLeavesAlongLine(x, y, z, stepX, stepY, stepZ, depth));
                return;
            }
            WorldSliceLookup slice = (WorldSliceLookup) world;
            for (int distance = 0; distance < depth; distance++) {
                x += stepX;
                y += stepY;
                z += stepZ;
                var state = slice.stannum$getBlockState(x, y, z);
                if (state == null || !(state.m_60734_() instanceof LeavesBlock)) {
                    callback.setReturnValue(false);
                    return;
                }
            }
            callback.setReturnValue(true);
        } catch (Throwable failure) {
            stannum$fastDisabled = true;
            OptimizationWarnings.fallback("CullLessLeavesSliceMixin", "CullLessLeaves.shouldCullSide", failure);
        }
    }
}
