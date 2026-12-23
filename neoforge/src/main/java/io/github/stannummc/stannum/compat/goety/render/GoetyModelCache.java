package io.github.stannummc.stannum.compat.goety.render;

import com.Polarice3.Goety.Goety;
import com.Polarice3.Goety.client.render.CuriosRenderer;
import com.Polarice3.Goety.client.render.model.DarkArmorModel;
import com.Polarice3.Goety.common.blocks.CryptChestBlock;
import com.Polarice3.Goety.common.blocks.entities.BlackCrystalBlockEntity;
import com.Polarice3.Goety.common.blocks.entities.CryptChestBlockEntity;
import com.Polarice3.Goety.common.blocks.entities.LoftyChestBlockEntity;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.stannummc.stannum.compat.ModelPartFastStream;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Render-thread {@link Model} and {@link ResourceLocation} cache for Goety block-entity skulls,
 * plushies, custom armors, Curios robes, Lich first-person arm, and {@code ModISTER} item BEs.
 *
 * Automatically invalidates whenever {@link EntityModelSet} or its internal baked {@code roots}
 * map changes across resource reloads ({@code F3+T}), without holding strong references to
 * {@link EntityModelSet} or reloaded layer roots.
 */
public final class GoetyModelCache {
    public static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.goetyModelCache", "true"));

    public static final ResourceLocation LICH_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("goety", "textures/entity/lich.png");
    public static final ResourceLocation SOUL_ENERGY_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("goety", "textures/gui/soul_energy.png");
    public static final ResourceLocation SOUL_ENERGY_BAR_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("goety", "textures/gui/soul_energy_bar.png");
    public static final ResourceLocation DEFAULT_PLUSHIE_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("goety", "textures/entity/plushie/0.png");

    private static final String DEFAULT_CURIOS_FOLDER = "textures/models/curios/";
    private static final Map<BlockState, ResourceLocation> PLUSHIE_STATE_TEXTURES = new ConcurrentHashMap<>(32);
    private static final Map<String, ResourceLocation> CURIOS_TEXTURES = new ConcurrentHashMap<>(64);
    private static final Map<String, ResourceLocation> ARMOR_TEXTURES = new ConcurrentHashMap<>(32);
    private static boolean computingPlushieTexture;

    private static final MethodHandle ENTITY_MODEL_SET_ROOTS_GETTER = resolveRootsGetter();
    private static final MethodHandle DARK_ARMOR_VILLAGER_SETTER = resolveDarkArmorVillagerSetter();

    private record CacheKey(ModelLayerLocation layer, Class<?> modelType, int variant) {}

    private record CachedEntry<M extends Model>(M model, ModelPart root, ModelPart[] allParts) {
        void resetParts() {
            ModelPart[] parts = this.allParts;
            for (int i = 0, len = parts.length; i < len; i++) {
                ModelPart p = parts[i];
                p.resetPose();
                p.visible = true;
                p.skipDraw = false;
            }
        }
    }

    // Render-thread-only model cache state
    private static WeakReference<EntityModelSet> cachedModelSetRef = new WeakReference<>(null);
    private static WeakReference<Object> cachedRootsMapRef = new WeakReference<>(null);
    private static final Map<CacheKey, CachedEntry<?>> RENDER_THREAD_MODELS = new HashMap<>(24);
    private static CachedEntry<?> pendingBakedModel;

    // Render-thread-only lazy dummy BlockEntities for ModISTER
    private static final Map<Block, CryptChestBlockEntity> CRYPT_CHEST_BES = new WeakHashMap<>(4);
    private static final Map<Block, LoftyChestBlockEntity> LOFTY_CHEST_BES = new WeakHashMap<>(4);
    private static final Map<Block, BlackCrystalBlockEntity> BLACK_CRYSTAL_BES = new WeakHashMap<>(4);

    private GoetyModelCache() {}

