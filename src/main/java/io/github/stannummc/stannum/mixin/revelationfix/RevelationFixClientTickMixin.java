package io.github.stannummc.stannum.mixin.revelationfix;

import com.mega.revelationfix.client.event.handler.ClientEventsHandler;
import com.mega.revelationfix.common.event.handler.ClientEventHandler;
import io.github.stannummc.stannum.compat.goety.addons.RevelationFixCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;
import java.util.Set;

/**
 * Eliminates repeated 1,200-element {@code List.toArray()} and {@code Set.toArray()} copies every
 * 10 client ticks in {@code RevelationFix 4.0} ({@link ClientEventHandler}) and {@code 4.9}
 * ({@link ClientEventsHandler}).
 */
@Pseudo
@Mixin(value = {ClientEventHandler.class, ClientEventsHandler.class}, remap = false)
public abstract class RevelationFixClientTickMixin {

    @Redirect(
            method = "clientTick(Lnet/minecraftforge/event/TickEvent$ClientTickEvent;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/List;toArray()[Ljava/lang/Object;"
            ),
            require = 0
    )
    private static Object[] stannum$reuseVanillaItemsArray(List<?> list) {
        return RevelationFixCompat.cachedListToArray(list);
    }

    @Redirect(
            method = "clientTick(Lnet/minecraftforge/event/TickEvent$ClientTickEvent;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/Set;toArray()[Ljava/lang/Object;"
            ),
            require = 0
    )
    private static Object[] stannum$reusePuzzleItemsArray(Set<?> set) {
        return RevelationFixCompat.cachedSetToArray(set);
    }
}
