package io.github.stannummc.stannum.mixin.tacztest;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;

import java.util.Collections;
import java.util.Iterator;
import java.util.Set;

@Pseudo
@Mixin(targets = "com.yongye.tacztest.client.HexagramRenderer", remap = false)
abstract class RulebreakerHexagramMixin {
    @Shadow @Final private static Set<Integer> holders;

    @Redirect(method = "onRenderLevelStage(Lnet/minecraftforge/client/event/RenderLevelStageEvent;)V",
            slice = @Slice(from = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/ClientLevel;m_104735_()Ljava/lang/Iterable;")),
            at = @At(value = "INVOKE", target = "Ljava/lang/Iterable;iterator()Ljava/util/Iterator;"),
            remap = false, require = 0)
    private static Iterator<?> stannum$scanVisibleEntities(Iterable<?> entities) {
        return holders.isEmpty() ? Collections.emptyIterator() : entities.iterator();
    }
}
