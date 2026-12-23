package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.api.entities.ally.IServant;
import com.Polarice3.Goety.common.entities.ally.Summoned;
import com.Polarice3.Goety.common.entities.ally.spider.AbstractSpiderServant;
import io.github.stannummc.stannum.compat.goety.entity.GoetyServantHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = {Summoned.class, AbstractSpiderServant.class}, remap = false)
public abstract class GoetyServantChunkAndBoundMixin {

    @Shadow(remap = false)
    public abstract long getTicketTime();

    @Shadow(remap = false)
    public abstract void setTicketTime(long time);

    @Shadow(remap = false)
    public abstract long decreaseTicketTime();

    @Unique
    private String stannum$cachedBoundDim;

    @Unique
    private ResourceKey<Level> stannum$cachedBoundLevel;

    @Unique
    private long stannum$lastTicketChunk = GoetyServantHelper.NO_CHUNK_TICKET;

    public ResourceKey<Level> getBoundLevel() {
        String dim = ((IServant) this).getBoundDim();
        ResourceKey<Level> resolved = GoetyServantHelper.resolveBoundLevel(
                dim,
                this.stannum$cachedBoundDim,
                this.stannum$cachedBoundLevel);
        this.stannum$cachedBoundDim = dim;
        this.stannum$cachedBoundLevel = resolved;
        return resolved;
    }

    public void chunkLoad() {
        Mob mob = (Mob) (Object) this;
        if (mob.m_9236_().f_46443_) {
            return;
        }
        IServant servant = (IServant) this;
        boolean shouldLoad = servant.shouldChunkLoad();
        long remaining = shouldLoad ? this.decreaseTicketTime() : 0L;
        this.stannum$lastTicketChunk = GoetyServantHelper.updateServantChunkTicket(
                mob,
                shouldLoad,
                5,
                remaining,
                this.getTicketTime(),
                this.stannum$lastTicketChunk,
                this::setTicketTime);
    }
}
