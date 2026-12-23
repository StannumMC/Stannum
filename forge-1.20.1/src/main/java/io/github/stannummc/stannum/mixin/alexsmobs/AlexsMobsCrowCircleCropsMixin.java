package io.github.stannummc.stannum.mixin.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.ai.CrowAICircleCrops;
import io.github.stannummc.stannum.compat.AlexsMobsCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Overrides {@link MoveToBlockGoal#m_25626_()} ({@code findNearestBlock}) on {@link CrowAICircleCrops}
 * to skip {@code 16x16x16} chunk sections containing zero {@code AMTagRegistry.CROW_FOODBLOCKS} blocks
 * via {@code LevelChunkSection.maybeHas}, while preserving 100% identical block visit order and chosen
 * target coordinates when crops are present.
 */
@Mixin(value = CrowAICircleCrops.class, remap = false)
public abstract class AlexsMobsCrowCircleCropsMixin extends MoveToBlockGoal {
    @Unique
    private static final ThreadLocal<BlockPos[]> STANNUM_OUT_POS =
            ThreadLocal.withInitial(() -> new BlockPos[1]);

    protected AlexsMobsCrowCircleCropsMixin(PathfinderMob mob, double speedModifier, int searchRange) {
        super(mob, speedModifier, searchRange);
    }

    @Override
    protected boolean m_25626_() {
        if (!AlexsMobsCompat.FAST_CROW_AI_ENABLED || (Object) this.getClass() != CrowAICircleCrops.class) {
            return super.m_25626_();
        }
        BlockPos[] out = STANNUM_OUT_POS.get();
        out[0] = null;
        Boolean result = AlexsMobsCompat.tryFindNearestCropBlock(
                (CrowAICircleCrops) (Object) this, this.f_25598_, this.f_25603_, out);
        if (result == null) {
            return super.m_25626_();
        }
        if (result) {
            this.f_25602_ = out[0];
            out[0] = null;
            return true;
        }
        return false;
    }
}
