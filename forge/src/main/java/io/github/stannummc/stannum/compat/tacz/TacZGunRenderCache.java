package io.github.stannummc.stannum.compat.tacz;

import com.mojang.blaze3d.audio.SoundBuffer;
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
import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.model.bedrock.BedrockCubeBox;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import com.tacz.guns.client.resource.ClientAssetsManager;
import com.tacz.guns.client.resource.GunDisplayInstance;
import com.tacz.guns.client.resource.index.ClientAmmoIndex;
import com.tacz.guns.client.resource.index.ClientAttachmentIndex;
import com.tacz.guns.client.resource.index.ClientAttachmentSkinIndex;
import com.tacz.guns.client.resource.index.ClientGunIndex;
import com.tacz.guns.client.resource.pojo.display.gun.MuzzleFlash;
import io.github.stannummc.stannum.config.PerformanceSettings;
import io.github.stannummc.stannum.mixin.tacz.TacZDisplayAccess;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.apache.commons.lang3.tuple.Pair;
import org.joml.Quaternionf;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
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
    private static final int MAX_WARMED_SOUNDS = 64;
    private static final int MAX_WARMED_DISPLAYS = 128;
    private static final int MAX_SOUNDS_PER_MAP = 8;
    private static final int PREWARM_INTERVAL_TICKS = 15;
    private static final int TAG_STRING = 8;

    // Optional version-tolerant handles across TacZ 1.1.7, 1.1.8, and 1.2.0+.
    private static final MethodHandle LEGACY_SOUND_BUFFERS =
            findVirtual(ClientAssetsManager.class, "getSoundBuffers",
                    MethodType.methodType(SoundBuffer.class, ResourceLocation.class));
    private static final MethodHandle DISPLAY_WARM_MODEL =
            findVirtual(GunDisplayInstance.class, "warmUpModel", MethodType.methodType(void.class));
    private static final MethodHandle DISPLAY_WARM_LOD =
            findVirtual(GunDisplayInstance.class, "warmUpLod", MethodType.methodType(void.class));
    private static final MethodHandle DISPLAY_WARM_RUNTIME =
            findVirtual(GunDisplayInstance.class, "warmUpRuntime", MethodType.methodType(void.class));
    private static final MethodHandle ATTACHMENT_WARM_UP =
            findVirtual(ClientAttachmentIndex.class, "warmUp", MethodType.methodType(void.class));
    private static final MethodHandle ATTACHMENT_IS_SHOW_MOUNT =
            findVirtual(ClientAttachmentIndex.class, "isShowMount", MethodType.methodType(boolean.class));
    private static final MethodHandle GUN_MODEL_SET_RENDER_MOUNT = findRenderMountSetter();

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
    private static final Set<ResourceLocation> WARMED_SOUNDS = new HashSet<>(MAX_WARMED_SOUNDS);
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

    private static MethodHandle findVirtual(Class<?> owner, String name, MethodType type) {
        try {
            return MethodHandles.publicLookup().findVirtual(owner, name, type);
        } catch (Throwable absent) {
            return null;
        }
    }

    private static MethodHandle findRenderMountSetter() {
        try {
            var field = BedrockGunModel.class.getDeclaredField("renderMount");
            if (field.getType() != boolean.class) {
                return null;
            }
            field.setAccessible(true);
            return MethodHandles.lookup().unreflectSetter(field);
        } catch (Throwable absent) {
            return null;
        }
    }

    public static boolean isShowMount(ClientAttachmentIndex index) {
        if (ATTACHMENT_IS_SHOW_MOUNT == null || index == null) {
            return false;
        }
        try {
            return (boolean) ATTACHMENT_IS_SHOW_MOUNT.invokeExact(index);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void setRenderMount(BedrockGunModel model, boolean renderMount) {
        if (GUN_MODEL_SET_RENDER_MOUNT == null || model == null) {
            return;
        }
        try {
            GUN_MODEL_SET_RENDER_MOUNT.invokeExact(model, renderMount);
        } catch (Throwable ignored) {
        }
    }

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
        return !SKIP_IDLE_STENCIL_ENABLED || stencilActive || TacZDirectVertices.isAcceleratedPipelineActive(null);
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

    public static ResourceLocation getGunId(ItemStack gun) {
        if (!ID_CACHE_ENABLED) {
            CompoundTag nbt = gun.m_41784_();
            if (nbt.m_128425_(GunItemDataAccessor.GUN_ID_TAG, TAG_STRING)) {
                ResourceLocation parsed = ResourceLocation.m_135820_(nbt.m_128461_(GunItemDataAccessor.GUN_ID_TAG));
                return parsed != null ? parsed : DefaultAssets.EMPTY_GUN_ID;
            }
            return DefaultAssets.EMPTY_GUN_ID;
        }
        CompoundTag nbt = gun.m_41783_();
        if (nbt == null) {
            return DefaultAssets.EMPTY_GUN_ID;
        }
        Tag raw = nbt.m_128423_(GunItemDataAccessor.GUN_ID_TAG);
        if (raw instanceof StringTag str) {
            return parseCached(str.m_7916_(), DefaultAssets.EMPTY_GUN_ID);
        }
        return DefaultAssets.EMPTY_GUN_ID;
    }

    public static ResourceLocation getGunDisplayId(ItemStack gun) {
        if (!ID_CACHE_ENABLED) {
            CompoundTag nbt = gun.m_41784_();
            if (nbt.m_128425_(GunItemDataAccessor.GUN_DISPLAY_ID_TAG, TAG_STRING)) {
                ResourceLocation parsed = ResourceLocation.m_135820_(nbt.m_128461_(GunItemDataAccessor.GUN_DISPLAY_ID_TAG));
                return parsed != null ? parsed : DefaultAssets.DEFAULT_GUN_DISPLAY_ID;
            }
            return DefaultAssets.DEFAULT_GUN_DISPLAY_ID;
        }
        CompoundTag nbt = gun.m_41783_();
        if (nbt == null) {
            return DefaultAssets.DEFAULT_GUN_DISPLAY_ID;
        }
        Tag raw = nbt.m_128423_(GunItemDataAccessor.GUN_DISPLAY_ID_TAG);
        if (raw instanceof StringTag str) {
            return parseCached(str.m_7916_(), DefaultAssets.DEFAULT_GUN_DISPLAY_ID);
        }
        return DefaultAssets.DEFAULT_GUN_DISPLAY_ID;
    }

    public static ResourceLocation getAttachmentIdFromTag(CompoundTag nbt) {
        if (nbt == null) {
            return DefaultAssets.EMPTY_ATTACHMENT_ID;
        }
        if (!ID_CACHE_ENABLED) {
            return AttachmentItemDataAccessor.getAttachmentIdFromTag(nbt);
        }
        Tag raw = nbt.m_128423_(AttachmentItemDataAccessor.ATTACHMENT_ID_TAG);
        if (raw instanceof StringTag str) {
            return parseCached(str.m_7916_(), DefaultAssets.EMPTY_ATTACHMENT_ID);
        }
        return DefaultAssets.EMPTY_ATTACHMENT_ID;
    }

    public static ResourceLocation getAttachmentId(ItemStack attachmentStack) {
        if (!ID_CACHE_ENABLED) {
            return AttachmentItemDataAccessor.getAttachmentIdFromTag(attachmentStack.m_41784_());
        }
        return getAttachmentIdFromTag(attachmentStack.m_41783_());
    }

    public static ResourceLocation getAttachmentSkinId(ItemStack attachmentStack) {
        if (!ID_CACHE_ENABLED) {
            CompoundTag nbt = attachmentStack.m_41784_();
            if (nbt.m_128425_(AttachmentItemDataAccessor.SKIN_ID_TAG, TAG_STRING)) {
                return ResourceLocation.m_135820_(nbt.m_128461_(AttachmentItemDataAccessor.SKIN_ID_TAG));
            }
            return null;
        }
        CompoundTag nbt = attachmentStack.m_41783_();
        if (nbt == null) {
            return null;
        }
        Tag raw = nbt.m_128423_(AttachmentItemDataAccessor.SKIN_ID_TAG);
        if (raw instanceof StringTag str) {
            return parseCached(str.m_7916_(), null);
        }
        return null;
    }

    private static void clearWarmTracking() {
        WARMED_TEXTURES.clear();
        WARMED_SOUNDS.clear();
        WARMED_LAZY_ASSETS.clear();
        reloadEpoch++;
    }

    public static void tickPrewarm() {
        if (!HOTBAR_PREWARM_ENABLED || !RenderSystem.isOnRenderThread()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc == null) {
            return;
        }
        if (mc.m_91265_() != null) {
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
        if (mc.f_91073_ == null || mc.f_91074_ == null) {
            if (lastLevelIdentity != 0) {
                lastLevelIdentity = 0;
                clearWarmTracking();
            }
            return;
        }
        int levelIdentity = System.identityHashCode(mc.f_91073_);
        if (levelIdentity != lastLevelIdentity) {
            lastLevelIdentity = levelIdentity;
            clearWarmTracking();
            prewarmTickCounter = 0;
        }
        if (mc.f_91080_ != null) {
            return;
        }
        if (++prewarmTickCounter < PREWARM_INTERVAL_TICKS) {
            return;
        }
        prewarmTickCounter = 0;

        Inventory inventory = mc.f_91074_.m_150109_();
        TextureManager textureManager = mc.m_91097_();
        if (inventory == null || textureManager == null) {
            return;
        }

        if (!renderPipelineWarmed) {
            renderPipelineWarmed = true;
            warmRenderPipelineOnce();
        }

        var server = mc.m_91092_();
        boolean serverCalm = server == null || server.m_129903_() < 30.0f;
        boolean warmAudio = serverCalm && PerformanceSettings.active().audioCacheMiB() >= 12;

        // Priority 1: main-hand, offhand, and hotbar (slots 0..8); Priority 2: remaining inventory slots.
        if (tryWarmItemStack(textureManager, mc.f_91074_.m_21205_(), serverCalm, warmAudio)
                || tryWarmItemStack(textureManager, mc.f_91074_.m_21206_(), serverCalm, warmAudio)) {
            return;
        }
        int totalSlots = inventory.m_6643_();
        int hotbarEnd = Math.min(9, totalSlots);
        for (int slot = 0; slot < hotbarEnd; slot++) {
            if (tryWarmItemStack(textureManager, inventory.m_8020_(slot), serverCalm, warmAudio)) {
                return;
            }
        }
        for (int slot = hotbarEnd; slot < totalSlots; slot++) {
            if (tryWarmItemStack(textureManager, inventory.m_8020_(slot), serverCalm, warmAudio)) {
                return;
            }
        }
    }

    private static boolean tryWarmItemStack(TextureManager textureManager, ItemStack stack,
                                            boolean serverCalm, boolean warmAudio) {
        if (stack == null || stack.m_41619_()) {
            return false;
        }
        var item = stack.m_41720_();
        if (item instanceof IGun iGun) {
            return tryWarmGun(textureManager, stack, iGun, serverCalm, warmAudio);
        }
        if (item instanceof IAttachment iAttachment) {
            ResourceLocation attachmentId = iAttachment.getAttachmentId(stack);
            ResourceLocation skinId = iAttachment.getSkinId(stack);
            return tryWarmAttachmentById(textureManager, attachmentId, skinId, serverCalm, warmAudio);
        }
        return false;
    }

    private static boolean tryWarmGun(TextureManager textureManager, ItemStack stack, IGun iGun,
                                      boolean serverCalm, boolean warmAudio) {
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
                if (attTag != null && attTag.m_128425_(AttachmentItemDataAccessor.SKIN_ID_TAG, TAG_STRING)) {
                    skinId = parseCached(attTag.m_128461_(AttachmentItemDataAccessor.SKIN_ID_TAG), null);
                }
            } else {
                attachmentId = iGun.getBuiltInAttachmentId(stack, type);
            }
            if (!DefaultAssets.isEmptyAttachmentId(attachmentId)
                    && tryWarmAttachmentById(textureManager, attachmentId, skinId, serverCalm, warmAudio)) {
                return true;
            }
        }

        if (warmAudio && LEGACY_SOUND_BUFFERS != null && (Object) display instanceof TacZDisplayAccess access) {
            if (tryWarmSoundMap(access.stannum$sounds())) {
                return true;
            }
        }
        return false;
    }

    private static boolean tryWarmDisplayLazyAssets(GunDisplayInstance display) {
        if (DISPLAY_WARM_MODEL == null && DISPLAY_WARM_LOD == null && DISPLAY_WARM_RUNTIME == null) {
            return false;
        }
        if (WARMED_LAZY_ASSETS.contains(display)) {
            return false;
        }
        if (WARMED_LAZY_ASSETS.size() >= MAX_WARMED_DISPLAYS) {
            WARMED_LAZY_ASSETS.clear();
        }
        WARMED_LAZY_ASSETS.add(display);
        try {
            if (DISPLAY_WARM_MODEL != null) {
                DISPLAY_WARM_MODEL.invokeExact(display);
            }
            if (DISPLAY_WARM_LOD != null) {
                DISPLAY_WARM_LOD.invokeExact(display);
            }
            if (DISPLAY_WARM_RUNTIME != null) {
                DISPLAY_WARM_RUNTIME.invokeExact(display);
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean tryWarmAttachmentById(TextureManager textureManager,
                                                 ResourceLocation attachmentId,
                                                 ResourceLocation skinId,
                                                 boolean serverCalm,
                                                 boolean warmAudio) {
        if (attachmentId == null || DefaultAssets.isEmptyAttachmentId(attachmentId)) {
            return false;
        }
        ClientAttachmentIndex attachmentIndex = TimelessAPI.getClientAttachmentIndex(attachmentId).orElse(null);
        if (attachmentIndex == null) {
            return false;
        }
        if (serverCalm && ATTACHMENT_WARM_UP != null && !WARMED_LAZY_ASSETS.contains(attachmentIndex)) {
            if (WARMED_LAZY_ASSETS.size() >= MAX_WARMED_DISPLAYS) {
                WARMED_LAZY_ASSETS.clear();
            }
            WARMED_LAZY_ASSETS.add(attachmentIndex);
            try {
                ATTACHMENT_WARM_UP.invokeExact(attachmentIndex);
                return true;
            } catch (Throwable ignored) {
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
        return warmAudio && LEGACY_SOUND_BUFFERS != null && tryWarmSoundMap(attachmentIndex.getSounds());
    }

    private static boolean tryWarmSoundMap(Map<String, ?> sounds) {
        if (LEGACY_SOUND_BUFFERS == null || sounds == null || sounds.isEmpty()) {
            return false;
        }
        int checked = 0;
        for (Object value : sounds.values()) {
            if (!(value instanceof ResourceLocation soundId)) {
                continue;
            }
            if (++checked > MAX_SOUNDS_PER_MAP) {
                break;
            }
            if (WARMED_SOUNDS.contains(soundId)) {
                continue;
            }
            if (WARMED_SOUNDS.size() >= MAX_WARMED_SOUNDS) {
                return false;
            }
            WARMED_SOUNDS.add(soundId);
            Util.m_183991_().execute(() -> {
                try {
                    SoundBuffer ignored = (SoundBuffer) LEGACY_SOUND_BUFFERS.invokeExact(
                            ClientAssetsManager.INSTANCE, soundId);
                } catch (Throwable ignored) {
                }
            });
            return true;
        }
        return false;
    }

    private static boolean tryWarmTexture(TextureManager textureManager, ResourceLocation texture) {
        if (texture == null || MissingTextureAtlasSprite.m_118071_().equals(texture)) {
            return false;
        }
        if (WARMED_TEXTURES.contains(texture) && textureManager.m_174786_(texture, null) != null) {
            return false;
        }
        boolean wasCold = textureManager.m_174786_(texture, null) == null;
        if (wasCold) {
            textureManager.m_118506_(texture);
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
            BufferBuilder buffer = new BufferBuilder(256);
            buffer.m_166779_(VertexFormat.Mode.QUADS, DefaultVertexFormat.f_85812_);
            try {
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
            } finally {
                var rendered = buffer.m_231175_();
                rendered.m_231200_();
                TacZLeafPoseReuse.finishDraw();
            }
        } catch (Throwable ignored) {
        }
    }
}
