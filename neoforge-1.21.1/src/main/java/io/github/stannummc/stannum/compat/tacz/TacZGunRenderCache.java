package io.github.stannummc.stannum.compat.tacz;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.api.item.nbt.AttachmentItemDataAccessor;
import com.tacz.guns.api.item.nbt.GunItemDataAccessor;
import com.tacz.guns.client.animation.statemachine.GunAnimationStateContext;
import com.tacz.guns.client.model.bedrock.BedrockCubeBox;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import com.tacz.guns.client.resource.GunDisplayInstance;
import com.tacz.guns.client.resource.index.ClientAmmoIndex;
import com.tacz.guns.client.resource.index.ClientAttachmentIndex;
import com.tacz.guns.client.resource.index.ClientAttachmentSkinIndex;
import com.tacz.guns.client.resource.index.ClientGunIndex;
import com.tacz.guns.client.resource.pojo.display.gun.MuzzleFlash;
import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.mixin.tacz.TacZDisplayAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.apache.commons.lang3.tuple.Pair;
import org.joml.Quaternionf;

import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Set;

public final class TacZGunRenderCache {
    public static final boolean ID_CACHE_ENABLED = TacZResourceIdCache.ENABLED;
    public static final boolean ATTACHMENT_CACHE_ENABLED =
            Boolean.parseBoolean(System.getProperty("stannum.taczAttachmentCache", "true"));
    public static final boolean SKIP_IDLE_STENCIL_ENABLED =
            Boolean.parseBoolean(System.getProperty("stannum.taczSkipIdleStencil", "true"));
    public static final boolean HOTBAR_PREWARM_ENABLED =
            Boolean.parseBoolean(System.getProperty("stannum.taczHotbarPrewarm", "true"));

    private static final int MAX_WARMED_TEXTURES = 128;
    private static final int MAX_WARMED_DISPLAYS = 128;
    private static final int PREWARM_INTERVAL_TICKS = 15;
    private static final int TAG_STRING = 8;

    public static final AttachmentType[] RENDER_ATTACHMENT_TYPES = {
            AttachmentType.SCOPE,
            AttachmentType.MUZZLE,
            AttachmentType.STOCK,
            AttachmentType.GRIP,
            AttachmentType.LASER,
            AttachmentType.EXTENDED_MAG
    };
    public static final AttachmentType[] EMPTY_ATTACHMENT_TYPES = new AttachmentType[0];
    public static final String[] RENDER_ATTACHMENT_KEYS;
    private static final String[] ATTACHMENT_KEYS_BY_ORDINAL;

    private static volatile int reloadEpoch = 1;
    private static boolean stencilActive;
    private static int gunRenderDepth;

    private static final Set<ResourceLocation> WARMED_TEXTURES = new HashSet<>(MAX_WARMED_TEXTURES);
    private static final Set<Object> WARMED_LAZY_ASSETS =
            Collections.newSetFromMap(new IdentityHashMap<>(MAX_WARMED_DISPLAYS));
    private static int prewarmTickCounter;
    private static int lastLevelIdentity;
    private static boolean wasReloading;
    private static boolean renderPipelineWarmed;

    static {
        AttachmentType[] allTypes = AttachmentType.values();
        String[] byOrdinal = new String[allTypes.length];
        for (int i = 0; i < allTypes.length; i++) {
            byOrdinal[i] = GunItemDataAccessor.GUN_ATTACHMENT_BASE + allTypes[i].name();
        }
        ATTACHMENT_KEYS_BY_ORDINAL = byOrdinal;

        String[] renderKeys = new String[RENDER_ATTACHMENT_TYPES.length];
        for (int i = 0; i < RENDER_ATTACHMENT_TYPES.length; i++) {
            renderKeys[i] = byOrdinal[RENDER_ATTACHMENT_TYPES[i].ordinal()];
        }
        RENDER_ATTACHMENT_KEYS = renderKeys;
    }

    private TacZGunRenderCache() {}

    public static int epoch() {
        return reloadEpoch;
    }

    public static void beginGunRender() {
        if (!RenderSystem.isOnRenderThread()) {
            return;
        }
        if (gunRenderDepth++ == 0) {
            stencilActive = false;
        }
    }

    public static boolean endGunRender() {
        if (!RenderSystem.isOnRenderThread()) {
            return false;
        }
        if (--gunRenderDepth <= 0) {
            gunRenderDepth = 0;
            stencilActive = false;
            return true;
        }
        return false;
    }

