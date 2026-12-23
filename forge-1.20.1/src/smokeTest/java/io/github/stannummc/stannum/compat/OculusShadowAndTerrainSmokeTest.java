package io.github.stannummc.stannum.compat;

import com.google.common.collect.ImmutableList;
import io.github.stannummc.stannum.compat.embeddium.AdaptiveTerrainQueue;
import io.github.stannummc.stannum.compat.embeddium.TerrainFastQueue;
import io.github.stannummc.stannum.compat.oculus.OculusRenderOrder;
import io.github.stannummc.stannum.compat.oculus.OculusRenderTypePatcher;
import io.github.stannummc.stannum.compat.oculus.OculusShaderCompat;
import io.github.stannummc.stannum.compat.oculus.OculusShaderDeoptPatcher;
import io.github.stannummc.stannum.compat.oculus.OculusShadowState;
import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import jdk.jfr.Recording;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedMethod;
import jdk.jfr.consumer.RecordingFile;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSection;
import me.jellysquid.mods.sodium.client.render.chunk.occlusion.OcclusionCuller;
import me.jellysquid.mods.sodium.client.util.collections.DoubleBufferedQueue;
import me.jellysquid.mods.sodium.client.util.collections.ReadQueue;
import me.jellysquid.mods.sodium.client.util.collections.WriteQueue;
import net.irisshaders.iris.gl.blending.BufferBlendOverride;
import net.irisshaders.iris.gl.program.ProgramUniforms;
import net.irisshaders.iris.gl.uniform.Uniform;
import net.irisshaders.iris.pipeline.programs.ExtendedShader;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.irisshaders.iris.uniforms.SystemTimeUniforms;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderOwner;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.client.ChunkRenderTypeSet;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class OculusShadowAndTerrainSmokeTest {
    private static final String MIXIN_MERGED_DESC = "Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;";
    private static final String CIR_INTERNAL = "org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable";

    public static void main(String[] args) throws Exception {
        ClassLoader cl = OculusShadowAndTerrainSmokeTest.class.getClassLoader();
        BytecodeProbe probe = BytecodeProbe.fromClassLoader(cl);
        BytecodeProbe noOculusProbe = new BytecodeProbe(name -> {
            if (name.startsWith("net.irisshaders.")) {
                return null;
            }
            return probe.findClass(name);
        });

        var graph = new de.odysseus.ithaka.digraph.MapDigraph<Integer>();
        for (int size : new int[]{0, 1, 4, 20}) {
            for (int i = 0; i < size; i++) graph.add(i);
            for (boolean direction : new boolean[]{true, false}) {
                check(OculusRenderOrder.sort(graph, direction).equals(
                                de.odysseus.ithaka.digraph.Digraphs.toposort(graph, direction)),
                        "Edgeless ordering must match the upstream iterator order");
            }
        }
        graph.put(0, 1, 3);
        check(OculusRenderOrder.sort(graph, false).equals(de.odysseus.ithaka.digraph.Digraphs.toposort(graph, false)),
                "Preserve constraints on nonempty edge sets");
        testOculusShadowState();
        testShadowSpriteAndTranslucencyContracts(probe);
        testTerrainQueuePatcherAndFastQueue(probe);
        testOculusShaderDeoptPatcherAndRuntime(probe, noOculusProbe);
        testOculusRenderTypeCacheAndPatcher(probe, noOculusProbe);
        testCircuitBreakerFaultInjection();

        System.out.println("PASS: all Oculus shadow, terrain queue, deopt, render-type, and circuit-breaker smoke checks succeeded.");
    }

    private static void testOculusShadowState() throws Exception {
        check(OculusShadowState.isAvailable(), "OculusShadowState must detect Mekalus/Oculus when present");
        boolean prev = ShadowRenderer.ACTIVE;
        try {
            ShadowRenderer.ACTIVE = false;
            check(!OculusShadowState.isShadowPass(), "Main pass must report isShadowPass() == false");
            ShadowRenderer.ACTIVE = true;
            check(OculusShadowState.isShadowPass(), "Shadow pass must report isShadowPass() == true");
            ShadowRenderer.ACTIVE = false;
            check(!OculusShadowState.isShadowPass(), "Returning to main pass must report isShadowPass() == false");
        } finally {
            ShadowRenderer.ACTIVE = prev;
        }

        // Verify zero-classload fallback when Oculus/Iris classes are absent.
        ClassLoader noIrisLoader = new ClassLoader(OculusShadowAndTerrainSmokeTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.startsWith("net.irisshaders.")) {
                    throw new ClassNotFoundException(name);
                }
                if (name.startsWith("io.github.stannummc.stannum.compat.oculus.OculusShadowState")) {
                    Class<?> loaded = findLoadedClass(name);
                    if (loaded != null) {
                        return loaded;
                    }
                    try (InputStream in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                        check(in != null, "OculusShadowState bytecode missing");
                        byte[] bytes = in.readAllBytes();
                        Class<?> defined = defineClass(name, bytes, 0, bytes.length);
                        if (resolve) {
                            resolveClass(defined);
                        }
                        return defined;
                    } catch (Exception e) {
                        throw new ClassNotFoundException(name, e);
                    }
                }
                return super.loadClass(name, resolve);
            }
        };
        Class<?> isolated = noIrisLoader.loadClass("io.github.stannummc.stannum.compat.oculus.OculusShadowState");
        check(!(Boolean) isolated.getMethod("isAvailable").invoke(null),
                "Isolated OculusShadowState without Oculus must report isAvailable() == false");
        check(!(Boolean) isolated.getMethod("isShadowPass").invoke(null),
                "Isolated OculusShadowState without Oculus must report isShadowPass() == false");
        System.out.println("  [OK] OculusShadowState (present & absent zero-classload)");
    }

    private static void testShadowSpriteAndTranslucencyContracts(BytecodeProbe probe) throws Exception {
        String rsm = "me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager";
        check(probe.hasMethod(rsm, "checkTranslucencyChange", "()V"),
                "Embeddium RenderSectionManager.checkTranslucencyChange()V missing");
        check(probe.hasMethod(rsm, "resetRenderLists", "()V"),
                "Embeddium RenderSectionManager.resetRenderLists()V missing");

        // Verify ShadowTranslucencySkipMixin handler behavior directly.
        ClassNode skipMixin = readClass("io.github.stannummc.stannum.mixin.embeddium.ShadowTranslucencySkipMixin");
        check(skipMixin != null, "ShadowTranslucencySkipMixin class missing");
        MethodNode skipMethod = findMethod(skipMixin, "stannum$skipShadowTranslucencyCheck");
        check(skipMethod != null, "ShadowTranslucencySkipMixin handler missing");
        check(callsMethod(skipMethod, "io/github/stannummc/stannum/compat/oculus/OculusShadowState", "isShadowPass", "()Z"),
                "ShadowTranslucencySkipMixin must guard via OculusShadowState.isShadowPass()");

        // Verify TerrainSpriteSchedulingMixin guards resetRenderLists()V with OculusShadowState.isShadowPass()
        // while keeping updateSectionInfo unconditional.
        ClassNode spriteMixin = readClass("io.github.stannummc.stannum.mixin.embeddium.TerrainSpriteSchedulingMixin");
        MethodNode onReset = findMethod(spriteMixin, "stannum$invalidateTerrainSprites");
        MethodNode onUpdate = findMethod(spriteMixin, "stannum$invalidateTerrainSpritesOnSectionUpdate");
        check(onReset != null && onUpdate != null, "TerrainSpriteSchedulingMixin split invalidation handlers missing");
        check(callsMethod(onReset, "io/github/stannummc/stannum/compat/oculus/OculusShadowState", "isShadowPass", "()Z"),
                "resetRenderLists invalidation must check OculusShadowState.isShadowPass()");
        check(!callsMethod(onUpdate, "io/github/stannummc/stannum/compat/oculus/OculusShadowState", "isShadowPass", "()Z"),
                "updateSectionInfo invalidation must remain unconditional");

        // Exercise ShadowTranslucencySkipMixin and TerrainSpriteSchedulingMixin handlers with live ShadowRenderer.ACTIVE toggle.
        Class<?> skipConcrete = defineConcreteCopy(skipMixin);
        Object skipInst = skipConcrete.getDeclaredConstructor().newInstance();
        Method mSkip = skipConcrete.getDeclaredMethod("stannum$skipShadowTranslucencyCheck", CallbackInfo.class);
        mSkip.setAccessible(true);

        Class<?> spriteConcrete = defineConcreteCopy(spriteMixin);
        Object spriteInst = spriteConcrete.getDeclaredConstructor().newInstance();
        Field spriteListsField = spriteConcrete.getDeclaredField("stannum$spriteLists");
        spriteListsField.setAccessible(true);
        Method mOnReset = spriteConcrete.getDeclaredMethod("stannum$invalidateTerrainSprites", CallbackInfo.class);
        Method mOnUpdate = spriteConcrete.getDeclaredMethod("stannum$invalidateTerrainSpritesOnSectionUpdate", CallbackInfo.class);
        mOnReset.setAccessible(true);
        mOnUpdate.setAccessible(true);
        Object sentinelLists = me.jellysquid.mods.sodium.client.render.chunk.lists.SortedRenderLists.empty();

        boolean prev = ShadowRenderer.ACTIVE;
        try {
            ShadowRenderer.ACTIVE = false;
            CallbackInfo ciMain = new CallbackInfo("checkTranslucencyChange", true);
            mSkip.invoke(skipInst, ciMain);
            check(!ciMain.isCancelled(), "Main pass must NOT cancel checkTranslucencyChange");

            ShadowRenderer.ACTIVE = true;
            CallbackInfo ciShadow = new CallbackInfo("checkTranslucencyChange", true);
            mSkip.invoke(skipInst, ciShadow);
            check(ciShadow.isCancelled(), "Shadow pass MUST cancel checkTranslucencyChange");

            // TerrainSpriteSchedulingMixin: shadow pass resetRenderLists must preserve cached spriteLists
            spriteListsField.set(spriteInst, sentinelLists);
            mOnReset.invoke(spriteInst, new CallbackInfo("resetRenderLists", false));
            check(spriteListsField.get(spriteInst) == sentinelLists,
                    "Shadow pass resetRenderLists must preserve stannum$spriteLists");

            // TerrainSpriteSchedulingMixin: updateSectionInfo must still invalidate even during shadow pass
            mOnUpdate.invoke(spriteInst, new CallbackInfo("updateSectionInfo", false));
            check(spriteListsField.get(spriteInst) == null,
                    "updateSectionInfo must always invalidate stannum$spriteLists");

            // TerrainSpriteSchedulingMixin: main pass resetRenderLists must still invalidate
            ShadowRenderer.ACTIVE = false;
            spriteListsField.set(spriteInst, sentinelLists);
            mOnReset.invoke(spriteInst, new CallbackInfo("resetRenderLists", false));
            check(spriteListsField.get(spriteInst) == null,
                    "Main pass resetRenderLists must invalidate stannum$spriteLists");
        } finally {
            ShadowRenderer.ACTIVE = prev;
        }
        System.out.println("  [OK] ShadowTranslucencySkipMixin & TerrainSpriteSchedulingMixin shadow guards");
    }

    private static void testTerrainQueuePatcherAndFastQueue(BytecodeProbe probe) throws Exception {
        Class<?> patcherCls = Class.forName("io.github.stannummc.stannum.engine.terrain.TerrainQueuePatcher");
        Method matches = patcherCls.getDeclaredMethod("matches", BytecodeProbe.class);
        Method patchQueue = patcherCls.getDeclaredMethod("patchQueue", ClassNode.class);
        Method patchCuller = patcherCls.getDeclaredMethod("patchCuller", ClassNode.class);
        matches.setAccessible(true);
        patchQueue.setAccessible(true);
        patchCuller.setAccessible(true);

        check((Boolean) matches.invoke(null, probe), "TerrainQueuePatcher.matches must pass on Embeddium 0.3.31");

        // Negative check: mutated probe missing OcclusionCuller must decline cleanly.
        BytecodeProbe missingCuller = new BytecodeProbe(name ->
                name.endsWith("OcclusionCuller") ? null : probe.findClass(name));
        check(!(Boolean) matches.invoke(null, missingCuller),
                "TerrainQueuePatcher.matches must return false when OcclusionCuller is absent");

        // Patch real Embeddium QueueImpl and OcclusionCuller + merge TerrainWriteQueueMixin's TerrainFastQueue methods.
        ClassNode queueNode = readClass("me.jellysquid.mods.sodium.client.util.collections.DoubleBufferedQueue$QueueImpl");
        ClassNode cullerNode = readClass("me.jellysquid.mods.sodium.client.render.chunk.occlusion.OcclusionCuller");
        MethodNode visitNodeMethod = findMethod(cullerNode, "visitNode");
        int upstreamVisitNodeLength = BytecodeInstructions.of(visitNodeMethod).code().length;
        check((Boolean) patchQueue.invoke(null, queueNode), "patchQueue must succeed on Embeddium 0.3.31");
        check((Boolean) patchCuller.invoke(null, cullerNode), "patchCuller must succeed on Embeddium 0.3.31");
        check(!(Boolean) patchQueue.invoke(null, queueNode), "patchQueue must be idempotent");
        check(!(Boolean) patchCuller.invoke(null, cullerNode), "patchCuller must be idempotent");
        check(BytecodeInstructions.of(visitNodeMethod).code().length == upstreamVisitNodeLength,
                "patchCuller must preserve the original visitNode for small waves and unrecognized queues");

        // Merge TerrainWriteQueueMixin methods into queueNode so we test TerrainFastQueue end-to-end!
        mergeFastQueueMethods(queueNode);

        FixtureLoader loader = new FixtureLoader();
        Class<?> patchedQueueCls = loader.define(queueNode);
        Class<?> patchedCullerCls = loader.define(cullerNode);
        check(AdaptiveTerrainQueue.class.isAssignableFrom(patchedQueueCls), "QueueImpl must implement AdaptiveTerrainQueue");
        check(TerrainFastQueue.class.isAssignableFrom(patchedQueueCls), "QueueImpl must implement TerrainFastQueue");

        Method visitNeighbors = patchedCullerCls.getDeclaredMethod(
                "visitNeighbors", WriteQueue.class, RenderSection.class, int.class, int.class);
        visitNeighbors.setAccessible(true);
        Constructor<?> queueCtor = patchedQueueCls.getDeclaredConstructor(int.class);
        queueCtor.setAccessible(true);
        Field elementsField = patchedQueueCls.getDeclaredField("elements");
        elementsField.setAccessible(true);

        // 1. Main pass fallback: exact incomingDirections bits preserved across multiple visitors.
        WriteQueue<Object> mainQ = (WriteQueue<Object>) queueCtor.newInstance(16);
        RenderSection center = new RenderSection(null, 0, 0, 0);
        RenderSection up = new RenderSection(null, 0, 1, 0);
        RenderSection north = new RenderSection(null, 0, 0, -1);
        center.setAdjacentNode(1, up);
        center.setAdjacentNode(2, north);
        visitNeighbors.invoke(null, mainQ, center, 63, 10);
        check(up.getLastVisibleFrame() == 10 && up.getIncomingDirections() == 1,
                "Main pass must set incoming bit 1 on adjacentUp");
        check(north.getLastVisibleFrame() == 10 && north.getIncomingDirections() == 8,
                "Main pass must set incoming bit 8 on adjacentNorth");
        // Second visitor reaches 'up' from another direction (west -> incoming bit 32) on same frame 10.
        RenderSection side = new RenderSection(null, 1, 1, 0);
        side.setAdjacentNode(4, up);
        visitNeighbors.invoke(null, mainQ, side, 63, 10);
        check(up.getIncomingDirections() == (1 | 32),
                "Main pass revisit must OR additional incoming direction bit");

        // 2. The private fallback keeps upstream direction tracking and FIFO traversal.
        WriteQueue<Object> shadowQ = (WriteQueue<Object>) queueCtor.newInstance(16);
        up.setIncomingDirections(0);
        north.setIncomingDirections(0);
        visitNeighbors.invoke(null, shadowQ, center, 63, 11);
        check(up.getLastVisibleFrame() == 11 && north.getLastVisibleFrame() == 11,
                "Fallback must mark neighbors visited");
        check(up.getIncomingDirections() == 1 && north.getIncomingDirections() == 8,
                "Fallback must retain upstream incomingDirections semantics");
        List<RenderSection> drained = new ArrayList<>();
        ReadQueue<?> shadowRead = (ReadQueue<?>) shadowQ;
        for (Object item; (item = shadowRead.dequeue()) != null; ) {
            drained.add((RenderSection) item);
        }
        check(drained.equals(List.of(up, north)), "Fallback must preserve exact traversal order");

        // 3. Slow path with capacity=1 and 1 neighbor: must NOT over-reserve 6!
        WriteQueue<Object> tinyShadowQ = (WriteQueue<Object>) queueCtor.newInstance(1);
        RenderSection singleCenter = new RenderSection(null, 5, 5, 5);
        RenderSection singleNeighbor = new RenderSection(null, 5, 6, 5);
        singleCenter.setAdjacentNode(1, singleNeighbor);
        visitNeighbors.invoke(null, tinyShadowQ, singleCenter, 2, 12);
        check(((Object[]) elementsField.get(tinyShadowQ)).length == 1,
                "Adaptive fallback must not over-reserve when 1 neighbor fits in capacity 1");
        check(singleNeighbor.getLastVisibleFrame() == 12, "Single neighbor must be visited");
        System.out.println("  [OK] TerrainQueuePatcher & TerrainFastQueue (main pass + shadow fast/slow paths)");
    }

    private static void testOculusShaderDeoptPatcherAndRuntime(BytecodeProbe probe, BytecodeProbe noOculus) throws Exception {
        check(OculusShaderDeoptPatcher.matchesExtendedShader(probe),
                "matchesExtendedShader must match Mekalus 1.8.0.1");
        check(OculusShaderDeoptPatcher.matchesProgramUniforms(probe),
                "matchesProgramUniforms must match Mekalus 1.8.0.1");
        check(!OculusShaderDeoptPatcher.matchesExtendedShader(noOculus),
                "matchesExtendedShader must skip cleanly when Oculus is absent");
        check(!OculusShaderDeoptPatcher.matchesProgramUniforms(noOculus),
                "matchesProgramUniforms must skip cleanly when Oculus is absent");

        // Patch real ExtendedShader ClassNode (adding the Mixin-supplied stannum$overridesArray field).
        ClassNode extNode = readClass(OculusShaderDeoptPatcher.EXTENDED_SHADER);
        check(!OculusShaderDeoptPatcher.patchExtendedShader(extNode),
                "patchExtendedShader must decline if stannum$overridesArray field was not merged");
        extNode.fields.add(new FieldNode(Opcodes.ACC_PRIVATE, "stannum$overridesArray",
                "[Lnet/irisshaders/iris/gl/blending/BufferBlendOverride;", null, null));
        check(OculusShaderDeoptPatcher.patchExtendedShader(extNode),
                "patchExtendedShader must succeed on Mekalus 1.8.0.1 ExtendedShader");
        check(!OculusShaderDeoptPatcher.patchExtendedShader(extNode),
                "patchExtendedShader must be idempotent");
        MethodNode applyMethod = findMethod(extNode, "m_173363_");
        check(applyMethod != null && callsMethod(applyMethod,
                "io/github/stannummc/stannum/compat/oculus/OculusShaderCompat",
                "applyBufferBlendOverrides",
                "([Lnet/irisshaders/iris/gl/blending/BufferBlendOverride;Ljava/util/List;)V"),
                "ExtendedShader.m_173363_ must invoke OculusShaderCompat.applyBufferBlendOverrides(array, list)");
        check(!callsMethod(applyMethod, "java/util/List", "forEach", "(Ljava/util/function/Consumer;)V"),
                "ExtendedShader.m_173363_ must no longer call List.forEach");

        // Patch real ProgramUniforms ClassNode (merging ProgramUniformsDeoptMixin's two helper methods)
        // and execute the patched class end-to-end!
        ClassNode uniNode = readClass(OculusShaderDeoptPatcher.PROGRAM_UNIFORMS);
        check(!OculusShaderDeoptPatcher.patchProgramUniforms(uniNode),
                "patchProgramUniforms must decline if helper method was not merged");
        mergeProgramUniformsHelpers(uniNode);
        check(OculusShaderDeoptPatcher.patchProgramUniforms(uniNode),
                "patchProgramUniforms must succeed on Mekalus 1.8.0.1 ProgramUniforms");
        check(!OculusShaderDeoptPatcher.patchProgramUniforms(uniNode),
                "patchProgramUniforms must be idempotent");
        // Redirect getCurrentTick() inside our test fixture copy so we can drive arbitrary tick sequences offline!
        rewriteGetCurrentTickForTest(uniNode);

        FixtureLoader loader = new FixtureLoader();
        loader.define(readClass("net.irisshaders.iris.gl.uniform.Uniform"));
        Class<?> patchedUniCls = loader.define(uniNode);
        Constructor<?> stubUniformCtor = defineTestUniformStub(loader);
        int[] counts = new int[4]; // [0]=once, [1]=perTick, [2]=perFrame, [3]=dynamic
        Object uOnce = stubUniformCtor.newInstance((Runnable) () -> counts[0]++);
        Object uTick = stubUniformCtor.newInstance((Runnable) () -> counts[1]++);
        Object uFrame = stubUniformCtor.newInstance((Runnable) () -> counts[2]++);
        Object uDyn = stubUniformCtor.newInstance((Runnable) () -> counts[3]++);
        Constructor<?> uniCtor = patchedUniCls.getDeclaredConstructor(
                ImmutableList.class, ImmutableList.class, ImmutableList.class, ImmutableList.class, ImmutableList.class);
        Object uni = uniCtor.newInstance(
                ImmutableList.of(uOnce),
                ImmutableList.of(uTick),
                ImmutableList.of(uFrame),
                ImmutableList.of(uDyn),
                ImmutableList.of());
        Method update = patchedUniCls.getMethod("update");

        // Call 1: once != null -> dynamic, once, perTick, perFrame all run once; lastTick = 10; lastFrame remains -1.
        testTickValue = 10L;
        SystemTimeUniforms.COUNTER.reset();
        update.invoke(uni);
        check(counts[0] == 1 && counts[1] == 1 && counts[2] == 1 && counts[3] == 1,
                "First update() must run once, perTick, perFrame, dynamic");

        // Call 2: same tick (10), frame = 0 (!= -1) -> only dynamic & perFrame run.
        update.invoke(uni);
        check(counts[0] == 1 && counts[1] == 1 && counts[2] == 2 && counts[3] == 2,
                "Second update() in initial frame must update perFrame only");

        // Call 3: same tick (10), same frame (0) -> ONLY dynamic runs!
        update.invoke(uni);
        check(counts[0] == 1 && counts[1] == 1 && counts[2] == 2 && counts[3] == 3,
                "Same tick & same frame must update dynamic only");

        // Call 4: new tick (11), SAME frame (0) -> perTick MUST still run! (Generic even if frame didn't change)
        testTickValue = 11L;
        update.invoke(uni);
        check(counts[0] == 1 && counts[1] == 2 && counts[2] == 2 && counts[3] == 4,
                "Tick advance without frame change must still update perTick");

        // Call 5: same tick (11), new frame (1) -> perFrame runs, perTick skipped.
        SystemTimeUniforms.COUNTER.beginFrame();
        update.invoke(uni);
        check(counts[0] == 1 && counts[1] == 2 && counts[2] == 3 && counts[3] == 5,
                "Frame advance without tick change must update perFrame only");

        // Call 6: BOTH tick (12) and frame (2) advance -> BOTH perTick and perFrame run in exact order.
        List<String> order = new ArrayList<>();
        Object uniOrder = uniCtor.newInstance(
                ImmutableList.of(),
                ImmutableList.of(stubUniformCtor.newInstance((Runnable) () -> order.add("tick"))),
                ImmutableList.of(stubUniformCtor.newInstance((Runnable) () -> order.add("frame"))),
                ImmutableList.of(),
                ImmutableList.of());
        testTickValue = 11L;
        update.invoke(uniOrder); // clear once
        update.invoke(uniOrder); // align lastFrame
        order.clear();
        testTickValue = 12L;
        SystemTimeUniforms.COUNTER.beginFrame();
        update.invoke(uniOrder);
        check(order.equals(List.of("tick", "frame")),
                "When both tick and frame change, perTick must run before perFrame: got " + order);

        // Exercise OculusShaderCompat across null, empty, and non-empty transitions + JFR deopt check!
        check(OculusShaderCompat.snapshotOverrides(null) == OculusShaderCompat.EMPTY_OVERRIDES,
                "Null override list must snapshot to EMPTY_OVERRIDES");
        check(OculusShaderCompat.snapshotOverrides(List.of()) == OculusShaderCompat.EMPTY_OVERRIDES,
                "Empty override list must snapshot to EMPTY_OVERRIDES");
        int[] applied = new int[1];
        BufferBlendOverride ov1 = new BufferBlendOverride(0, null) {
            @Override public void apply() { applied[0] += 1; }
        };
        BufferBlendOverride ov2 = new BufferBlendOverride(1, null) {
            @Override public void apply() { applied[0] += 10; }
        };
        List<BufferBlendOverride> nonEmptyList = List.of(ov1, ov2);
        BufferBlendOverride[] nonEmpty = OculusShaderCompat.snapshotOverrides(nonEmptyList);
        check(nonEmpty.length == 2, "Non-empty override list must snapshot all entries");

        Path jfrPath = Files.createTempFile("stannum-oculus-deopt-", ".jfr");
        try {
            try (Recording rec = new Recording()) {
                rec.enable("jdk.Deoptimization");
                rec.start();
                // Phase 1: Shaderpack A with EMPTY overrides (150k calls)
                for (int i = 0; i < 150_000; i++) {
                    OculusShaderCompat.applyBufferBlendOverrides(OculusShaderCompat.EMPTY_OVERRIDES, List.of());
                }
                // Phase 2: Hot-switch to Shaderpack B with non-empty overrides, then back to empty, then mixed!
                for (int i = 0; i < 20_000; i++) {
                    boolean active = (i & 3) == 0;
                    OculusShaderCompat.applyBufferBlendOverrides(
                            active ? nonEmpty : OculusShaderCompat.EMPTY_OVERRIDES,
                            active ? nonEmptyList : List.of());
                }
                for (int i = 0; i < 20_000; i++) {
                    OculusShaderCompat.applyBufferBlendOverrides(OculusShaderCompat.EMPTY_OVERRIDES, List.of());
                }
                rec.stop();
                rec.dump(jfrPath);
            }
            check(applied[0] == 5_000 * 11, "Every non-empty override must be applied exactly once per call");
            int compatUnstableIf = 0;
            try (RecordingFile rf = new RecordingFile(jfrPath)) {
                while (rf.hasMoreEvents()) {
                    RecordedEvent e = rf.readEvent();
                    if (!"jdk.Deoptimization".equals(e.getEventType().getName())) continue;
                    RecordedMethod m = e.getValue("method");
                    if (m != null && m.getType().getName().contains("OculusShaderCompat")
                            && "unstable_if".equals(e.getString("reason"))) {
                        compatUnstableIf++;
                    }
                }
            }
            check(compatUnstableIf == 0, "OculusShaderCompat must trigger 0 unstable_if deopts, got " + compatUnstableIf);
        } finally {
            Files.deleteIfExists(jfrPath);
        }
        System.out.println("  [OK] OculusShaderDeoptPatcher & OculusShaderCompat (0 unstable_if deopts + exact ProgramUniforms semantics)");
    }

    private static void testOculusRenderTypeCacheAndPatcher(BytecodeProbe probe, BytecodeProbe noOculus) throws Exception {
        check(OculusRenderTypePatcher.matchesWorldSettings(probe),
                "matchesWorldSettings must match Mekalus 1.8.0.1");
        check(OculusRenderTypePatcher.matchesMeshingTask(probe),
                "matchesMeshingTask must match Embeddium 0.3.31 + Mekalus 1.8.0.1");
        check(OculusRenderTypePatcher.matchesItemBlockRenderTypes(probe),
                "matchesItemBlockRenderTypes must match Forge + Mekalus 1.8.0.1");
        check(!OculusRenderTypePatcher.matchesMeshingTask(noOculus),
                "matchesMeshingTask must skip cleanly when Oculus is absent");
        check(!OculusRenderTypePatcher.matchesItemBlockRenderTypes(noOculus),
                "matchesItemBlockRenderTypes must skip cleanly when Oculus is absent");

        // 1. Test patchMeshingTask on real Embeddium ChunkBuilderMeshingTask + real Mekalus redirect method.
        ClassNode meshingNode = readClass(OculusRenderTypePatcher.MESHING_TASK);
        ClassNode mekMeshingMixin = readClass(
                "net.irisshaders.iris.compat.sodium.mixin.shader_overrides.MixinChunkBuilderMeshingTask");
        MethodNode mekRedirect = findMethod(mekMeshingMixin, "oculus$overrideRenderTypes");
        check(mekRedirect != null, "Mekalus oculus$overrideRenderTypes missing");
        MethodNode mergedRedirect = cloneMethod(mekRedirect, "redirect$coe001$oculus$overrideRenderTypes");
        addMixinMerged(mergedRedirect,
                "net.irisshaders.iris.compat.sodium.mixin.shader_overrides.MixinChunkBuilderMeshingTask");
        meshingNode.methods.add(mergedRedirect);

        check(OculusRenderTypePatcher.patchMeshingTask(meshingNode),
                "patchMeshingTask must patch Mekalus oculus$overrideRenderTypes");
        check(!OculusRenderTypePatcher.patchMeshingTask(meshingNode),
                "patchMeshingTask must be idempotent");
        check(callsMethod(mergedRedirect, "io/github/stannummc/stannum/compat/oculus/OculusRenderTypeCache",
                "lookupOverride", "(Lnet/minecraft/world/level/block/Block;)Lnet/minecraftforge/client/ChunkRenderTypeSet;"),
                "Patched oculus$overrideRenderTypes must call OculusRenderTypeCache.lookupOverride");
        check(!callsMethod(mergedRedirect, "net/minecraftforge/registries/IForgeRegistry",
                "getDelegateOrThrow", "(Ljava/lang/Object;)Lnet/minecraft/core/Holder$Reference;"),
                "Patched oculus$overrideRenderTypes must NOT call getDelegateOrThrow");

        // 2. Test patchItemBlockRenderTypes on real Forge ItemBlockRenderTypes + real Mekalus handler
        //    PLUS a simulated third-party mod HEAD injection to ensure other mods are preserved untouched!
        ClassNode ibrtNode = readClass(OculusRenderTypePatcher.ITEM_BLOCK_RENDER_TYPES);
        ClassNode mekIbrtMixin = readClass("net.irisshaders.iris.mixin.MixinItemBlockRenderTypes");
        MethodNode mekHandler = findMethod(mekIbrtMixin, "iris$setCustomRenderType");
        check(mekHandler != null, "Mekalus iris$setCustomRenderType missing");
        MethodNode mergedHandler = cloneMethod(mekHandler, "handler$cja000$iris$setCustomRenderType");
        addMixinMerged(mergedHandler, "net.irisshaders.iris.mixin.MixinItemBlockRenderTypes");
        ibrtNode.methods.add(mergedHandler);

        MethodNode thirdPartyHandler = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC,
                "handler$zzz000$otherMod$customHead", mergedHandler.desc, null, null);
        thirdPartyHandler.instructions.add(new InsnNode(Opcodes.RETURN));
        addMixinMerged(thirdPartyHandler, "com.example.other.MixinItemBlockRenderTypes");
        ibrtNode.methods.add(thirdPartyHandler);

        MethodNode getRenderLayers = findMethod(ibrtNode, "getRenderLayers");
        check(getRenderLayers != null, "Forge ItemBlockRenderTypes.getRenderLayers missing");
        prependStaticHeadInjection(getRenderLayers, ibrtNode.name, mergedHandler.name, 2);
        prependStaticHeadInjection(getRenderLayers, ibrtNode.name, thirdPartyHandler.name, 3);

        check(OculusRenderTypePatcher.patchItemBlockRenderTypes(ibrtNode),
                "patchItemBlockRenderTypes must succeed on Forge + Mekalus ItemBlockRenderTypes");
        check(!OculusRenderTypePatcher.patchItemBlockRenderTypes(ibrtNode),
                "patchItemBlockRenderTypes must be idempotent");
        check(callsMethod(getRenderLayers, ibrtNode.name, thirdPartyHandler.name, mergedHandler.desc),
                "Third-party mod HEAD injection must be preserved untouched");
        check(!callsMethod(getRenderLayers, ibrtNode.name, mergedHandler.name, mergedHandler.desc),
                "Mekalus iris$setCustomRenderType CallbackInfoReturnable call must be elided");
        check(callsMethod(getRenderLayers, "io/github/stannummc/stannum/compat/oculus/OculusRenderTypeCache",
                "lookupOverride", "(Lnet/minecraft/world/level/block/Block;)Lnet/minecraftforge/client/ChunkRenderTypeSet;"),
                "getRenderLayers must call OculusRenderTypeCache.lookupOverride directly");
        check(callsMethod(getRenderLayers, "io/github/stannummc/stannum/compat/oculus/OculusRenderTypeCache",
                "lookupBlockRenderTypes",
                "(Lnet/minecraft/world/level/block/Block;Ljava/util/Map;)Lnet/minecraftforge/client/ChunkRenderTypeSet;"),
                "getRenderLayers must call OculusRenderTypeCache.lookupBlockRenderTypes");
        check(!callsMethod(getRenderLayers, "net/minecraftforge/registries/IForgeRegistry",
                "getDelegateOrThrow", "(Ljava/lang/Object;)Lnet/minecraft/core/Holder$Reference;"),
                "getRenderLayers must no longer call getDelegateOrThrow");

        // Verify patched ClassNodes pass JVM bytecode verification via ClassWriter(COMPUTE_FRAMES).
        new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {{ meshingNode.accept(this); toByteArray(); }};
        new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {{ ibrtNode.accept(this); toByteArray(); }};

        // 3. Functional test of OculusRenderTypeCache across shaderpack switches, reloads, vanilla defaultReturnValue,
        //    and safe fallback paths (unbound holder, duplicate holders, explicit null overriding defaultReturnValue).
        //    Use lightweight stub Block / ChunkRenderTypeSet / ForgeRegistries classes inside FixtureLoader so this
        //    offline test runs cleanly with the minimal compile classpath without invoking Minecraft Bootstrap.
        FixtureLoader cacheLoader = new FixtureLoader();
        Class<?> stubBlockCls = defineSimplePublicClass(cacheLoader, "net/minecraft/world/level/block/Block");
        Class<?> stubSetCls = defineSimplePublicClass(cacheLoader, "net/minecraftforge/client/ChunkRenderTypeSet");
        defineStubForgeRegistries(cacheLoader);
        Class<?> cacheCls = cacheLoader.define(readClass("io.github.stannummc.stannum.compat.oculus.OculusRenderTypeCache"));
        cacheLoader.define(readClass("io.github.stannummc.stannum.compat.oculus.OculusRenderTypeCache$Snapshot"));

        Method lookupOverrideInMap = cacheCls.getMethod("lookupOverrideInMap", stubBlockCls, Map.class);
        Method lookupBlockRenderTypes = cacheCls.getMethod("lookupBlockRenderTypes", stubBlockCls, Map.class);
        Method invalidateOverrides = cacheCls.getMethod("invalidateOverrides", Map.class);
        Method invalidateVanillaBlockTypes = cacheCls.getMethod("invalidateVanillaBlockTypes");

        Object b1 = stubBlockCls.getDeclaredConstructor().newInstance();
        Object b2 = stubBlockCls.getDeclaredConstructor().newInstance();
        Object b3 = stubBlockCls.getDeclaredConstructor().newInstance();
        Holder.Reference<Object> h1 = boundHolder(b1, "b1");
        Holder.Reference<Object> h2 = boundHolder(b2, "b2");
        Holder.Reference<Object> h3 = boundHolder(b3, "b3");
        testDelegateMap.clear();
        testDelegateMap.put(b1, h1);
        testDelegateMap.put(b2, h2);
        testDelegateMap.put(b3, h3);
        testFallbackCalls = 0;

        Object solid = stubSetCls.getDeclaredConstructor().newInstance();
        Object cutout = stubSetCls.getDeclaredConstructor().newInstance();
        Object cutoutMipped = stubSetCls.getDeclaredConstructor().newInstance();
        Object translucent = stubSetCls.getDeclaredConstructor().newInstance();

        // Shader OFF (null)
        invalidateOverrides.invoke(null, new Object[] { null });
        check(lookupOverrideInMap.invoke(null, b1, null) == null, "Null override map must return null");

        // Shaderpack A: empty override map
        Map<Holder.Reference<Object>, Object> packA = new Object2ObjectOpenHashMap<>();
        invalidateOverrides.invoke(null, packA);
        check(lookupOverrideInMap.invoke(null, b1, packA) == null, "Empty override map must return null");

        // Shaderpack B: populated override map (must serve entirely from lock-free snapshot with 0 fallback calls)
        Map<Holder.Reference<Object>, Object> packB = new Object2ObjectOpenHashMap<>();
        packB.put(h1, translucent);
        packB.put(h2, cutout);
        invalidateOverrides.invoke(null, packB);
        check(lookupOverrideInMap.invoke(null, b1, packB) == translucent, "Pack B b1 must map to translucent");
        check(lookupOverrideInMap.invoke(null, b2, packB) == cutout, "Pack B b2 must map to cutout");
        check(lookupOverrideInMap.invoke(null, b3, packB) == null, "Pack B unmapped b3 must return null");
        check(testFallbackCalls == 0, "Pack B fast path must not invoke ForgeRegistries fallback");

        // Hot-reload to Shaderpack C (different map + changed/removed entries)
        Map<Holder.Reference<Object>, Object> packC = new Object2ObjectOpenHashMap<>();
        packC.put(h1, cutoutMipped);
        packC.put(h3, translucent);
        invalidateOverrides.invoke(null, packC);
        check(lookupOverrideInMap.invoke(null, b1, packC) == cutoutMipped, "Pack C b1 must refresh to cutoutMipped");
        check(lookupOverrideInMap.invoke(null, b2, packC) == null, "Pack C removed b2 must return null");
        check(lookupOverrideInMap.invoke(null, b3, packC) == translucent, "Pack C b3 must map to translucent");
        check(testFallbackCalls == 0, "Pack C fast path must not invoke ForgeRegistries fallback");

        // In-place mutation (replacing existing key, same map & same size!) followed by invalidateOverrides must refresh!
        packC.put(h1, solid);
        invalidateOverrides.invoke(null, packC);
        check(lookupOverrideInMap.invoke(null, b1, packC) == solid,
                "In-place value replacement with same size must refresh on invalidateOverrides");

        // Unload shaderpack back to OFF (null)
        invalidateOverrides.invoke(null, new Object[] { null });
        check(lookupOverrideInMap.invoke(null, b1, null) == null, "Unloading shaderpack back to null must return null");

        // Vanilla BLOCK_RENDER_TYPES with Object2ObjectOpenHashMap.defaultReturnValue(SOLID)
        Object2ObjectOpenHashMap<Holder.Reference<Object>, Object> vanillaMap = new Object2ObjectOpenHashMap<>();
        vanillaMap.defaultReturnValue(solid);
        vanillaMap.put(h2, cutout);
        invalidateVanillaBlockTypes.invoke(null);
        check(lookupBlockRenderTypes.invoke(null, b1, vanillaMap) == solid,
                "Unmapped vanilla block must return defaultReturnValue (SOLID)");
        check(lookupBlockRenderTypes.invoke(null, b2, vanillaMap) == cutout,
                "Mapped vanilla block must return its configured ChunkRenderTypeSet");
        check(testFallbackCalls == 0, "Vanilla fast path must not invoke ForgeRegistries fallback");
        vanillaMap.put(h3, translucent);
        invalidateVanillaBlockTypes.invoke(null);
        check(lookupBlockRenderTypes.invoke(null, b3, vanillaMap) == translucent,
                "Vanilla block layer invalidation must pick up newly registered setRenderLayer entry");
        check(testFallbackCalls == 0, "Post-invalidation vanilla fast path must not invoke fallback");

        // Edge case 1: Unbound Holder.Reference must mark snapshot incomplete and cleanly fall back to map.get()
        Holder.Reference<Object> unbound = Holder.Reference.m_254896_(new HolderOwner<>() {}, null);
        Map<Holder.Reference<Object>, Object> incompleteMap = new Object2ObjectOpenHashMap<>();
        incompleteMap.put(unbound, cutout);
        incompleteMap.put(h1, translucent);
        invalidateOverrides.invoke(null, incompleteMap);
        Field snapField = cacheCls.getDeclaredField("overrideSnapshot");
        snapField.setAccessible(true);
        Object snapObj = snapField.get(null);
        Field completeField = snapObj.getClass().getDeclaredField("complete");
        completeField.setAccessible(true);
        check(!(Boolean) completeField.get(snapObj),
                "Unbound Holder.Reference must mark snapshot incomplete for safe fallback");
        check(lookupOverrideInMap.invoke(null, b1, incompleteMap) == translucent,
                "Incomplete snapshot fallback must still return exact mapped value");
        check(testFallbackCalls == 1, "Incomplete snapshot must invoke ForgeRegistries fallback");

        // Edge case 2: Explicit null value overriding non-null defaultReturnValue must fall back and return null (not SOLID)
        Object2ObjectOpenHashMap<Holder.Reference<Object>, Object> nullOverrideMap = new Object2ObjectOpenHashMap<>();
        nullOverrideMap.defaultReturnValue(solid);
        nullOverrideMap.put(h1, null);
        invalidateVanillaBlockTypes.invoke(null);
        check(lookupBlockRenderTypes.invoke(null, b1, nullOverrideMap) == null,
                "Explicit null entry overriding non-null defaultReturnValue must return null via fallback");
        check(lookupBlockRenderTypes.invoke(null, b2, nullOverrideMap) == solid,
                "Unmapped block in null-override fallback map must still return SOLID");
        check(testFallbackCalls == 3, "Explicit-null default override must use ForgeRegistries fallback");

        // Edge case 3: Duplicate bound holders pointing to the same Block must fall back cleanly
        Holder.Reference<Object> h1Dup = boundHolder(b1, "b1_dup");
        Map<Holder.Reference<Object>, Object> dupMap = new Object2ObjectOpenHashMap<>();
        dupMap.put(h1, cutout);
        dupMap.put(h1Dup, translucent);
        invalidateOverrides.invoke(null, dupMap);
        check(lookupOverrideInMap.invoke(null, b1, dupMap) == cutout,
                "Duplicate-holder map must fall back to exact delegate lookup");
        check(testFallbackCalls == 4, "Duplicate-holder map must invoke ForgeRegistries fallback");

        System.out.println("  [OK] OculusRenderTypeCache & OculusRenderTypePatcher (MeshingTask + ItemBlockRenderTypes + reload + fallbacks)");
    }

    private static void testCircuitBreakerFaultInjection() throws Exception {
        // 1. OculusShadowState: runtime fault from ShadowRenderingState trips circuit breaker and reports warning.
        FixtureLoader brokenShadowLoader = new FixtureLoader();
        ClassNode brokenShadowState = new ClassNode();
        brokenShadowState.visit(Opcodes.V17, Opcodes.ACC_PUBLIC,
                "net/irisshaders/iris/shadows/ShadowRenderingState", null, "java/lang/Object", null);
        MethodNode badAreShadows = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                "areShadowsCurrentlyBeingRendered", "()Z", null, null);
        badAreShadows.instructions.add(new TypeInsnNode(Opcodes.NEW, "java/lang/RuntimeException"));
        badAreShadows.instructions.add(new InsnNode(Opcodes.DUP));
        badAreShadows.instructions.add(new LdcInsnNode("injected-shadow-state-fault"));
        badAreShadows.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL,
                "java/lang/RuntimeException", "<init>", "(Ljava/lang/String;)V", false));
        badAreShadows.instructions.add(new InsnNode(Opcodes.ATHROW));
        badAreShadows.maxStack = 3;
        badAreShadows.maxLocals = 0;
        brokenShadowState.methods.add(badAreShadows);
        brokenShadowLoader.define(brokenShadowState);
        Class<?> isolatedShadowState = brokenShadowLoader.define(
                readClass("io.github.stannummc.stannum.compat.oculus.OculusShadowState"));
        brokenShadowLoader.define(readClass("io.github.stannummc.stannum.compat.oculus.OculusShadowState$Bridge"));

        check((Boolean) isolatedShadowState.getMethod("isAvailable").invoke(null),
                "Probe should initially see static boolean areShadowsCurrentlyBeingRendered()");
        check(!(Boolean) isolatedShadowState.getMethod("isShadowPass").invoke(null),
                "Throwing ShadowRenderingState must fall back to false without propagating exception");
        check(!(Boolean) isolatedShadowState.getMethod("isAvailable").invoke(null),
                "Circuit breaker must trip after ShadowRenderingState fault");
        check(hasWarning("oculus:ShadowRenderingState"),
                "OptimizationWarnings must record oculus:ShadowRenderingState fallback");

        // 2. OculusShaderCompat: broken List.toArray() returns null and falls back cleanly to original list.
        int[] fallbackApplied = new int[1];
        BufferBlendOverride fbOv = new BufferBlendOverride(0, null) {
            @Override public void apply() { fallbackApplied[0]++; }
        };
        List<BufferBlendOverride> brokenToArrayList = new java.util.AbstractList<>() {
            @Override public BufferBlendOverride get(int index) { return fbOv; }
            @Override public int size() { return 1; }
            @Override public <T> T[] toArray(T[] a) { throw new IllegalStateException("injected-toArray-fault"); }
        };
        BufferBlendOverride[] snapped = OculusShaderCompat.snapshotOverrides(brokenToArrayList);
        check(snapped == null, "Broken List.toArray must return null to trigger fallback");
        check(hasWarning("oculus:ExtendedShaderDeopt"),
                "OptimizationWarnings must record oculus:ExtendedShaderDeopt fallback");
        OculusShaderCompat.applyBufferBlendOverrides(snapped, brokenToArrayList);
        check(fallbackApplied[0] == 1,
                "Null snapshot must fall back cleanly to applying original bufferBlendOverrides list");

        // 3. OculusRenderTypeCache: broken Map.entrySet() trips circuit breaker and still returns exact fallback value.
        FixtureLoader faultCacheLoader = new FixtureLoader();
        Class<?> fBlockCls = defineSimplePublicClass(faultCacheLoader, "net/minecraft/world/level/block/Block");
        Class<?> fSetCls = defineSimplePublicClass(faultCacheLoader, "net/minecraftforge/client/ChunkRenderTypeSet");
        defineStubForgeRegistries(faultCacheLoader);
        Class<?> fCacheCls = faultCacheLoader.define(readClass("io.github.stannummc.stannum.compat.oculus.OculusRenderTypeCache"));
        faultCacheLoader.define(readClass("io.github.stannummc.stannum.compat.oculus.OculusRenderTypeCache$Snapshot"));
        Object fb = fBlockCls.getDeclaredConstructor().newInstance();
        Object fset = fSetCls.getDeclaredConstructor().newInstance();
        Holder.Reference<Object> fh = boundHolder(fb, "fault_block");
        testDelegateMap.clear();
        testDelegateMap.put(fb, fh);
        testFallbackCalls = 0;

        Map<Holder.Reference<Object>, Object> brokenEntrySetMap = new java.util.AbstractMap<>() {
            @Override public int size() { return 1; }
            @Override public Object get(Object key) { return key == fh ? fset : null; }
            @Override public java.util.Set<Entry<Holder.Reference<Object>, Object>> entrySet() {
                throw new IllegalStateException("injected-entrySet-fault");
            }
        };
        Method fLookup = fCacheCls.getMethod("lookupOverrideInMap", fBlockCls, Map.class);
        check(fLookup.invoke(null, fb, brokenEntrySetMap) == fset,
                "Broken Map.entrySet() must fall back to ForgeRegistries delegate lookup and return exact result");
        check(testFallbackCalls == 1, "First broken-map lookup must invoke ForgeRegistries fallback");
        Field brokenFlag = fCacheCls.getDeclaredField("overrideCacheBroken");
        brokenFlag.setAccessible(true);
        check((Boolean) brokenFlag.get(null), "Broken Map.entrySet() must trip overrideCacheBroken circuit breaker");
        check(hasWarning("oculus:RenderTypeOverrideCache"),
                "OptimizationWarnings must record oculus:RenderTypeOverrideCache fallback");
        // Second call goes straight to fallback without retrying broken snapshot build.
        check(fLookup.invoke(null, fb, brokenEntrySetMap) == fset,
                "Tripped circuit breaker must keep returning exact fallback result");
        check(testFallbackCalls == 2, "Tripped circuit breaker must bypass snapshot build directly to fallback");

        // 4. ASM postApply patchers must handle null or malformed ClassNodes cleanly without throwing.
        check(!OculusShaderDeoptPatcher.patchExtendedShader(null), "patchExtendedShader(null) must return false");
        check(!OculusShaderDeoptPatcher.patchProgramUniforms(null), "patchProgramUniforms(null) must return false");
        check(!OculusRenderTypePatcher.patchMeshingTask(null), "patchMeshingTask(null) must return false");
        check(!OculusRenderTypePatcher.patchItemBlockRenderTypes(null), "patchItemBlockRenderTypes(null) must return false");
        ClassNode malformed = new ClassNode();
        malformed.name = OculusRenderTypePatcher.MESHING_TASK.replace('.', '/');
        malformed.methods = null; // Intentionally null to exercise catch (Throwable)
        check(!OculusRenderTypePatcher.patchMeshingTask(malformed),
                "Malformed ClassNode must return false cleanly without throwing");

        System.out.println("  [OK] Circuit-breaker fault injection & OptimizationWarnings fallback verification");
    }

    private static boolean hasWarning(String optimization) {
        for (OptimizationWarnings.Notice notice : OptimizationWarnings.snapshot()) {
            if (optimization.equals(notice.optimization())) {
                return true;
            }
        }
        return false;
    }

    public static volatile long testTickValue;

    public static long readTestTick() {
        return testTickValue;
    }

    public static final Map<Object, Holder.Reference<?>> testDelegateMap = new java.util.IdentityHashMap<>();
    public static int testFallbackCalls;

    @SuppressWarnings("unchecked")
    public static Holder.Reference<Object> testGetDelegateOrThrow(Object block) {
        testFallbackCalls++;
        Holder.Reference<?> ref = testDelegateMap.get(block);
        if (ref == null) {
            throw new IllegalArgumentException("No test delegate for " + block);
        }
        return (Holder.Reference<Object>) ref;
    }

    private static Constructor<?> defineTestUniformStub(FixtureLoader loader) throws Exception {
        String internal = "net/irisshaders/iris/gl/uniform/StannumTestUniformStub";
        String superInternal = "net/irisshaders/iris/gl/uniform/Uniform";
        ClassNode stub = new ClassNode();
        stub.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL, internal, null, superInternal, null);
        stub.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "action", "Ljava/lang/Runnable;", null, null));

        MethodNode ctor = new MethodNode(Opcodes.ACC_PUBLIC, "<init>", "(Ljava/lang/Runnable;)V", null, null);
        ctor.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        ctor.instructions.add(new InsnNode(Opcodes.ICONST_0));
        ctor.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, superInternal, "<init>", "(I)V", false));
        ctor.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        ctor.instructions.add(new VarInsnNode(Opcodes.ALOAD, 1));
        ctor.instructions.add(new org.objectweb.asm.tree.FieldInsnNode(Opcodes.PUTFIELD, internal, "action", "Ljava/lang/Runnable;"));
        ctor.instructions.add(new InsnNode(Opcodes.RETURN));
        ctor.maxStack = 2;
        ctor.maxLocals = 2;
        stub.methods.add(ctor);

        MethodNode upd = new MethodNode(Opcodes.ACC_PUBLIC, "update", "()V", null, null);
        upd.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        upd.instructions.add(new org.objectweb.asm.tree.FieldInsnNode(Opcodes.GETFIELD, internal, "action", "Ljava/lang/Runnable;"));
        upd.instructions.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE, "java/lang/Runnable", "run", "()V", true));
        upd.instructions.add(new InsnNode(Opcodes.RETURN));
        upd.maxStack = 1;
        upd.maxLocals = 1;
        stub.methods.add(upd);

        return loader.define(stub).getConstructor(Runnable.class);
    }

    private static Class<?> defineSimplePublicClass(FixtureLoader loader, String internalName) {
        ClassNode node = new ClassNode();
        node.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        MethodNode ctor = new MethodNode(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        ctor.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        ctor.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false));
        ctor.instructions.add(new InsnNode(Opcodes.RETURN));
        ctor.maxStack = 1;
        ctor.maxLocals = 1;
        node.methods.add(ctor);
        return loader.define(node);
    }

    private static void defineStubForgeRegistries(FixtureLoader loader) {
        String ifaceInternal = "net/minecraftforge/registries/IForgeRegistry";
        ClassNode iface = new ClassNode();
        iface.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT,
                ifaceInternal, null, "java/lang/Object", null);
        iface.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT,
                "getDelegateOrThrow", "(Ljava/lang/Object;)Lnet/minecraft/core/Holder$Reference;", null, null));
        loader.define(iface);

        String implInternal = "net/minecraftforge/registries/StannumStubRegistryImpl";
        ClassNode impl = new ClassNode();
        impl.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, implInternal, null, "java/lang/Object", new String[] { ifaceInternal });
        MethodNode ctor = new MethodNode(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        ctor.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        ctor.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false));
        ctor.instructions.add(new InsnNode(Opcodes.RETURN));
        ctor.maxStack = 1;
        ctor.maxLocals = 1;
        impl.methods.add(ctor);

        MethodNode getDel = new MethodNode(Opcodes.ACC_PUBLIC, "getDelegateOrThrow",
                "(Ljava/lang/Object;)Lnet/minecraft/core/Holder$Reference;", null, null);
        getDel.instructions.add(new VarInsnNode(Opcodes.ALOAD, 1));
        getDel.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                OculusShadowAndTerrainSmokeTest.class.getName().replace('.', '/'),
                "testGetDelegateOrThrow", "(Ljava/lang/Object;)Lnet/minecraft/core/Holder$Reference;", false));
        getDel.instructions.add(new InsnNode(Opcodes.ARETURN));
        getDel.maxStack = 1;
        getDel.maxLocals = 2;
        impl.methods.add(getDel);
        loader.define(impl);

        String regsInternal = "net/minecraftforge/registries/ForgeRegistries";
        ClassNode regs = new ClassNode();
        regs.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, regsInternal, null, "java/lang/Object", null);
        regs.fields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                "BLOCKS", "L" + ifaceInternal + ";", null, null));
        MethodNode clinit = new MethodNode(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        clinit.instructions.add(new TypeInsnNode(Opcodes.NEW, implInternal));
        clinit.instructions.add(new InsnNode(Opcodes.DUP));
        clinit.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, implInternal, "<init>", "()V", false));
        clinit.instructions.add(new org.objectweb.asm.tree.FieldInsnNode(
                Opcodes.PUTSTATIC, regsInternal, "BLOCKS", "L" + ifaceInternal + ";"));
        clinit.instructions.add(new InsnNode(Opcodes.RETURN));
        clinit.maxStack = 2;
        clinit.maxLocals = 0;
        regs.methods.add(clinit);
        loader.define(regs);
    }

    @SuppressWarnings("unchecked")
    private static <T> Holder.Reference<T> boundHolder(T value, String name) throws Exception {
        HolderOwner<T> owner = new HolderOwner<>() {};
        Holder.Reference<T> ref = Holder.Reference.m_255375_(owner, value);
        Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
        net.minecraft.resources.ResourceKey<T> key =
                (net.minecraft.resources.ResourceKey<T>) unsafe.allocateInstance(net.minecraft.resources.ResourceKey.class);
        ref.m_246870_(key);
        check(ref.m_203633_(), "Test Holder.Reference must be bound (key != null && value != null)");
        return ref;
    }

    private static void mergeFastQueueMethods(ClassNode queueNode) throws Exception {
        ClassNode mixinNode = readClass("io.github.stannummc.stannum.mixin.embeddium.TerrainWriteQueueMixin");
        queueNode.interfaces.add(TerrainFastQueue.class.getName().replace('.', '/'));
        for (FieldNode f : mixinNode.fields) {
            if (f.name.startsWith("stannum$")) {
                queueNode.fields.add(f);
            }
        }
        String mixinInternal = mixinNode.name;
        for (MethodNode m : mixinNode.methods) {
            if (!m.name.startsWith("stannum$")) {
                continue;
            }
            MethodNode copy = cloneMethod(m, m.name);
            remapOwner(copy, mixinInternal, queueNode.name);
            queueNode.methods.add(copy);
        }

    }

    private static void mergeProgramUniformsHelpers(ClassNode uniNode) throws Exception {
        ClassNode mixinNode = readClass("io.github.stannummc.stannum.mixin.oculus.ProgramUniformsDeoptMixin");
        for (MethodNode m : mixinNode.methods) {
            if (!m.name.startsWith("stannum$")) {
                continue;
            }
            MethodNode copy = cloneMethod(m, m.name);
            remapOwner(copy, mixinNode.name, uniNode.name);
            uniNode.methods.add(copy);
        }
    }

    private static void rewriteGetCurrentTickForTest(ClassNode uniNode) {
        MethodNode m = findMethod(uniNode, "getCurrentTick");
        check(m != null, "ProgramUniforms.getCurrentTick missing");
        m.instructions.clear();
        m.tryCatchBlocks.clear();
        m.localVariables = null;
        m.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                OculusShadowAndTerrainSmokeTest.class.getName().replace('.', '/'),
                "readTestTick", "()J", false));
        m.instructions.add(new InsnNode(Opcodes.LRETURN));
        m.maxStack = 2;
        m.maxLocals = 0;
    }

    private static void prependStaticHeadInjection(MethodNode target, String owner, String handlerName, int cirSlot) {
        LabelNode resume = new LabelNode();
        InsnList head = new InsnList();
        head.add(new TypeInsnNode(Opcodes.NEW, CIR_INTERNAL));
        head.add(new InsnNode(Opcodes.DUP));
        head.add(new LdcInsnNode("getRenderLayers"));
        head.add(new InsnNode(Opcodes.ICONST_1));
        head.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, CIR_INTERNAL, "<init>", "(Ljava/lang/String;Z)V", false));
        head.add(new VarInsnNode(Opcodes.ASTORE, cirSlot));
        head.add(new VarInsnNode(Opcodes.ALOAD, 0));
        head.add(new VarInsnNode(Opcodes.ALOAD, cirSlot));
        head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, owner, handlerName,
                "(Lnet/minecraft/world/level/block/state/BlockState;L" + CIR_INTERNAL + ";)V", false));
        head.add(new VarInsnNode(Opcodes.ALOAD, cirSlot));
        head.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, CIR_INTERNAL, "isCancelled", "()Z", false));
        head.add(new JumpInsnNode(Opcodes.IFEQ, resume));
        head.add(new VarInsnNode(Opcodes.ALOAD, cirSlot));
        head.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, CIR_INTERNAL, "getReturnValue", "()Ljava/lang/Object;", false));
        head.add(new TypeInsnNode(Opcodes.CHECKCAST, "net/minecraftforge/client/ChunkRenderTypeSet"));
        head.add(new InsnNode(Opcodes.ARETURN));
        head.add(resume);
        target.instructions.insert(head);
        target.maxLocals = Math.max(target.maxLocals, cirSlot + 1);
        target.maxStack = Math.max(target.maxStack, 4);
    }

    private static void addMixinMerged(MethodNode method, String mixinName) {
        AnnotationVisitor av = method.visitAnnotation(MIXIN_MERGED_DESC, true);
        av.visit("mixin", mixinName);
        av.visitEnd();
    }

    private static MethodNode cloneMethod(MethodNode src, String newName) {
        MethodNode copy = new MethodNode(src.access, newName, src.desc, src.signature,
                src.exceptions == null ? null : src.exceptions.toArray(new String[0]));
        src.accept(copy);
        copy.name = newName;
        return copy;
    }

    private static void remapOwner(MethodNode method, String fromOwner, String toOwner) {
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof org.objectweb.asm.tree.FieldInsnNode f && fromOwner.equals(f.owner)) {
                f.owner = toOwner;
            } else if (insn instanceof MethodInsnNode m && fromOwner.equals(m.owner)) {
                m.owner = toOwner;
            }
        }
    }

    private static boolean callsMethod(MethodNode method, String owner, String name, String desc) {
        for (AbstractInsnNode insn : BytecodeInstructions.of(method).code()) {
            if (insn instanceof MethodInsnNode call
                    && owner.equals(call.owner)
                    && name.equals(call.name)
                    && desc.equals(call.desc)) {
                return true;
            }
        }
        return false;
    }

    private static Class<?> defineConcreteCopy(ClassNode abstractBase) {
        ClassNode copy = new ClassNode();
        abstractBase.accept(copy);
        copy.access = (copy.access & ~Opcodes.ACC_ABSTRACT) | Opcodes.ACC_PUBLIC;
        for (MethodNode m : copy.methods) {
            if ("<init>".equals(m.name)) {
                m.access = (m.access & ~(Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED)) | Opcodes.ACC_PUBLIC;
            }
        }
        return new FixtureLoader().define(copy);
    }

    private static ClassNode readClass(String dotName) throws Exception {
        ClassNode node = new ClassNode();
        try (InputStream in = OculusShadowAndTerrainSmokeTest.class.getClassLoader()
                .getResourceAsStream(dotName.replace('.', '/') + ".class")) {
            check(in != null, "Missing class resource: " + dotName);
            new ClassReader(in).accept(node, 0);
        }
        return node;
    }

    private static MethodNode findMethod(ClassNode node, String name) {
        for (MethodNode m : node.methods) {
            if (name.equals(m.name)) {
                return m;
            }
        }
        return null;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class FixtureLoader extends ClassLoader {
        private final Map<String, Class<?>> defined = new HashMap<>();

        FixtureLoader() {
            super(OculusShadowAndTerrainSmokeTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            Class<?> local = defined.get(name);
            if (local != null) {
                if (resolve) {
                    resolveClass(local);
                }
                return local;
            }
            return super.loadClass(name, resolve);
        }

        Class<?> define(ClassNode node) {
            ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
                @Override
                protected ClassLoader getClassLoader() {
                    return FixtureLoader.this;
                }
            };
            node.accept(writer);
            byte[] bytes = writer.toByteArray();
            String dotName = node.name.replace('/', '.');
            Class<?> cls = defineClass(dotName, bytes, 0, bytes.length);
            defined.put(dotName, cls);
            return cls;
        }
    }
}
