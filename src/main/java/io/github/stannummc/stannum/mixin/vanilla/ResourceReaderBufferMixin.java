package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.server.packs.resources.Resource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.io.BufferedReader;
import java.io.Reader;

@Mixin(value = Resource.class, remap = false)
abstract class ResourceReaderBufferMixin {
    @Redirect(method = "m_215508_()Ljava/io/BufferedReader;",
            at = @At(value = "NEW", target = "(Ljava/io/Reader;)Ljava/io/BufferedReader;"), require = 0)
    BufferedReader stannum$useSmallerTextBuffer(Reader reader) {
        // InputStreamReader already buffers encoded bytes. Most models and data files are short.
        return new BufferedReader(reader, 1024);
    }
}
