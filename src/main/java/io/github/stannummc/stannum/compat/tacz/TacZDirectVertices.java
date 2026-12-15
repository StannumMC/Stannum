package io.github.stannummc.stannum.compat.tacz;

import io.github.stannummc.stannum.compat.ShaderEntityBufferAccess;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tacz.guns.compat.ar.ARCompat;
import com.tacz.guns.compat.oculus.OculusCompat;
import com.tacz.guns.compat.optifine.OptifineCompat;
import me.jellysquid.mods.sodium.client.render.vertex.buffer.SodiumBufferBuilder;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.LoadingModList;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;

public final class TacZDirectVertices {
    private static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.taczDirectVertices", "true"));
    private static final boolean ACCELERATED_RENDERING_INSTALLED = detectAcceleratedRendering();
    private static final String UNSHADED_CONSUMER_CLASS =
            "com.tacz.guns.client.model.bedrock.UnshadedVertexConsumer";
    private static final String UNSHADED_CONSUMER_RESOURCE =
            "com/tacz/guns/client/model/bedrock/UnshadedVertexConsumer.class";

    private static Thread firstPersonThread;
    private static boolean forceDisabled;
    private static boolean arBridgeUnavailable;

    // 0 = unresolved, 1 = UnshadedVertexConsumer resolved, -1 = absent on own ClassLoader (TacZ < 1.2.0)
    private static volatile int unshadedState;
    private static Class<?> unshadedConsumerClass;
    private static MethodHandle unshadedDelegateGetter;

    private TacZDirectVertices() {}

