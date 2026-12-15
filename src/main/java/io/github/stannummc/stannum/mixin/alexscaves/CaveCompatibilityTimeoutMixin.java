package io.github.stannummc.stannum.mixin.alexscaves;

import com.github.alexmodguy.alexscaves.server.misc.WebHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.io.IOException;
import java.net.URL;
import java.net.URLConnection;

@Pseudo
@Mixin(value = WebHelper.class, remap = false)
abstract class CaveCompatibilityTimeoutMixin {
    @Unique private static final String STANNUM_CAVE_CONFLICTS =
            "assets/alexscaves/warning/mod_generation_conflicts.txt";

    @Redirect(method = "getURLContents(Ljava/lang/String;Ljava/lang/String;)Ljava/io/BufferedReader;",
            at = @At(value = "INVOKE", target = "Ljava/net/URL;openConnection()Ljava/net/URLConnection;"))
    private static URLConnection stannum$boundCompatibilityCheck(URL url, String request, String fallback)
            throws IOException {
        URLConnection connection = url.openConnection();
        if (STANNUM_CAVE_CONFLICTS.equals(fallback)) {
            // WebHelper will use the mod's bundled compatibility list when the remote call fails.
            connection.setConnectTimeout(3000);
            connection.setReadTimeout(5000);
        }
        return connection;
    }

    @Redirect(method = "getURLContents(Ljava/lang/String;Ljava/lang/String;)Ljava/io/BufferedReader;",
            at = @At(value = "INVOKE", target = "Ljava/lang/Class;getClassLoader()Ljava/lang/ClassLoader;"))
    private static ClassLoader stannum$loadBundledCompatibilityList(
            Class<?> original, String request, String fallback) {
        return STANNUM_CAVE_CONFLICTS.equals(fallback)
                ? WebHelper.class.getClassLoader()
                : original.getClassLoader();
    }
}
