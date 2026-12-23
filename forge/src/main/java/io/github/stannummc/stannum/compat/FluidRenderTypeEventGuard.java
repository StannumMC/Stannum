package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.ASMEventHandler;
import net.minecraftforge.eventbus.EventBus;
import net.minecraftforge.eventbus.ListenerList;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.IEventListener;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;

/**
 * Runtime zero-allocation dispatch guard for Citadel's and LionfishAPI's {@code EventGetFluidRenderType}
 * injections on {@code ItemBlockRenderTypes.getRenderLayer(FluidState)}.
 *
 * <p>Queries the live Forge {@link ListenerList} array for {@link MinecraftForge#EVENT_BUS}:
 * <ul>
 *   <li>When 0 listeners are registered, skips {@code CallbackInfoReturnable} and event instantiation completely.</li>
 *   <li>For Citadel, when the only registered listener is Alex's Mobs' bytecode-verified
 *       {@code ClientEvents.onGetFluidRenderType}, skips dispatch unless the fluid is lava and the local
 *       player actually has the {@code LAVA_VISION} effect.</li>
 *   <li>The instant any other listener is dynamically registered (changing the {@link IEventListener}[] reference
 *       returned by {@link ListenerList#getListeners(int)}), dispatch falls straight through to the original handler.</li>
 * </ul>
 */
public final class FluidRenderTypeEventGuard {
    public static final String PROPERTY = "stannum.fastFluidRenderTypeEvents";

    static final String CITADEL_EVENT_CLASS =
            "com.github.alexthe666.citadel.client.event.EventGetFluidRenderType";
    static final String LIONFISH_EVENT_CLASS =
            "com.github.L_Ender.lionfishapi.client.event.EventGetFluidRenderType";

    private static final int MODE_NONE = 0;
    private static final int MODE_ALEXSMOBS_LAVA_VISION = 1;
    private static final int MODE_ALWAYS = 2;