    private static boolean detectAcceleratedRendering() {
        try {
            if (ARCompat.LOADED) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        try {
            ModList modList = ModList.get();
            if (modList != null && modList.isLoaded("acceleratedrendering")) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        try {
            LoadingModList loading = FMLLoader.getLoadingModList();
            if (loading != null && loading.getModFileById("acceleratedrendering") != null) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        ClassLoader cl = TacZDirectVertices.class.getClassLoader();
        return cl != null && cl.getResource(
                "com/github/argon4w/acceleratedrendering/AcceleratedRenderingModEntry.class") != null;
    }

    public static boolean isAcceleratedRenderingInstalled() {
        return ACCELERATED_RENDERING_INSTALLED || ARCompat.LOADED;
    }

    private static synchronized int initUnshadedHandle() {
        if (unshadedState != 0) {
            return unshadedState;
        }
        ClassLoader cl = TacZDirectVertices.class.getClassLoader();
        if (cl == null || cl.getResource(UNSHADED_CONSUMER_RESOURCE) == null) {
            unshadedState = -1;
            return -1;
        }
        try {
            Class<?> cls = Class.forName(UNSHADED_CONSUMER_CLASS, false, cl);
            MethodHandle getter = createDelegateGetter(cls);
            if (getter != null) {
                unshadedConsumerClass = cls;
                unshadedDelegateGetter = getter;
                unshadedState = 1;
                return 1;
            }
        } catch (Throwable ignored) {
        }
        unshadedState = -1;
        return -1;
    }

    private static synchronized MethodHandle bindUnshadedGetter(Class<?> cls) {
        if (unshadedState > 0 && unshadedConsumerClass == cls && unshadedDelegateGetter != null) {
            return unshadedDelegateGetter;
        }
        MethodHandle getter = createDelegateGetter(cls);
        if (getter != null) {
            unshadedConsumerClass = cls;
            unshadedDelegateGetter = getter;
            unshadedState = 1;
        }
        return getter;
    }

    private static MethodHandle createDelegateGetter(Class<?> cls) {
        MethodType targetType = MethodType.methodType(VertexConsumer.class, VertexConsumer.class);
        try {
            return MethodHandles.publicLookup()
                    .findVirtual(cls, "getDelegate", MethodType.methodType(VertexConsumer.class))
                    .asType(targetType);
        } catch (Throwable ignored) {
        }
        try {
            Field delegateField = cls.getDeclaredField("delegate");
            delegateField.setAccessible(true);
            return MethodHandles.lookup().unreflectGetter(delegateField).asType(targetType);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static VertexConsumer unwrapUnshaded(VertexConsumer consumer) {
        if (consumer == null) {
            return null;
        }
        int state = unshadedState;
        if (state == 0) {
            state = initUnshadedHandle();
        }
        Class<?> cls = consumer.getClass();
        if (state > 0) {
            Class<?> targetCls = unshadedConsumerClass;
            MethodHandle getter = unshadedDelegateGetter;
            if (cls != targetCls || getter == null) {
                return consumer;
            }
            return invokeUnshadedChain(consumer, targetCls, getter);
        }
        if (UNSHADED_CONSUMER_CLASS.equals(cls.getName())) {
            MethodHandle getter = bindUnshadedGetter(cls);
            if (getter != null) {
                return invokeUnshadedChain(consumer, cls, getter);
            }
        }
        return consumer;
    }

    private static VertexConsumer invokeUnshadedChain(VertexConsumer consumer,
                                                      Class<?> targetCls,
                                                      MethodHandle getter) {
        int guard = 0;
        while (consumer != null && consumer.getClass() == targetCls && guard++ < 4) {
            try {
                consumer = (VertexConsumer) getter.invokeExact(consumer);
            } catch (Throwable ignored) {
                break;
            }
        }
        return consumer;
    }

    public static boolean isAcceleratedPipelineActive(VertexConsumer consumer) {
        if (!ARCompat.LOADED || arBridgeUnavailable) {
            return false;
        }
        try {
            if (ARCompat.shouldAccelerate()) {
                return true;
            }
            VertexConsumer unwrapped = unwrapUnshaded(consumer);
            return unwrapped != null && ARCompat.isAccelerated(unwrapped);
        } catch (LinkageError broken) {
            arBridgeUnavailable = true;
            return false;
        }
    }

    public static boolean canUsePackedConsumer(VertexConsumer consumer) {
        if (consumer == null || isAcceleratedPipelineActive(consumer)) {
            return false;
        }
        if (!isAcceleratedRenderingInstalled()) {
            return true;
        }
        VertexConsumer unwrapped = unwrapUnshaded(consumer);
        if (unwrapped == null) {
            return false;
        }
        Class<?> cls = unwrapped.getClass();
        return cls == BufferBuilder.class || cls == SodiumBufferBuilder.class;
    }

    public static boolean canBegin() {
        return ENABLED && !forceDisabled && RenderSystem.isOnRenderThread() && !isAcceleratedRenderingInstalled()
                && !OculusCompat.isUsingRenderPack() && !OptifineCompat.isOptifineInstalled();
    }

    public static boolean canBeginShaderDirect() {
        if (!ENABLED || forceDisabled
                || !io.github.stannummc.stannum.compat.oculus.OculusCompat.isShaderEntityDirectAvailable()) {
            return false;
        }
        try {
            return RenderSystem.isOnRenderThread()
                    && !isAcceleratedRenderingInstalled()
                    && !OptifineCompat.isOptifineInstalled();
        } catch (Throwable failure) {
            io.github.stannummc.stannum.compat.oculus.OculusCompat.tripShaderEntityDirect(
                    "TacZDirectVertices.canBeginShaderDirect", failure);
            return false;
        }
    }

    public static void setForceDisabled(boolean disabled) {
        forceDisabled = disabled;
    }

    public static boolean isForceDisabled() {
        return forceDisabled;
    }

    public static Thread begin() {
        Thread previous = firstPersonThread;
        firstPersonThread = Thread.currentThread();
        return previous;
    }

    public static void end(Thread previous) {
        if (previous == null) {
            TacZLeafPoseReuse.finishDraw();
        }
        firstPersonThread = previous;
    }

    public static boolean isActive() {
        return !forceDisabled && RenderSystem.isOnRenderThread();
    }

    public static TacZModelBuffer target(VertexConsumer consumer) {
        // Check exact runtime class via unwrapCleanBufferBuilder before touching RenderSystem and
        // deliberately do NOT unwrap UnshadedVertexConsumer so TacZ 1.2.0+ illuminated bones preserve normals.
        BufferBuilder builder = io.github.stannummc.stannum.compat.oculus.OculusCompat.unwrapCleanBufferBuilder(consumer);
        if (builder == null) {
            return null;
        }
        if (!ENABLED || forceDisabled || !RenderSystem.isOnRenderThread()
                || isAcceleratedRenderingInstalled() || OptifineCompat.isOptifineInstalled()
                || io.github.stannummc.stannum.compat.oculus.OculusCompat.isExtendedBufferBuilder(builder)) {
            return null;
        }
        return builder instanceof TacZModelBuffer target ? target : null;
    }

    public static ShaderEntityBufferAccess shaderTarget(VertexConsumer consumer) {
        // Check exact runtime class before canBeginShaderDirect() and deliberately do NOT unwrap UnshadedVertexConsumer
        // so TacZ 1.2.0+ illuminated bones always preserve UnshadedVertexConsumer's normal override.
        if (io.github.stannummc.stannum.compat.oculus.OculusCompat.unwrapCleanBufferBuilder(consumer) == null) {
            return null;
        }
        if (!canBeginShaderDirect()) {
            return null;
        }
        return io.github.stannummc.stannum.compat.oculus.OculusCompat.resolveShaderEntityBuffer(consumer);
    }

    public static ShaderEntityBufferAccess positionTexTarget(VertexConsumer consumer) {
        if (io.github.stannummc.stannum.compat.oculus.OculusCompat.unwrapCleanBufferBuilder(consumer) == null) {
            return null;
        }
        if (!ENABLED || forceDisabled || !RenderSystem.isOnRenderThread()
                || isAcceleratedRenderingInstalled() || OptifineCompat.isOptifineInstalled()) {
            return null;
        }
        return io.github.stannummc.stannum.compat.oculus.OculusCompat.resolvePositionTexBuffer(consumer);
    }
}
