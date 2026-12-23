package io.github.stannummc.stannum.mixin.embeddium;

import me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBuildContext;
import me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBuildOutput;
import me.jellysquid.mods.sodium.client.render.chunk.compile.tasks.ChunkBuilderMeshingTask;
import me.jellysquid.mods.sodium.client.util.task.CancellationToken;
import net.minecraft.client.renderer.RenderType;
import net.minecraftforge.client.ChunkRenderTypeSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;

@Mixin(value = ChunkBuilderMeshingTask.class, remap = false)
abstract class ChunkMeshingRenderTypesMixin implements Iterator<Object> {
    @Unique private static final boolean STANNUM_FAST_RENDER_TYPES =
            Boolean.parseBoolean(System.getProperty("stannum.fastMeshingRenderTypes", "true"));
    @Unique private static final String EXECUTE_DESC =
            "execute(Lme/jellysquid/mods/sodium/client/render/chunk/compile/ChunkBuildContext;"
                    + "Lme/jellysquid/mods/sodium/client/util/task/CancellationToken;)"
                    + "Lme/jellysquid/mods/sodium/client/render/chunk/compile/ChunkBuildOutput;";

    @Unique private List<RenderType> stannum$renderTypes;
    @Unique private int stannum$renderTypeIndex;
    @Unique private boolean stannum$inUse;

    @SuppressWarnings("unchecked")
    @Redirect(method = EXECUTE_DESC, at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/client/ChunkRenderTypeSet;iterator()Ljava/util/Iterator;"))
    private Iterator<RenderType> stannum$iterateRenderTypes(ChunkRenderTypeSet set) {
        if (!STANNUM_FAST_RENDER_TYPES) {
            return set.iterator();
        }
        if (set.isEmpty()) {
            return Collections.emptyIterator();
        }
        List<RenderType> types = set.asList();
        if (types.isEmpty()) {
            return Collections.emptyIterator();
        }
        if (stannum$inUse) {
            return set.iterator();
        }
        stannum$renderTypes = types;
        stannum$renderTypeIndex = 0;
        stannum$inUse = true;
        return (Iterator<RenderType>) (Iterator<?>) this;
    }

    @Inject(method = EXECUTE_DESC, at = @At("RETURN"))
    private void stannum$resetRenderTypeCursor(ChunkBuildContext buildContext,
                                               CancellationToken cancellationToken,
                                               CallbackInfoReturnable<ChunkBuildOutput> callback) {
        stannum$renderTypes = null;
        stannum$inUse = false;
    }

    @Override
    public boolean hasNext() {
        List<RenderType> types = stannum$renderTypes;
        if (types != null && stannum$renderTypeIndex < types.size()) {
            return true;
        }
        stannum$renderTypes = null;
        stannum$inUse = false;
        return false;
    }

    @Override
    public Object next() {
        List<RenderType> types = stannum$renderTypes;
        int index = stannum$renderTypeIndex;
        if (types == null || index >= types.size()) {
            stannum$renderTypes = null;
            stannum$inUse = false;
            throw new NoSuchElementException();
        }
        RenderType type = types.get(index);
        int nextIndex = index + 1;
        if (nextIndex >= types.size()) {
            stannum$renderTypes = null;
            stannum$inUse = false;
        } else {
            stannum$renderTypeIndex = nextIndex;
        }
        return type;
    }
}