    public static void resetStencilActive() {
        gunRenderDepth = 0;
        stencilActive = false;
    }

    public static void markStencilActive() {
        stencilActive = true;
    }

    public static boolean isStencilActive() {
        return stencilActive;
    }

    public static boolean shouldCleanupStencil() {
        return !SKIP_IDLE_STENCIL_ENABLED || stencilActive || com.tacz.guns.compat.ar.ARCompat.shouldAccelerate();
    }

    public static boolean consumeStencilActive() {
        boolean active = shouldCleanupStencil();
        if (gunRenderDepth <= 1) {
            stencilActive = false;
        }
        return active;
    }

    public static String attachmentKey(AttachmentType type) {
        return ATTACHMENT_KEYS_BY_ORDINAL[type.ordinal()];
    }

    public static ResourceLocation parseCached(String raw, ResourceLocation fallback) {
        return TacZResourceIdCache.parse(raw, fallback);
    }

    public static CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).getUnsafe();
    }

    private static ResourceLocation readId(CompoundTag data, String key, ResourceLocation fallback) {
        if (data != null && data.get(key) instanceof StringTag id) {
            return parseCached(id.getAsString(), fallback);
        }
        return fallback;
    }

    public static ResourceLocation getGunId(ItemStack gun) {
        return readId(data(gun), GunItemDataAccessor.GUN_ID_TAG, DefaultAssets.EMPTY_GUN_ID);
    }

    public static ResourceLocation getGunDisplayId(ItemStack gun) {
        return readId(data(gun), GunItemDataAccessor.GUN_DISPLAY_ID_TAG, DefaultAssets.DEFAULT_GUN_DISPLAY_ID);
    }

    public static ResourceLocation getAttachmentIdFromTag(CompoundTag tag) {
        return readId(tag, AttachmentItemDataAccessor.ATTACHMENT_ID_TAG, DefaultAssets.EMPTY_ATTACHMENT_ID);
    }

    public static ResourceLocation getAttachmentId(ItemStack stack) {
        return getAttachmentIdFromTag(data(stack));
    }

    public static ResourceLocation getAttachmentSkinId(ItemStack stack) {
        return readId(data(stack), AttachmentItemDataAccessor.SKIN_ID_TAG, null);
    }

    public static void clearWarmTracking() {
        WARMED_TEXTURES.clear();
        TacZSoundPreload.reset();
        WARMED_LAZY_ASSETS.clear();
        reloadEpoch++;
    }

    public static void tickPrewarm() {
        if (!HOTBAR_PREWARM_ENABLED || !RenderSystem.isOnRenderThread()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        if (mc.getOverlay() != null) {
            if (!wasReloading) {
                wasReloading = true;
                clearWarmTracking();
            }
            return;
        }
        if (wasReloading) {
            wasReloading = false;
            clearWarmTracking();
        }
        if (mc.level == null || mc.player == null) {
            if (lastLevelIdentity != 0) {
                lastLevelIdentity = 0;
                clearWarmTracking();
            }
            return;
        }
        int levelIdentity = System.identityHashCode(mc.level);
        if (levelIdentity != lastLevelIdentity) {
            lastLevelIdentity = levelIdentity;
            clearWarmTracking();
            prewarmTickCounter = 0;
        }
        if (mc.screen != null) {
            return;
        }
        if (++prewarmTickCounter < PREWARM_INTERVAL_TICKS) {
            return;
        }
        prewarmTickCounter = 0;

        Inventory inventory = mc.player.getInventory();
        TextureManager textureManager = mc.getTextureManager();
        if (inventory == null || textureManager == null) {
            return;
        }

        if (!renderPipelineWarmed) {
            renderPipelineWarmed = true;
            warmRenderPipelineOnce();
        }

        var server = mc.getSingleplayerServer();
        boolean serverCalm = server == null || server.getAverageTickTimeNanos() / 1_000_000.0 < 30.0f;

        // Priority 1: main-hand, offhand, and hotbar (slots 0..8); Priority 2: remaining inventory slots.
        if (tryWarmItemStack(textureManager, mc.player.getMainHandItem(), serverCalm)
                || tryWarmItemStack(textureManager, mc.player.getOffhandItem(), serverCalm)) {
            return;
        }
        int totalSlots = inventory.getContainerSize();
        int hotbarEnd = Math.min(9, totalSlots);
        for (int slot = 0; slot < hotbarEnd; slot++) {
            if (tryWarmItemStack(textureManager, inventory.getItem(slot), serverCalm)) {
                return;
            }
        }
        for (int slot = hotbarEnd; slot < totalSlots; slot++) {
            if (tryWarmItemStack(textureManager, inventory.getItem(slot), serverCalm)) {
                return;
            }
        }
    }

    private static boolean tryWarmItemStack(TextureManager textureManager, ItemStack stack,
                                            boolean serverCalm) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        var item = stack.getItem();
        if (item instanceof IGun iGun) {
            return tryWarmGun(textureManager, stack, iGun, serverCalm);
        }
        if (item instanceof IAttachment iAttachment) {
            ResourceLocation attachmentId = iAttachment.getAttachmentId(stack);
            ResourceLocation skinId = iAttachment.getSkinId(stack);
            return tryWarmAttachmentById(textureManager, attachmentId, skinId, serverCalm);
        }
        return false;
    }

    private static boolean tryWarmGun(TextureManager textureManager, ItemStack stack, IGun iGun,
                                      boolean serverCalm) {
        GunDisplayInstance display = TimelessAPI.getGunDisplay(stack).orElse(null);
        if (display == null) {
            return false;
        }
        if (serverCalm && tryWarmDisplayLazyAssets(display)) {
            return true;
        }
        if (tryWarmTexture(textureManager, display.getModelTexture())
                || tryWarmTexture(textureManager, display.getSlotTexture())
                || tryWarmTexture(textureManager, display.getHUDTexture())
                || tryWarmTexture(textureManager, display.getHudEmptyTexture())) {
            return true;
        }
        Pair<?, ResourceLocation> lod = display.getLodModel();
        if (lod != null && tryWarmTexture(textureManager, lod.getRight())) {
            return true;
        }
        MuzzleFlash muzzleFlash = display.getMuzzleFlash();
        if (muzzleFlash != null && tryWarmTexture(textureManager, muzzleFlash.getTexture())) {
            return true;
        }

        ClientGunIndex gunIndex = TimelessAPI.getClientGunIndex(iGun.getGunId(stack)).orElse(null);
        if (gunIndex != null && gunIndex.getGunData() != null) {
            ClientAmmoIndex ammoIndex = TimelessAPI.getClientAmmoIndex(gunIndex.getGunData().getAmmoId()).orElse(null);
            if (ammoIndex != null
                    && (tryWarmTexture(textureManager, ammoIndex.getModelTextureLocation())
                    || tryWarmTexture(textureManager, ammoIndex.getShellTextureLocation())
                    || tryWarmTexture(textureManager, ammoIndex.getAmmoEntityTextureLocation())
                    || tryWarmTexture(textureManager, ammoIndex.getSlotTextureLocation()))) {
                return true;
            }
        }

        for (int i = 0; i < RENDER_ATTACHMENT_TYPES.length; i++) {
            AttachmentType type = RENDER_ATTACHMENT_TYPES[i];
            ResourceLocation attachmentId = iGun.getAttachmentId(stack, type);
            ResourceLocation skinId = null;
            if (!DefaultAssets.isEmptyAttachmentId(attachmentId)) {
                CompoundTag attTag = iGun.getAttachmentTag(stack, type);
                if (attTag != null && attTag.contains(AttachmentItemDataAccessor.SKIN_ID_TAG, TAG_STRING)) {
                    skinId = parseCached(attTag.getString(AttachmentItemDataAccessor.SKIN_ID_TAG), null);
                }
            } else {
                attachmentId = iGun.getBuiltInAttachmentId(stack, type);
            }
            if (!DefaultAssets.isEmptyAttachmentId(attachmentId)
                    && tryWarmAttachmentById(textureManager, attachmentId, skinId, serverCalm)) {
                return true;
            }
        }

        return serverCalm && (Object) display instanceof TacZDisplayAccess access
                && TacZSoundPreload.warm(access.stannum$sounds());
    }

    private static boolean tryWarmDisplayLazyAssets(GunDisplayInstance display) {
        if (WARMED_LAZY_ASSETS.contains(display)) {
            return false;
        }
        if (WARMED_LAZY_ASSETS.size() >= MAX_WARMED_DISPLAYS) {
            WARMED_LAZY_ASSETS.clear();
        }
        WARMED_LAZY_ASSETS.add(display);
        try {
            display.warmUpModel();
            display.warmUpLod();
            display.warmUpRuntime();
            return true;
        } catch (RuntimeException | LinkageError failure) {
            OptimizationWarnings.fallback("TaCZ", "display warmup", failure);
            return false;
        }
    }

    private static boolean tryWarmAttachmentById(TextureManager textureManager,
                                                 ResourceLocation attachmentId,
                                                 ResourceLocation skinId,
                                                 boolean serverCalm) {
        if (attachmentId == null || DefaultAssets.isEmptyAttachmentId(attachmentId)) {
            return false;
        }
        ClientAttachmentIndex attachmentIndex = TimelessAPI.getClientAttachmentIndex(attachmentId).orElse(null);
        if (attachmentIndex == null) {
            return false;
        }
        if (serverCalm && !WARMED_LAZY_ASSETS.contains(attachmentIndex)) {
            if (WARMED_LAZY_ASSETS.size() >= MAX_WARMED_DISPLAYS) {
                WARMED_LAZY_ASSETS.clear();
            }
            WARMED_LAZY_ASSETS.add(attachmentIndex);
            try {
                attachmentIndex.warmUp();
                return true;
            } catch (RuntimeException | LinkageError failure) {
                OptimizationWarnings.fallback("TaCZ", "attachment warmup", failure);
            }
        }
        if (tryWarmTexture(textureManager, attachmentIndex.getModelTexture())
                || tryWarmTexture(textureManager, attachmentIndex.getSlotTexture())) {
            return true;
        }
        Pair<?, ResourceLocation> lod = attachmentIndex.getLodModel();
        if (lod != null && tryWarmTexture(textureManager, lod.getRight())) {
            return true;
        }
        if (skinId != null) {
            ClientAttachmentSkinIndex skinIndex = attachmentIndex.getSkinIndex(skinId);
            if (skinIndex != null && tryWarmTexture(textureManager, skinIndex.getTexture())) {
                return true;
            }
        }
        return serverCalm && TacZSoundPreload.warm(attachmentIndex.getSounds());
    }

    private static boolean tryWarmTexture(TextureManager textureManager, ResourceLocation texture) {
        if (texture == null || MissingTextureAtlasSprite.getLocation().equals(texture)) {
            return false;
        }
        if (WARMED_TEXTURES.contains(texture) && textureManager.getTexture(texture, null) != null) {
            return false;
        }
        boolean wasCold = textureManager.getTexture(texture, null) == null;
        if (wasCold) {
            textureManager.getTexture(texture);
        }
        if (WARMED_TEXTURES.size() >= MAX_WARMED_TEXTURES) {
            WARMED_TEXTURES.clear();
        }
        WARMED_TEXTURES.add(texture);
        return wasCold;
    }

    private static void warmRenderPipelineOnce() {
        try {
            new GunAnimationStateContext();
            BedrockPart root = new BedrockPart("warmup_root");
            BedrockPart child = new BedrockPart("warmup_child");
            child.cubes.add(new BedrockCubeBox(0, 0, 0, 0, 0, 1, 1, 1, 0, false, 16, 16));
            root.cubes.add(new BedrockCubeBox(0, 0, 0, 0, 0, 1, 1, 1, 0, true, 16, 16));
            root.children.add(child);
            PoseStack poses = new PoseStack();
            try (var storage = new com.mojang.blaze3d.vertex.ByteBufferBuilder(128 * 1024)) {
                BufferBuilder buffer = new BufferBuilder(storage, VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
                for (int i = 0; i < 64; i++) {
                    boolean active = (i & 1) == 0;
                    root.offsetX = active ? 0.05f : 0.0f;
                    root.setPos(active ? 1.0f : 0.0f, 0.0f, 0.0f);
                    root.xRot = active ? 0.05f : 0.0f;
                    root.yRot = active ? -0.05f : 0.0f;
                    root.zRot = active ? 0.03f : 0.0f;
                    root.additionalQuaternion = active
                            ? new Quaternionf().rotationXYZ(0.02f, 0.01f, -0.01f)
                            : new Quaternionf();
                    root.xScale = active ? 0.99f : 1.0f;
                    root.yScale = active ? -0.99f : 1.0f;
                    root.render(poses, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, buffer,
                            0x00f000f0, 0x000a0000, 1.0f, 1.0f, 1.0f, 1.0f);
                }
                var rendered = buffer.build();
                if (rendered != null) rendered.close();
            } finally {
                TacZLeafPoseReuse.finishDraw();
            }
        } catch (RuntimeException | LinkageError failure) {
            OptimizationWarnings.fallback("TaCZ", "render warmup", failure);
        }
    }
}
