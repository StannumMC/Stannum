package io.github.stannummc.stannum.mixin.mru;

import dev.imb11.mru.API;
import org.apache.commons.io.IOUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.io.IOException;
import java.net.URL;
import java.nio.charset.Charset;

@Pseudo
@Mixin(value = API.class, remap = false)
abstract class SoundsSupporterTimeoutMixin {
    @Redirect(method = "get(Ljava/lang/String;)Lcom/google/gson/JsonElement;",
            at = @At(value = "INVOKE",
                    target = "Lorg/apache/commons/io/IOUtils;toString(Ljava/net/URL;Ljava/nio/charset/Charset;)Ljava/lang/String;"))
    private String stannum$boundSupporterListRequest(URL url, Charset charset, String endpoint) throws IOException {
        if (!"/kofi".equals(endpoint)) {
            return IOUtils.toString(url, charset);
        }
        var connection = url.openConnection();
        connection.setConnectTimeout(3000);
        connection.setReadTimeout(4000);
        try (var stream = connection.getInputStream()) {
            return IOUtils.toString(stream, charset);
        }
    }
}
