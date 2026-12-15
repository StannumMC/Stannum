package io.github.stannummc.stannum.mixin.oculus;

import io.github.stannummc.stannum.compat.oculus.OculusRenderTypeCache;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.minecraft.core.Holder;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.client.ChunkRenderTypeSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * Refreshes {@link OculusRenderTypeCache} whenever Oculus/Mekalus switches, reloads, or disables a shaderpack.
 */
@Mixin(value = WorldRenderingSettings.class, remap = false)
abstract class WorldRenderingSettingsCacheMixin {
    @Shadow private Map<Holder.Reference<Block>, ChunkRenderTypeSet> blockTypeIds;

    @Inject(method = "setBlockTypeIds(Ljava/util/Map;)V", at = @At("RETURN"))
    private void stannum$refreshRenderTypeOverrides(CallbackInfo callback) {
        OculusRenderTypeCache.invalidateOverrides(this.blockTypeIds);
    }
}
