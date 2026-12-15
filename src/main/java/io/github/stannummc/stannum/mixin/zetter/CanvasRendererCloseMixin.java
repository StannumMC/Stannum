package io.github.stannummc.stannum.mixin.zetter;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Map;

@Pseudo
@Mixin(targets = "me.dantaeusb.zetter.client.renderer.CanvasRenderer", remap = false)
abstract class CanvasRendererCloseMixin {
    @Redirect(method = "addCanvas(Ljava/lang/String;Lme/dantaeusb/zetter/storage/AbstractCanvasData;)V",
            at = @At(value = "INVOKE", target = "Ljava/util/Map;remove(Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object stannum$closeReplacedCanvas(Map<?, ?> canvases, Object code) throws Exception {
        Object previous = canvases.remove(code);
        if (previous instanceof AutoCloseable instance) instance.close();
        return previous;
    }
}