    private static final boolean ENABLED = Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));
    private static volatile BusBinding cachedBinding;
    private static volatile ListenerClassification cachedCitadelClassification;
    private static volatile boolean citadelDisabled;
    private static volatile boolean lionfishDisabled;
    private static volatile boolean alexsMobsFastPathDisabled;

    private record BusBinding(IEventBus bus, int busId) {}
    private record ListenerClassification(IEventListener[] listeners, int mode) {}

    private FluidRenderTypeEventGuard() {}

    public static boolean isEnabled() {
        return ENABLED;
    }

    public static boolean needsCitadelDispatch(FluidState fluidState) {
        if (!ENABLED || citadelDisabled) {
            return true;
        }
        try {
            return needsCitadelDispatchOnBus(MinecraftForge.EVENT_BUS, CitadelHolder.LIST, fluidState);
        } catch (Throwable failure) {
            citadelDisabled = true;
            OptimizationWarnings.fallback("FluidRenderTypeEventGuard.citadel", CITADEL_EVENT_CLASS, failure);
            return true;
        }
    }

    public static boolean needsLionfishDispatch() {
        if (!ENABLED || lionfishDisabled) {
            return true;
        }
        try {
            return needsZeroListenerDispatchOnBus(MinecraftForge.EVENT_BUS, LionfishHolder.LIST);
        } catch (Throwable failure) {
            lionfishDisabled = true;
            OptimizationWarnings.fallback("FluidRenderTypeEventGuard.lionfish", LIONFISH_EVENT_CLASS, failure);
            return true;
        }
    }

    static boolean needsCitadelDispatchOnBus(IEventBus bus, ListenerList list, FluidState fluidState) {
        IEventListener[] listeners = readListeners(bus, list);
        if (listeners == null) {
            return true;
        }
        ListenerClassification cached = cachedCitadelClassification;
        int mode;
        if (cached != null && cached.listeners == listeners) {
            mode = cached.mode;
        } else {
            mode = classifyCitadelListeners(listeners);
            cachedCitadelClassification = new ListenerClassification(listeners, mode);
        }
        if (mode == MODE_NONE) {
            return false;
        }
        if (mode == MODE_ALEXSMOBS_LAVA_VISION) {
            return shouldDispatchAlexsMobsLavaVision(fluidState);
        }
        return true;
    }

    static boolean needsZeroListenerDispatchOnBus(IEventBus bus, ListenerList list) {
        IEventListener[] listeners = readListeners(bus, list);
        return listeners == null || listeners.length != 0;
    }

    static ListenerList resolveEventListenerList(String eventClassName) {
        try {
            ClassLoader loader = FluidRenderTypeEventGuard.class.getClassLoader();
            Class<?> eventClass = Class.forName(eventClassName, true, loader);
            if (!Event.class.isAssignableFrom(eventClass)) {
                return null;
            }
            try {
                Constructor<?> noArg = eventClass.getDeclaredConstructor();
                noArg.setAccessible(true);
                Event probe = (Event) noArg.newInstance();
                ListenerList list = probe.getListenerList();
                if (list != null) {
                    return list;
                }
            } catch (NoSuchMethodException ignored) {
            }
            Constructor<?> twoArg = eventClass.getDeclaredConstructor(FluidState.class, RenderType.class);
            twoArg.setAccessible(true);
            Event probe = (Event) twoArg.newInstance(null, null);
            return probe.getListenerList();
        } catch (Throwable unavailable) {
            return null;
        }
    }

    static void clearCacheForTest() {
        cachedBinding = null;
        cachedCitadelClassification = null;
        citadelDisabled = false;
        lionfishDisabled = false;
        alexsMobsFastPathDisabled = false;
    }

    private static IEventListener[] readListeners(IEventBus bus, ListenerList list) {
        if (bus == null || list == null) {
            return null;
        }
        BusBinding binding = cachedBinding;
        if (binding == null || binding.bus != bus) {
            binding = new BusBinding(bus, resolveBusId(bus));
            cachedBinding = binding;
        }
        int busId = binding.busId;
        if (busId < 0) {
            return null;
        }
        try {
            return list.getListeners(busId);
        } catch (Throwable unexpected) {
            OptimizationWarnings.fallback("FluidRenderTypeEventGuard.listeners", "ListenerList.getListeners", unexpected);
            return null;
        }
    }

    private static int resolveBusId(IEventBus bus) {
        if (!(bus instanceof EventBus)) {
            return -1;
        }
        try {
            Field field = EventBus.class.getDeclaredField("busID");
            field.setAccessible(true);
            int id = field.getInt(bus);
            return id >= 0 ? id : -1;
        } catch (Throwable unavailable) {
            OptimizationWarnings.fallback("FluidRenderTypeEventGuard.busId", "EventBus.busID", unavailable);
            return -1;
        }
    }

    private static int classifyCitadelListeners(IEventListener[] listeners) {
        if (listeners.length == 0) {
            return MODE_NONE;
        }
        int alexsMobsMatches = 0;
        for (IEventListener listener : listeners) {
            if (listener instanceof EventPriority) {
                continue;
            }
            if (isAlexsMobsFluidListener(listener)) {
                alexsMobsMatches++;
                continue;
            }
            return MODE_ALWAYS;
        }
        if (alexsMobsMatches == 0) {
            return MODE_NONE;
        }
        return AlexsMobsLavaVisionHolder.isBytecodeVerified()
                ? MODE_ALEXSMOBS_LAVA_VISION
                : MODE_ALWAYS;
    }

    private static boolean isAlexsMobsFluidListener(IEventListener listener) {
        if (!(listener instanceof ASMEventHandler)) {
            return false;
        }
        String text = listener.toString();
        if (text == null) {
            return false;
        }
        return (text.startsWith("ASM: com.github.alexthe666.alexsmobs.client.event.ClientEvents@")
                || text.startsWith("ASM: class com.github.alexthe666.alexsmobs.client.event.ClientEvents "))
                && text.endsWith(" onGetFluidRenderType(Lcom/github/alexthe666/citadel/client/event/EventGetFluidRenderType;)V");
    }

    private static boolean shouldDispatchAlexsMobsLavaVision(FluidState fluidState) {
        if (alexsMobsFastPathDisabled || fluidState == null) {
            return true;
        }
        try {
            Minecraft mc = Minecraft.m_91087_();
            if (mc == null || mc.f_91074_ == null) {
                return true;
            }
            Fluid fluid = fluidState.m_76152_();
            if (fluid != Fluids.f_76195_ && fluid != Fluids.f_76194_) {
                return false;
            }
            MobEffect lavaVision = AlexsMobsLavaVisionHolder.getEffect();
            return lavaVision == null || mc.f_91074_.m_21023_(lavaVision);
        } catch (Throwable failure) {
            alexsMobsFastPathDisabled = true;
            OptimizationWarnings.fallback(
                    "FluidRenderTypeEventGuard.alexsMobs", "ClientEvents.onGetFluidRenderType", failure);
            return true;
        }
    }

    private static final class CitadelHolder {
        static final ListenerList LIST = resolveEventListenerList(CITADEL_EVENT_CLASS);
    }

    private static final class LionfishHolder {
        static final ListenerList LIST = resolveEventListenerList(LIONFISH_EVENT_CLASS);
    }

    static final class AlexsMobsLavaVisionHolder {
        private static final String CLIENT_EVENTS_RESOURCE =
                "com/github/alexthe666/alexsmobs/client/event/ClientEvents.class";
        private static final String EVENT_INTERNAL =
                "com/github/alexthe666/citadel/client/event/EventGetFluidRenderType";
        private static final String HANDLER_DESC = "(L" + EVENT_INTERNAL + ";)V";

        private static final boolean BYTECODE_VERIFIED = verifyClientEventsBytecode();
        private static volatile MobEffect cachedEffect;
        private static volatile boolean registryLookupFailed;

        private AlexsMobsLavaVisionHolder() {}

        static boolean isBytecodeVerified() {
            return BYTECODE_VERIFIED;
        }

        static MobEffect getEffect() {
            MobEffect effect = cachedEffect;
            if (effect != null || registryLookupFailed) {
                return effect;
            }
            effect = resolveEffect();
            if (effect != null) {
                cachedEffect = effect;
            }
            return effect;
        }

        static void setTestEffect(MobEffect effect) {
            cachedEffect = effect;
            registryLookupFailed = false;
        }

        static void clearTestEffect() {
            cachedEffect = null;
            registryLookupFailed = false;
        }

        private static MobEffect resolveEffect() {
            try {
                ClassLoader loader = FluidRenderTypeEventGuard.class.getClassLoader();
                Class<?> registryClass = Class.forName(
                        "com.github.alexthe666.alexsmobs.effect.AMEffectRegistry", false, loader);
                Field field = registryClass.getField("LAVA_VISION");
                Object registryObject = field.get(null);
                if (registryObject == null) {
                    return null;
                }
                Method getMethod = registryObject.getClass().getMethod("get");
                Object value = getMethod.invoke(registryObject);
                return value instanceof MobEffect effect ? effect : null;
            } catch (ClassNotFoundException | NoSuchFieldException | NoSuchMethodException missing) {
                registryLookupFailed = true;
                return null;
            } catch (Throwable notReadyYet) {
                return null;
            }
        }

        private static boolean verifyClientEventsBytecode() {
            ClassLoader loader = FluidRenderTypeEventGuard.class.getClassLoader();
            if (loader == null) {
                return false;
            }
            try (InputStream stream = loader.getResourceAsStream(CLIENT_EVENTS_RESOURCE)) {
                if (stream == null) {
                    return false;
                }
                ClassNode node = new ClassNode();
                new ClassReader(stream).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                if (node.methods == null) {
                    return false;
                }
                for (MethodNode method : node.methods) {
                    if ("onGetFluidRenderType".equals(method.name) && HANDLER_DESC.equals(method.desc)) {
                        return matchesLavaVisionHandler(method);
                    }
                }
                return false;
            } catch (Throwable unreadable) {
                return false;
            }
        }

        static boolean matchesLavaVisionHandler(MethodNode method) {
            if (method == null || (method.access & Opcodes.ACC_STATIC) != 0
                    || (method.tryCatchBlocks != null && !method.tryCatchBlocks.isEmpty())) {
                return false;
            }
            BytecodeInstructions body = BytecodeInstructions.of(method);
            if (body.code().length != 24) {
                return false;
            }
            String mc = "net/minecraft/client/Minecraft";
            String player = "net/minecraft/client/player/LocalPlayer";
            String mobEffect = "net/minecraft/world/effect/MobEffect";
            String fluidState = "net/minecraft/world/level/material/FluidState";
            String fluids = "net/minecraft/world/level/material/Fluids";
            String flowing = "Lnet/minecraft/world/level/material/FlowingFluid;";
            String renderType = "net/minecraft/client/renderer/RenderType";
            String eventResult = "net/minecraftforge/eventbus/api/Event$Result";

            return body.matches(0, List.of(
                    member(Opcodes.INVOKESTATIC, mc, "m_91087_", "()L" + mc + ";"),
                    member(Opcodes.GETFIELD, mc, "f_91074_", "L" + player + ";"),
                    member(Opcodes.GETSTATIC, "com/github/alexthe666/alexsmobs/effect/AMEffectRegistry",
                            "LAVA_VISION", "Lnet/minecraftforge/registries/RegistryObject;"),
                    member(Opcodes.INVOKEVIRTUAL, "net/minecraftforge/registries/RegistryObject",
                            "get", "()Ljava/lang/Object;"),
                    n -> n instanceof TypeInsnNode type && type.getOpcode() == Opcodes.CHECKCAST
                            && mobEffect.equals(type.desc),
                    member(Opcodes.INVOKEVIRTUAL, player, "m_21023_", "(L" + mobEffect + ";)Z"),
                    opcode(Opcodes.IFEQ)))
                    && body.jumpsTo(6, 23)
                    && body.matches(7, List.of(
                    variable(Opcodes.ALOAD, 1),
                    member(Opcodes.INVOKEVIRTUAL, EVENT_INTERNAL, "getFluidState", "()L" + fluidState + ";"),
                    member(Opcodes.GETSTATIC, fluids, "f_76195_", flowing),
                    member(Opcodes.INVOKEVIRTUAL, fluidState, "m_192917_",
                            "(Lnet/minecraft/world/level/material/Fluid;)Z"),
                    opcode(Opcodes.IFNE)))
                    && body.jumpsTo(11, 17)
                    && body.matches(12, List.of(
                    variable(Opcodes.ALOAD, 1),
                    member(Opcodes.INVOKEVIRTUAL, EVENT_INTERNAL, "getFluidState", "()L" + fluidState + ";"),
                    member(Opcodes.GETSTATIC, fluids, "f_76194_", flowing),
                    member(Opcodes.INVOKEVIRTUAL, fluidState, "m_192917_",
                            "(Lnet/minecraft/world/level/material/Fluid;)Z"),
                    opcode(Opcodes.IFEQ)))
                    && body.jumpsTo(16, 23)
                    && body.matches(17, List.of(
                    variable(Opcodes.ALOAD, 1),
                    member(Opcodes.INVOKESTATIC, renderType, "m_110466_", "()L" + renderType + ";"),
                    member(Opcodes.INVOKEVIRTUAL, EVENT_INTERNAL, "setRenderType", "(L" + renderType + ";)V"),
                    variable(Opcodes.ALOAD, 1),
                    member(Opcodes.GETSTATIC, eventResult, "ALLOW", "L" + eventResult + ";"),
                    member(Opcodes.INVOKEVIRTUAL, EVENT_INTERNAL, "setResult", "(L" + eventResult + ";)V")
                            .or(member(Opcodes.INVOKEVIRTUAL, "net/minecraftforge/eventbus/api/Event",
                                    "setResult", "(L" + eventResult + ";)V"))))
                    && body.matches(23, List.of(opcode(Opcodes.RETURN)));
        }
    }
}