    private static MethodHandle resolveDarkArmorVillagerSetter() {
        try {
            Field f = DarkArmorModel.class.getDeclaredField("villager");
            if (f.getType() != boolean.class) {
                return null;
            }
            f.setAccessible(true);
            return MethodHandles.lookup().unreflectSetter(f);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static MethodHandle resolveRootsGetter() {
        String[] candidates = {"roots", "roots"};
        for (String name : candidates) {
            try {
                Field f = EntityModelSet.class.getDeclaredField(name);
                f.setAccessible(true);
                return MethodHandles.lookup().unreflectGetter(f);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static Object readRootsToken(EntityModelSet modelSet) {
        if (ENTITY_MODEL_SET_ROOTS_GETTER == null || modelSet == null) {
            return modelSet;
        }
        try {
            Object roots = ENTITY_MODEL_SET_ROOTS_GETTER.invoke(modelSet);
            return roots != null ? roots : modelSet;
        } catch (Throwable ignored) {
            return modelSet;
        }
    }

    public static void invalidate() {
        if (RenderSystem.isOnRenderThread()) {
            RENDER_THREAD_MODELS.clear();
            cachedModelSetRef = new WeakReference<>(null);
            cachedRootsMapRef = new WeakReference<>(null);
            pendingBakedModel = null;
        }
    }

    private static void ensureEpochOnRenderThread(EntityModelSet modelSet) {
        Object rootsToken = readRootsToken(modelSet);
        if (cachedModelSetRef.get() != modelSet || cachedRootsMapRef.get() != rootsToken) {
            RENDER_THREAD_MODELS.clear();
            cachedModelSetRef = new WeakReference<>(modelSet);
            cachedRootsMapRef = new WeakReference<>(rootsToken);
            pendingBakedModel = null;
        }
    }

    /**
     * Step 1 of a zero-allocation {@code EntityModelSet.bakeLayer} + {@code new Model(root)} redirect pair.
     * On the render thread, fetches or creates the cached {@link Model}, resets all {@link ModelPart} poses
     * and visibility to baked defaults, stashes the model for {@link #consumeModel}, and returns its root.
     */
    @SuppressWarnings("unchecked")
    public static <M extends Model> ModelPart beginBake(
            EntityModelSet modelSet,
            ModelLayerLocation layer,
            Class<M> modelType,
            int variant,
            Function<ModelPart, M> factory) {
        if (!ENABLED || modelSet == null || layer == null || !RenderSystem.isOnRenderThread()) {
            pendingBakedModel = null;
            return modelSet.bakeLayer(layer);
        }
        ensureEpochOnRenderThread(modelSet);
        CacheKey key = new CacheKey(layer, modelType, variant);
        CachedEntry<M> entry = (CachedEntry<M>) RENDER_THREAD_MODELS.get(key);
        if (entry == null) {
            ModelPart bakedRoot = modelSet.bakeLayer(layer);
            M created = factory.apply(bakedRoot);
            ModelPart[] allParts = ModelPartFastStream.partsArray(bakedRoot);
            entry = new CachedEntry<>(created, bakedRoot, allParts);
            RENDER_THREAD_MODELS.put(key, entry);
        } else {
            entry.resetParts();
        }
        pendingBakedModel = entry;
        return entry.root;
    }

    /**
     * Step 2 of a zero-allocation {@code EntityModelSet.bakeLayer} + {@code new Model(root)} redirect pair.
     */
    public static <M extends Model> M consumeModel(
            ModelPart root,
            Class<M> modelType,
            Function<ModelPart, M> fallbackFactory) {
        if (ENABLED && RenderSystem.isOnRenderThread()) {
            CachedEntry<?> stashed = pendingBakedModel;
            pendingBakedModel = null;
            if (stashed != null && stashed.root == root && modelType.isInstance(stashed.model)) {
                return modelType.cast(stashed.model);
            }
        }
        return fallbackFactory.apply(root);
    }

    public static void resetDarkArmorState(DarkArmorModel model, EquipmentSlot slot) {
        if (model == null) {
            return;
        }
        model.cape.visible = (slot == EquipmentSlot.CHEST);
        if (DARK_ARMOR_VILLAGER_SETTER != null) {
            try {
                DARK_ARMOR_VILLAGER_SETTER.invokeExact(model, false);
            } catch (Throwable ignored) {
            }
        }
    }

    public static boolean isComputingPlushieTexture() {
        return computingPlushieTexture;
    }

    public static ResourceLocation getPlushieTextureCached(
            BlockState blockState, Function<BlockState, ResourceLocation> original) {
        if (blockState == null) {
            return DEFAULT_PLUSHIE_TEXTURE;
        }
        ResourceLocation cached = PLUSHIE_STATE_TEXTURES.get(blockState);
        if (cached != null) {
            return cached;
        }
        if (!RenderSystem.isOnRenderThread()) {
            return original.apply(blockState);
        }
        computingPlushieTexture = true;
        try {
            ResourceLocation computed = original.apply(blockState);
            if (computed != null && PLUSHIE_STATE_TEXTURES.size() < 256) {
                PLUSHIE_STATE_TEXTURES.put(blockState, computed);
            }
            return computed != null ? computed : DEFAULT_PLUSHIE_TEXTURE;
        } finally {
            computingPlushieTexture = false;
        }
    }

    public static ResourceLocation getCurioTexture(String textureName) {
        if (textureName == null) {
            return Goety.location(CuriosRenderer.folderPath + "null");
        }
        String folder = CuriosRenderer.folderPath;
        if (DEFAULT_CURIOS_FOLDER.equals(folder)) {
            ResourceLocation cached = CURIOS_TEXTURES.get(textureName);
            if (cached != null) {
                return cached;
            }
            ResourceLocation created = Goety.location(DEFAULT_CURIOS_FOLDER + textureName);
            CURIOS_TEXTURES.put(textureName, created);
            return created;
        }
        return Goety.location(folder + textureName);
    }

    public static ResourceLocation parseArmorResource(String locationString) {
        ResourceLocation cached = ARMOR_TEXTURES.get(locationString);
        if (cached != null) {
            return cached;
        }
        ResourceLocation created = ResourceLocation.parse(locationString);
        if (ARMOR_TEXTURES.size() < 512) {
            ARMOR_TEXTURES.put(locationString, created);
        }
        return created;
    }

    public static ResourceLocation resolveGoetyGuiLocation(String path) {
        if ("textures/gui/soul_energy.png".equals(path)) {
            return SOUL_ENERGY_TEXTURE;
        }
        if ("textures/gui/soul_energy_bar.png".equals(path)) {
            return SOUL_ENERGY_BAR_TEXTURE;
        }
        return Goety.location(path);
    }

    public static CryptChestBlockEntity getCryptChestDummy(Block block) {
        if (!ENABLED || !RenderSystem.isOnRenderThread()) {
            return new CryptChestBlockEntity(
                    BlockPos.ZERO, block.defaultBlockState().setValue(CryptChestBlock.LOCKED, Boolean.FALSE));
        }
        return CRYPT_CHEST_BES.computeIfAbsent(block, b -> new CryptChestBlockEntity(
                BlockPos.ZERO, b.defaultBlockState().setValue(CryptChestBlock.LOCKED, Boolean.FALSE)));
    }

    public static LoftyChestBlockEntity getLoftyChestDummy(Block block) {
        if (!ENABLED || !RenderSystem.isOnRenderThread()) {
            return new LoftyChestBlockEntity(BlockPos.ZERO, block.defaultBlockState());
        }
        return LOFTY_CHEST_BES.computeIfAbsent(
                block, b -> new LoftyChestBlockEntity(BlockPos.ZERO, b.defaultBlockState()));
    }

    public static BlackCrystalBlockEntity getBlackCrystalDummy(Block block) {
        if (!ENABLED || !RenderSystem.isOnRenderThread()) {
            return new BlackCrystalBlockEntity(BlockPos.ZERO, block.defaultBlockState());
        }
        return BLACK_CRYSTAL_BES.computeIfAbsent(
                block, b -> new BlackCrystalBlockEntity(BlockPos.ZERO, b.defaultBlockState()));
    }
}
