package io.github.stannummc.stannum.mixin.tacz;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.tacz.guns.client.resource.ClientAssetsManager;
import com.tacz.guns.client.resource.pojo.animation.bedrock.BedrockAnimationFile;
import com.tacz.guns.client.resource.pojo.model.BedrockModelPOJO;
import com.tacz.guns.resource.manager.JsonDataManager;
import io.github.stannummc.stannum.config.PerformanceSettings;
import io.github.stannummc.stannum.resources.PreparedModels;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;

@Pseudo
@Mixin(value = JsonDataManager.class, remap = false)
abstract class TacZModelReloadMixin<T> {
    @Unique private static final boolean STANNUM_STREAM_MODELS =
            Boolean.parseBoolean(System.getProperty("stannum.taczStreamModels", "true"));

    @Shadow @Final private Class<T> dataClass;
    @Shadow @Final private Gson gson;
    @Shadow @Final private FileToIdConverter fileToIdConverter;
    @Shadow @Final protected Map<ResourceLocation, T> dataMap;

    @Shadow protected abstract T parseJson(JsonElement json);

    @Inject(method = "prepare(Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)Ljava/lang/Object;",
            at = @At("HEAD"), cancellable = true)
    private void stannum$prepareOneTreeAtATime(ResourceManager manager, ProfilerFiller profiler,
                                               CallbackInfoReturnable<Object> callback) {
        if (!STANNUM_STREAM_MODELS || ((Object) this).getClass() != JsonDataManager.class ||
                (!dataClass.equals(BedrockModelPOJO.class) && !dataClass.equals(BedrockAnimationFile.class))) {
            return;
        }
        long started = System.nanoTime();
        var files = fileToIdConverter.listMatchingResources(manager).entrySet();
        boolean parallel = dataClass.equals(BedrockModelPOJO.class) && gson == ClientAssetsManager.GSON
                && PerformanceSettings.active().parallelModels() && files.size() >= 32;
        Map<ResourceLocation, T> values;
        if (parallel) {
            var entries = new ArrayList<>(files);
            int middle = entries.size() / 2;
            var reader = Executors.newSingleThreadExecutor(task -> {
                Thread thread = new Thread(task, "Stannum TacZ model reader");
                thread.setDaemon(true);
                return thread;
            });
            try {
                var first = CompletableFuture.supplyAsync(
                        () -> stannum$parseModelResources(entries.subList(0, middle)), reader);
                var second = stannum$parseModelResources(entries.subList(middle, entries.size()));
                values = first.join();
                values.putAll(second);
            } finally {
                reader.shutdown();
            }
        } else {
            values = stannum$parseModelResources(files);
        }
        org.apache.logging.log4j.LogManager.getLogger("Stannum").info("Prepared {} TacZ {} entries in {} ms ({} readers)",
                values.size(), dataClass.getSimpleName(), (System.nanoTime() - started) / 1_000_000,
                parallel ? 2 : 1);
        callback.setReturnValue(new PreparedModels<>(values));
    }

    @Unique
    private Map<ResourceLocation, T> stannum$parseModelResources(
            Iterable<Map.Entry<ResourceLocation, Resource>> entries) {
        Map<ResourceLocation, T> values = new HashMap<>();
        for (var entry : entries) {
            ResourceLocation file = entry.getKey();
            ResourceLocation id = fileToIdConverter.fileToId(file);
            try (var reader = entry.getValue().openAsReader()) {
                JsonElement tree = GsonHelper.fromJson(gson, reader, JsonElement.class, true);
                T value = parseJson(tree);
                if (value != null) {
                    values.put(id, value);
                }
            } catch (IOException | JsonParseException | IllegalArgumentException failure) {
                org.apache.logging.log4j.LogManager.getLogger("Stannum").warn("Could not prepare TacZ model or animation {}", file, failure);
            }
        }
        return values;
    }

    @SuppressWarnings("unchecked")
    @Inject(method = "apply(Ljava/lang/Object;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At("HEAD"), cancellable = true)
    private void stannum$publishPreparedModels(Object prepared, ResourceManager manager, ProfilerFiller profiler,
                                               CallbackInfo callback) {
        if (prepared instanceof PreparedModels<?> models) {
            dataMap.clear();
            dataMap.putAll((Map<ResourceLocation, T>) models.values());
            callback.cancel();
        }
    }
}
