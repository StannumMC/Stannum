package io.github.stannummc.stannum.mixin.tacz;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.tacz.guns.client.resource.pojo.model.CubesItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(value = CubesItem.Deserializer.class, remap = false)
abstract class TacZCubeDeserializerMixin {
    @Unique private static final Gson STANNUM_EXPOSED_FIELDS =
            new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
    @Unique private static final Gson STANNUM_FACE_FIELDS = new Gson();
    @Unique private static final String STANNUM_DESERIALIZE = "deserialize(Lcom/google/gson/JsonElement;"
            + "Ljava/lang/reflect/Type;Lcom/google/gson/JsonDeserializationContext;)"
            + "Lcom/tacz/guns/client/resource/pojo/model/CubesItem;";

    @Redirect(method = STANNUM_DESERIALIZE,
            at = @At(value = "INVOKE", target = "Lcom/google/gson/GsonBuilder;create()Lcom/google/gson/Gson;"))
    private Gson stannum$reuseExposedFieldAdapters(GsonBuilder builder) {
        // TacZ builds this parser with the same expose-only configuration for every cube.
        return STANNUM_EXPOSED_FIELDS;
    }

    @Redirect(method = STANNUM_DESERIALIZE, at = @At(value = "NEW", target = "()Lcom/google/gson/Gson;"))
    private Gson stannum$reuseFaceFieldAdapters() {
        return STANNUM_FACE_FIELDS;
    }
}
