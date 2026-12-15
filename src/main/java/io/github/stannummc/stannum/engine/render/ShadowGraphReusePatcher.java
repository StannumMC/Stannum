package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.compat.oculus.ShadowGraphReuseCompat;
import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

/**
 * ASM {@code postApply} patcher for safe Oculus/Mekalus + Embeddium shadow chunk graph reuse
 * and flat-packed {@code AdvancedShadowCullingFrustum.testAab} culling.
 */
public final class ShadowGraphReusePatcher {
    public static final String MIXIN = "io.github.stannummc.stannum.mixin.oculus.ShadowGraphReuseMixin";

    public static final String SECTION_MANAGER =
            "me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager";
    public static final String RENDER_REGION =
            "me.jellysquid.mods.sodium.client.render.chunk.region.RenderRegion";
    public static final String ADVANCED_FRUSTUM =
            "net.irisshaders.iris.shadows.frustum.advanced.AdvancedShadowCullingFrustum";
    public static final String REVERSED_FRUSTUM =
            "net.irisshaders.iris.shadows.frustum.advanced.ReversedAdvancedShadowCullingFrustum";
    public static final String BOX_FRUSTUM =
            "net.irisshaders.iris.shadows.frustum.fallback.BoxCullingFrustum";
    public static final String BOX_CULLER =
            "net.irisshaders.iris.shadows.frustum.BoxCuller";

    private static final String SECTION_MANAGER_INT = SECTION_MANAGER.replace('.', '/');
    private static final String RENDER_REGION_INT = RENDER_REGION.replace('.', '/');
    private static final String ADVANCED_FRUSTUM_INT = ADVANCED_FRUSTUM.replace('.', '/');
    private static final String REVERSED_FRUSTUM_INT = REVERSED_FRUSTUM.replace('.', '/');
    private static final String BOX_FRUSTUM_INT = BOX_FRUSTUM.replace('.', '/');
    private static final String BOX_CULLER_INT = BOX_CULLER.replace('.', '/');

    private static final String COMPAT_INT =
            ShadowGraphReuseCompat.class.getName().replace('.', '/');
    private static final String STATE_DESC =
            "L" + COMPAT_INT + "$ManagerState;";
    private static final String BOX_CULLER_ACCESS_INT = COMPAT_INT + "$BoxCullerAccess";
    private static final String ADV_FRUSTUM_ACCESS_INT = COMPAT_INT + "$AdvancedFrustumAccess";
    private static final String REV_FRUSTUM_ACCESS_INT = COMPAT_INT + "$ReversedFrustumAccess";
    private static final String BOX_FRUSTUM_ACCESS_INT = COMPAT_INT + "$BoxFrustumAccess";

    private static final String CHUNK_RENDER_LIST_INT =
            "me/jellysquid/mods/sodium/client/render/chunk/lists/ChunkRenderList";
    private static final String CHUNK_RENDER_LIST_DESC = "L" + CHUNK_RENDER_LIST_INT + ";";
    private static final String SORTED_RENDER_LISTS_DESC =
            "Lme/jellysquid/mods/sodium/client/render/chunk/lists/SortedRenderLists;";
    private static final String VIEWPORT_DESC =
            "Lme/jellysquid/mods/sodium/client/render/viewport/Viewport;";
    private static final String CAMERA_DESC = "Lnet/minecraft/client/Camera;";
    private static final String CLIENT_LEVEL_DESC = "Lnet/minecraft/client/multiplayer/ClientLevel;";
    private static final String CREATE_LIST_DESC = "(" + CAMERA_DESC + VIEWPORT_DESC + "IZ)V";
    private static final String PROCESS_RESULTS_DESC = "(Ljava/util/ArrayList;)V";
    private static final String BOX_CULLER_DESC = "L" + BOX_CULLER_INT + ";";
    private static final String VECTOR3F_DESC = "Lorg/joml/Vector3f;";
    private static final String VECTOR4F_ARR_DESC = "[Lorg/joml/Vector4f;";
    private static final String ADV_CTOR_DESC =
            "(Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;" + VECTOR3F_DESC + BOX_CULLER_DESC + ")V";
    private static final String TEST_AAB_DESC = "(FFFFFF)Z";

    private static final String FIELD_SHADOW_LIST = "stannum$shadowRenderList";
    private static final String METHOD_INIT_SHADOW_LIST = "stannum$initShadowRenderList";
    private static final String FIELD_EPOCH = "stannum$shadowGraphEpoch";
    private static final String FIELD_STATE = "stannum$shadowGraphState";
    private static final String FIELD_PACKED_PLANES = "stannum$packedPlanes";
    private static final String FIELD_PACKED_LEN = "stannum$packedLen";
    private static final String FIELD_BOX_MAX_DIST = "stannum$boxMaxDist";
    private static final String FIELD_LAST_REJECT = "stannum$lastRejectOffset";

    private static final String IRIS_RSM_MIXIN =
            "net.irisshaders.iris.compat.sodium.mixin.shadow_map.MixinRenderSectionManager";
    private static final String IRIS_FRUSTUM_MIXIN =
            "net.irisshaders.iris.compat.sodium.mixin.shadow_map.frustum.MixinAdvancedShadowCullingFrustum";

    private ShadowGraphReusePatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return probe.hasField(SECTION_MANAGER, "world", CLIENT_LEVEL_DESC)
                && probe.hasField(SECTION_MANAGER, "renderDistance", "I")
                && probe.hasField(SECTION_MANAGER, "rebuildLists", "Ljava/util/Map;")
                && probe.hasMethod(SECTION_MANAGER, "createTerrainRenderList", CREATE_LIST_DESC)
                && probe.hasMethod(SECTION_MANAGER, "onSectionAdded", "(III)V")
                && probe.hasMethod(SECTION_MANAGER, "onSectionRemoved", "(III)V")
                && probe.hasMethod(SECTION_MANAGER, "processChunkBuildResults", PROCESS_RESULTS_DESC)
                && probe.hasMethod(SECTION_MANAGER, "destroy", "()V")
                && probe.hasField(RENDER_REGION, "renderList", CHUNK_RENDER_LIST_DESC)
                && probe.resolveMethod(RENDER_REGION, "getRenderList", "()" + CHUNK_RENDER_LIST_DESC,
                        ShadowGraphReusePatcher::isOriginalGetRenderList) != null
                && probe.hasMethod("me.jellysquid.mods.sodium.client.render.chunk.lists.ChunkRenderList",
                        "<init>", "(L" + RENDER_REGION_INT + ";)V")
                && probe.hasMethod("me.jellysquid.mods.sodium.client.render.chunk.lists.ChunkRenderList",
                        "reset", "(I)V")
                && probe.hasField(IRIS_RSM_MIXIN, "shadowRenderLists", SORTED_RENDER_LISTS_DESC)
                && probe.hasMethod("net.irisshaders.iris.shadows.ShadowRenderingState",
                        "areShadowsCurrentlyBeingRendered", "()Z")
                && probe.hasField("net.irisshaders.iris.shadows.ShadowRenderer", "renderDistance", "I")
                && probe.hasField("net.irisshaders.iris.shadows.ShadowRenderer", "FRUSTUM",
                        "Lnet/minecraft/client/renderer/culling/Frustum;")
                && probe.hasField(BOX_CULLER, "maxDistance", "D")
                && probe.hasMethod(BOX_CULLER, "isCulledSodium", "(DDDDDD)Z")
                && probe.hasField(ADVANCED_FRUSTUM, "planes", VECTOR4F_ARR_DESC)
                && probe.hasField(ADVANCED_FRUSTUM, "planeCount", "I")
                && probe.hasField(ADVANCED_FRUSTUM, "boxCuller", BOX_CULLER_DESC)
                && probe.hasField(ADVANCED_FRUSTUM, "shadowLightVectorFromOrigin", VECTOR3F_DESC)
                && probe.hasMethod(ADVANCED_FRUSTUM, "<init>", ADV_CTOR_DESC)
                && probe.hasMethod(ADVANCED_FRUSTUM, "checkCornerVisibility", "(FFFFFF)I")
                && probe.resolveMethod(IRIS_FRUSTUM_MIXIN, "testAab", TEST_AAB_DESC,
                        ShadowGraphReusePatcher::isUpstreamTestAab) != null
                && probe.hasField(REVERSED_FRUSTUM, "distanceCuller", BOX_CULLER_DESC)
                && probe.hasField(BOX_FRUSTUM, "boxCuller", BOX_CULLER_DESC);
    }

    public static boolean patchPostApply(String targetClassName, ClassNode targetClass) {
        if (targetClass == null || targetClassName == null) {
            return false;
        }
        try {
            return switch (targetClassName) {
                case RENDER_REGION -> patchRenderRegion(targetClass);
                case SECTION_MANAGER -> patchRenderSectionManager(targetClass);
                case BOX_CULLER -> patchBoxCuller(targetClass);
                case ADVANCED_FRUSTUM -> patchAdvancedFrustum(targetClass);
                case REVERSED_FRUSTUM -> patchReversedFrustum(targetClass);
                case BOX_FRUSTUM -> patchBoxFrustum(targetClass);
                default -> false;
            };
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("oculus:ShadowGraphReusePatcher", targetClassName, failure);
            return false;
        }
    }

    public static boolean patchRenderRegion(ClassNode target) {
        if (target == null || !RENDER_REGION_INT.equals(target.name) || target.methods == null) {
            return false;
        }
        if (hasField(target, FIELD_SHADOW_LIST, CHUNK_RENDER_LIST_DESC)) {
            return false;
        }
        MethodNode getter = findMethod(target, "getRenderList", "()" + CHUNK_RENDER_LIST_DESC);
        if (getter == null || !isOriginalGetRenderList(getter)) {
            return false;
        }
        target.fields.add(new FieldNode(ACC_PRIVATE | ACC_TRANSIENT, FIELD_SHADOW_LIST,
                CHUNK_RENDER_LIST_DESC, null, null));

        // Keep lazy ChunkRenderList creation out-of-line so getRenderList() stays <= 25 bytecodes (< MaxInlineSize).
        MethodNode initShadow = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC, METHOD_INIT_SHADOW_LIST,
                "()" + CHUNK_RENDER_LIST_DESC, null, null);
        InsnList initOut = initShadow.instructions;
        initOut.add(new TypeInsnNode(NEW, CHUNK_RENDER_LIST_INT));
        initOut.add(new InsnNode(DUP));
        initOut.add(new VarInsnNode(ALOAD, 0));
        initOut.add(new MethodInsnNode(INVOKESPECIAL, CHUNK_RENDER_LIST_INT, "<init>",
                "(L" + RENDER_REGION_INT + ";)V", false));
        initOut.add(new InsnNode(DUP));
        initOut.add(new LdcInsnNode(Integer.MIN_VALUE));
        initOut.add(new MethodInsnNode(INVOKEVIRTUAL, CHUNK_RENDER_LIST_INT, "reset", "(I)V", false));
        initOut.add(new InsnNode(DUP));
        initOut.add(new VarInsnNode(ALOAD, 0));
        initOut.add(new InsnNode(SWAP));
        initOut.add(new FieldInsnNode(PUTFIELD, RENDER_REGION_INT, FIELD_SHADOW_LIST, CHUNK_RENDER_LIST_DESC));
        initOut.add(new InsnNode(ARETURN));
        initShadow.maxStack = 3;
        initShadow.maxLocals = 1;
        target.methods.add(initShadow);

        InsnList out = getter.instructions;
        out.clear();
        if (getter.localVariables != null) {
            getter.localVariables.clear();
        }
        getter.visibleLocalVariableAnnotations = null;
        getter.invisibleLocalVariableAnnotations = null;

        LabelNode mainLabel = new LabelNode();
        LabelNode retShadowLabel = new LabelNode();
        out.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INT, "shouldUseShadowRenderList", "()Z", false));
        out.add(new JumpInsnNode(IFEQ, mainLabel));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new FieldInsnNode(GETFIELD, RENDER_REGION_INT, FIELD_SHADOW_LIST, CHUNK_RENDER_LIST_DESC));
        out.add(new InsnNode(DUP));
        out.add(new JumpInsnNode(IFNONNULL, retShadowLabel));
        out.add(new InsnNode(POP));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new MethodInsnNode(INVOKESPECIAL, RENDER_REGION_INT, METHOD_INIT_SHADOW_LIST,
                "()" + CHUNK_RENDER_LIST_DESC, false));
        out.add(retShadowLabel);
        out.add(new FrameNode(F_SAME1, 0, null, 1, new Object[]{CHUNK_RENDER_LIST_INT}));
        out.add(new InsnNode(ARETURN));
        out.add(mainLabel);
        out.add(new FrameNode(F_SAME, 0, null, 0, null));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new FieldInsnNode(GETFIELD, RENDER_REGION_INT, "renderList", CHUNK_RENDER_LIST_DESC));
        out.add(new InsnNode(ARETURN));
        getter.maxStack = 2;
        getter.maxLocals = Math.max(getter.maxLocals, 1);

        // Also clear shadowRenderList when a region is deleted so stale references never linger.
        MethodNode delete = findMethod(target, "delete",
                "(Lme/jellysquid/mods/sodium/client/gl/device/CommandList;)V");
        if (delete != null) {
            InsnList clear = new InsnList();
            clear.add(new VarInsnNode(ALOAD, 0));
            clear.add(new InsnNode(ACONST_NULL));
            clear.add(new FieldInsnNode(PUTFIELD, RENDER_REGION_INT, FIELD_SHADOW_LIST, CHUNK_RENDER_LIST_DESC));
            delete.instructions.insert(clear);
            delete.maxStack = Math.max(delete.maxStack, 2);
        }
        return true;
    }

    public static boolean patchRenderSectionManager(ClassNode target) {
        if (target == null || !SECTION_MANAGER_INT.equals(target.name) || target.methods == null) {
            return false;
        }
        if (hasField(target, FIELD_EPOCH, "J")) {
            return false;
        }
        // Mekalus's MixinRenderSectionManager must have merged shadowRenderLists already.
        if (!hasField(target, "shadowRenderLists", SORTED_RENDER_LISTS_DESC)
                || !hasField(target, "world", CLIENT_LEVEL_DESC)
                || !hasField(target, "renderDistance", "I")
                || !hasField(target, "rebuildLists", "Ljava/util/Map;")) {
            return false;
        }
        MethodNode createList = findMethod(target, "createTerrainRenderList", CREATE_LIST_DESC);
        MethodNode onAdded = findMethod(target, "onSectionAdded", "(III)V");
        MethodNode onRemoved = findMethod(target, "onSectionRemoved", "(III)V");
        MethodNode processResults = findMethod(target, "processChunkBuildResults", PROCESS_RESULTS_DESC);
        MethodNode destroy = findMethod(target, "destroy", "()V");
        if (createList == null || onAdded == null || onRemoved == null
                || processResults == null || destroy == null) {
            return false;
        }

        target.fields.add(new FieldNode(ACC_PRIVATE | ACC_TRANSIENT, FIELD_EPOCH, "J", null, null));
        target.fields.add(new FieldNode(ACC_PRIVATE | ACC_TRANSIENT, FIELD_STATE, STATE_DESC, null, null));

        prependEpochBump(onAdded);
        prependEpochBump(onRemoved);
        prependEpochBump(processResults);
        // Do NOT bump epoch in scheduleRebuild: queuing an async rebuild does not modify any uploaded
        // mesh or occlusion graph until processChunkBuildResults actually uploads the finished section.

        InsnList destroyHead = new InsnList();
        appendEpochBump(destroyHead);
        destroyHead.add(new VarInsnNode(ALOAD, 0));
        destroyHead.add(new FieldInsnNode(GETFIELD, SECTION_MANAGER_INT, FIELD_STATE, STATE_DESC));
        destroyHead.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INT, "invalidateState",
                "(" + STATE_DESC + ")V", false));
        destroy.instructions.insert(destroyHead);
        destroy.maxStack = Math.max(destroy.maxStack, 4);

        // Insert recordShadowGraphBuilt before every RETURN in createTerrainRenderList BEFORE inserting
        // the early-return reuse guard at HEAD, so the early RETURN is not wrapped with record().
        List<AbstractInsnNode> returns = new ArrayList<>();
        for (AbstractInsnNode insn : createList.instructions) {
            if (insn.getOpcode() == RETURN) {
                returns.add(insn);
            }
        }
        if (returns.isEmpty()) {
            return false;
        }
        String recordDesc = "(" + STATE_DESC + CLIENT_LEVEL_DESC + "I" + SORTED_RENDER_LISTS_DESC
                + "Ljava/util/Map;" + CAMERA_DESC + VIEWPORT_DESC + "ZJ)" + STATE_DESC;
        for (AbstractInsnNode ret : returns) {
            InsnList tail = new InsnList();
            tail.add(new VarInsnNode(ALOAD, 0));
            tail.add(new VarInsnNode(ALOAD, 0));
            tail.add(new FieldInsnNode(GETFIELD, SECTION_MANAGER_INT, FIELD_STATE, STATE_DESC));
            tail.add(new VarInsnNode(ALOAD, 0));
            tail.add(new FieldInsnNode(GETFIELD, SECTION_MANAGER_INT, "world", CLIENT_LEVEL_DESC));
            tail.add(new VarInsnNode(ALOAD, 0));
            tail.add(new FieldInsnNode(GETFIELD, SECTION_MANAGER_INT, "renderDistance", "I"));
            tail.add(new VarInsnNode(ALOAD, 0));
            tail.add(new FieldInsnNode(GETFIELD, SECTION_MANAGER_INT, "shadowRenderLists", SORTED_RENDER_LISTS_DESC));
            tail.add(new VarInsnNode(ALOAD, 0));
            tail.add(new FieldInsnNode(GETFIELD, SECTION_MANAGER_INT, "rebuildLists", "Ljava/util/Map;"));
            tail.add(new VarInsnNode(ALOAD, 1));
            tail.add(new VarInsnNode(ALOAD, 2));
            tail.add(new VarInsnNode(ILOAD, 4));
            tail.add(new VarInsnNode(ALOAD, 0));
            tail.add(new FieldInsnNode(GETFIELD, SECTION_MANAGER_INT, FIELD_EPOCH, "J"));
            tail.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INT, "recordShadowGraphBuilt", recordDesc, false));
            tail.add(new FieldInsnNode(PUTFIELD, SECTION_MANAGER_INT, FIELD_STATE, STATE_DESC));
            createList.instructions.insertBefore(ret, tail);
        }

        // Now insert the early-return reuse check at HEAD of createTerrainRenderList.
        String reuseDesc = "(" + STATE_DESC + CLIENT_LEVEL_DESC + "I" + SORTED_RENDER_LISTS_DESC
                + "Ljava/util/Map;" + CAMERA_DESC + VIEWPORT_DESC + "ZJ)Z";
        LabelNode continueLabel = new LabelNode();
        InsnList head = new InsnList();
        head.add(new VarInsnNode(ALOAD, 0));
        head.add(new FieldInsnNode(GETFIELD, SECTION_MANAGER_INT, FIELD_STATE, STATE_DESC));
        head.add(new VarInsnNode(ALOAD, 0));
        head.add(new FieldInsnNode(GETFIELD, SECTION_MANAGER_INT, "world", CLIENT_LEVEL_DESC));
        head.add(new VarInsnNode(ALOAD, 0));
        head.add(new FieldInsnNode(GETFIELD, SECTION_MANAGER_INT, "renderDistance", "I"));
        head.add(new VarInsnNode(ALOAD, 0));
        head.add(new FieldInsnNode(GETFIELD, SECTION_MANAGER_INT, "shadowRenderLists", SORTED_RENDER_LISTS_DESC));
        head.add(new VarInsnNode(ALOAD, 0));
        head.add(new FieldInsnNode(GETFIELD, SECTION_MANAGER_INT, "rebuildLists", "Ljava/util/Map;"));
        head.add(new VarInsnNode(ALOAD, 1));
        head.add(new VarInsnNode(ALOAD, 2));
        head.add(new VarInsnNode(ILOAD, 4));
        head.add(new VarInsnNode(ALOAD, 0));
        head.add(new FieldInsnNode(GETFIELD, SECTION_MANAGER_INT, FIELD_EPOCH, "J"));
        head.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INT, "tryReuseShadowGraph", reuseDesc, false));
        head.add(new JumpInsnNode(IFEQ, continueLabel));
        head.add(new InsnNode(RETURN));
        head.add(continueLabel);
        head.add(sameEntryFrame(createList, new Object[]{
                SECTION_MANAGER_INT,
                "net/minecraft/client/Camera",
                "me/jellysquid/mods/sodium/client/render/viewport/Viewport",
                INTEGER,
                INTEGER
        }));
        createList.instructions.insert(head);
        createList.maxStack = Math.max(createList.maxStack, 12);
        return true;
    }

    public static boolean patchBoxCuller(ClassNode target) {
        if (target == null || !BOX_CULLER_INT.equals(target.name) || !hasField(target, "maxDistance", "D")) {
            return false;
        }
        if (target.interfaces.contains(BOX_CULLER_ACCESS_INT)) {
            return false;
        }
        target.interfaces.add(BOX_CULLER_ACCESS_INT);
        MethodNode getter = new MethodNode(ACC_PUBLIC, "stannum$getMaxDistance", "()D", null, null);
        getter.instructions.add(new VarInsnNode(ALOAD, 0));
        getter.instructions.add(new FieldInsnNode(GETFIELD, BOX_CULLER_INT, "maxDistance", "D"));
        getter.instructions.add(new InsnNode(DRETURN));
        getter.maxStack = 2;
        getter.maxLocals = 1;
        target.methods.add(getter);
        return true;
    }

    public static boolean patchReversedFrustum(ClassNode target) {
        if (target == null || !REVERSED_FRUSTUM_INT.equals(target.name)
                || !hasField(target, "distanceCuller", BOX_CULLER_DESC)) {
            return false;
        }
        if (target.interfaces.contains(REV_FRUSTUM_ACCESS_INT)) {
            return false;
        }
        target.interfaces.add(REV_FRUSTUM_ACCESS_INT);
        MethodNode getter = new MethodNode(ACC_PUBLIC, "stannum$getDistanceCuller",
                "()Ljava/lang/Object;", null, null);
        getter.instructions.add(new VarInsnNode(ALOAD, 0));
        getter.instructions.add(new FieldInsnNode(GETFIELD, REVERSED_FRUSTUM_INT, "distanceCuller", BOX_CULLER_DESC));
        getter.instructions.add(new InsnNode(ARETURN));
        getter.maxStack = 1;
        getter.maxLocals = 1;
        target.methods.add(getter);
        return true;
    }

    public static boolean patchBoxFrustum(ClassNode target) {
        if (target == null || !BOX_FRUSTUM_INT.equals(target.name)
                || !hasField(target, "boxCuller", BOX_CULLER_DESC)) {
            return false;
        }
        if (target.interfaces.contains(BOX_FRUSTUM_ACCESS_INT)) {
            return false;
        }
        target.interfaces.add(BOX_FRUSTUM_ACCESS_INT);
        MethodNode getter = new MethodNode(ACC_PUBLIC, "stannum$getBoxCuller",
                "()Ljava/lang/Object;", null, null);
        getter.instructions.add(new VarInsnNode(ALOAD, 0));
        getter.instructions.add(new FieldInsnNode(GETFIELD, BOX_FRUSTUM_INT, "boxCuller", BOX_CULLER_DESC));
        getter.instructions.add(new InsnNode(ARETURN));
        getter.maxStack = 1;
        getter.maxLocals = 1;
        target.methods.add(getter);
        return true;
    }

    public static boolean patchAdvancedFrustum(ClassNode target) {
        if (target == null || !ADVANCED_FRUSTUM_INT.equals(target.name) || target.methods == null) {
            return false;
        }
        if (!hasField(target, "planes", VECTOR4F_ARR_DESC)
                || !hasField(target, "planeCount", "I")
                || !hasField(target, "boxCuller", BOX_CULLER_DESC)
                || !hasField(target, "shadowLightVectorFromOrigin", VECTOR3F_DESC)) {
            return false;
        }
        boolean modified = false;
        if (!target.interfaces.contains(ADV_FRUSTUM_ACCESS_INT)) {
            target.interfaces.add(ADV_FRUSTUM_ACCESS_INT);
            MethodNode getBox = new MethodNode(ACC_PUBLIC, "stannum$getBoxCuller",
                    "()Ljava/lang/Object;", null, null);
            getBox.instructions.add(new VarInsnNode(ALOAD, 0));
            getBox.instructions.add(new FieldInsnNode(GETFIELD, ADVANCED_FRUSTUM_INT, "boxCuller", BOX_CULLER_DESC));
            getBox.instructions.add(new InsnNode(ARETURN));
            getBox.maxStack = 1;
            getBox.maxLocals = 1;
            target.methods.add(getBox);

            MethodNode getLight = new MethodNode(ACC_PUBLIC, "stannum$getShadowLightVector",
                    "()" + VECTOR3F_DESC, null, null);
            getLight.instructions.add(new VarInsnNode(ALOAD, 0));
            getLight.instructions.add(new FieldInsnNode(GETFIELD, ADVANCED_FRUSTUM_INT,
                    "shadowLightVectorFromOrigin", VECTOR3F_DESC));
            getLight.instructions.add(new InsnNode(ARETURN));
            getLight.maxStack = 1;
            getLight.maxLocals = 1;
            target.methods.add(getLight);
            modified = true;
        }

        // Flat-packed testAab optimization (only when upstream MixinAdvancedShadowCullingFrustum.testAab matches).
        MethodNode ctor = findMethod(target, "<init>", ADV_CTOR_DESC);
        MethodNode testAab = findMethod(target, "testAab", TEST_AAB_DESC);
        if (ctor != null && testAab != null
                && !hasField(target, FIELD_PACKED_PLANES, "[F")
                && isUpstreamTestAab(testAab)) {
            target.fields.add(new FieldNode(ACC_PRIVATE | ACC_TRANSIENT, FIELD_PACKED_PLANES, "[F", null, null));
            target.fields.add(new FieldNode(ACC_PRIVATE | ACC_TRANSIENT, FIELD_PACKED_LEN, "I", null, null));
            target.fields.add(new FieldNode(ACC_PRIVATE | ACC_TRANSIENT, FIELD_BOX_MAX_DIST, "F", null, null));
            target.fields.add(new FieldNode(ACC_PRIVATE | ACC_TRANSIENT, FIELD_LAST_REJECT, "I", null, null));

            List<AbstractInsnNode> ctorReturns = new ArrayList<>();
            for (AbstractInsnNode insn : ctor.instructions) {
                if (insn.getOpcode() == RETURN) {
                    ctorReturns.add(insn);
                }
            }
            for (AbstractInsnNode ret : ctorReturns) {
                InsnList init = new InsnList();
                init.add(new VarInsnNode(ALOAD, 0));
                init.add(new VarInsnNode(ALOAD, 0));
                init.add(new FieldInsnNode(GETFIELD, ADVANCED_FRUSTUM_INT, "planes", VECTOR4F_ARR_DESC));
                init.add(new VarInsnNode(ALOAD, 0));
                init.add(new FieldInsnNode(GETFIELD, ADVANCED_FRUSTUM_INT, "planeCount", "I"));
                init.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INT, "packPlanes",
                        "(" + VECTOR4F_ARR_DESC + "I)[F", false));
                init.add(new FieldInsnNode(PUTFIELD, ADVANCED_FRUSTUM_INT, FIELD_PACKED_PLANES, "[F"));

                init.add(new VarInsnNode(ALOAD, 0));
                init.add(new VarInsnNode(ALOAD, 0));
                init.add(new FieldInsnNode(GETFIELD, ADVANCED_FRUSTUM_INT, "planeCount", "I"));
                init.add(new InsnNode(ICONST_2));
                init.add(new InsnNode(ISHL));
                init.add(new FieldInsnNode(PUTFIELD, ADVANCED_FRUSTUM_INT, FIELD_PACKED_LEN, "I"));

                init.add(new VarInsnNode(ALOAD, 0));
                init.add(new VarInsnNode(ALOAD, 0));
                init.add(new FieldInsnNode(GETFIELD, ADVANCED_FRUSTUM_INT, "boxCuller", BOX_CULLER_DESC));
                init.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INT, "extractExactBoxMaxDist",
                        "(Ljava/lang/Object;)F", false));
                init.add(new FieldInsnNode(PUTFIELD, ADVANCED_FRUSTUM_INT, FIELD_BOX_MAX_DIST, "F"));
                ctor.instructions.insertBefore(ret, init);
            }
            ctor.maxStack = Math.max(ctor.maxStack, 4);

            rewriteTestAab(testAab);
            modified = true;
        }
        return modified;
    }

    private static void rewriteTestAab(MethodNode testAab) {
        InsnList out = testAab.instructions;
        out.clear();
        if (testAab.localVariables != null) {
            testAab.localVariables.clear();
        }
        testAab.visibleLocalVariableAnnotations = null;
        testAab.invisibleLocalVariableAnnotations = null;

        // Params: 0=this, 1=minX, 2=minY, 3=minZ, 4=maxX, 5=maxY, 6=maxZ
        // Locals: 7=boxMaxDist (F), 8=packed ([F), 9=res (I)
        LabelNode checkFallbackBox = new LabelNode();
        LabelNode boxPassed = new LabelNode();
        LabelNode rejectFalse = new LabelNode();
        LabelNode fallbackPlanes = new LabelNode();
        LabelNode insideTrue = new LabelNode();

        // float maxDist = this.stannum$boxMaxDist;
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new FieldInsnNode(GETFIELD, ADVANCED_FRUSTUM_INT, FIELD_BOX_MAX_DIST, "F"));
        out.add(new VarInsnNode(FSTORE, 7));

        // if (maxDist >= 0.0f) { fast float box check } else { checkFallbackBox }
        out.add(new VarInsnNode(FLOAD, 7));
        out.add(new InsnNode(FCONST_0));
        out.add(new InsnNode(FCMPL));
        out.add(new JumpInsnNode(IFLT, checkFallbackBox));

        // maxX < -maxDist || minX > maxDist -> false
        out.add(new VarInsnNode(FLOAD, 4));
        out.add(new VarInsnNode(FLOAD, 7));
        out.add(new InsnNode(FNEG));
        out.add(new InsnNode(FCMPG));
        out.add(new JumpInsnNode(IFLT, rejectFalse));
        out.add(new VarInsnNode(FLOAD, 1));
        out.add(new VarInsnNode(FLOAD, 7));
        out.add(new InsnNode(FCMPL));
        out.add(new JumpInsnNode(IFGT, rejectFalse));

        // maxY < -maxDist || minY > maxDist -> false
        out.add(new VarInsnNode(FLOAD, 5));
        out.add(new VarInsnNode(FLOAD, 7));
        out.add(new InsnNode(FNEG));
        out.add(new InsnNode(FCMPG));
        out.add(new JumpInsnNode(IFLT, rejectFalse));
        out.add(new VarInsnNode(FLOAD, 2));
        out.add(new VarInsnNode(FLOAD, 7));
        out.add(new InsnNode(FCMPL));
        out.add(new JumpInsnNode(IFGT, rejectFalse));

        // maxZ < -maxDist || minZ > maxDist -> false
        out.add(new VarInsnNode(FLOAD, 6));
        out.add(new VarInsnNode(FLOAD, 7));
        out.add(new InsnNode(FNEG));
        out.add(new InsnNode(FCMPG));
        out.add(new JumpInsnNode(IFLT, rejectFalse));
        out.add(new VarInsnNode(FLOAD, 3));
        out.add(new VarInsnNode(FLOAD, 7));
        out.add(new InsnNode(FCMPL));
        out.add(new JumpInsnNode(IFGT, rejectFalse));
        out.add(new JumpInsnNode(GOTO, boxPassed));

        // checkFallbackBox: if (maxDist == -1.0f && boxCuller != null && boxCuller.isCulledSodium(...)) return false;
        out.add(checkFallbackBox);
        out.add(new FrameNode(F_APPEND, 1, new Object[]{FLOAT}, 0, null));
        out.add(new VarInsnNode(FLOAD, 7));
        out.add(new LdcInsnNode(ShadowGraphReuseCompat.BOX_DIST_FALLBACK));
        out.add(new InsnNode(FCMPL));
        out.add(new JumpInsnNode(IFNE, boxPassed));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new FieldInsnNode(GETFIELD, ADVANCED_FRUSTUM_INT, "boxCuller", BOX_CULLER_DESC));
        out.add(new JumpInsnNode(IFNULL, boxPassed));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new FieldInsnNode(GETFIELD, ADVANCED_FRUSTUM_INT, "boxCuller", BOX_CULLER_DESC));
        for (int i = 1; i <= 6; i++) {
            out.add(new VarInsnNode(FLOAD, i));
            out.add(new InsnNode(F2D));
        }
        out.add(new MethodInsnNode(INVOKEVIRTUAL, BOX_CULLER_INT, "isCulledSodium", "(DDDDDD)Z", false));
        out.add(new JumpInsnNode(IFNE, rejectFalse));

        // boxPassed:
        out.add(boxPassed);
        out.add(new FrameNode(F_SAME, 0, null, 0, null));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new FieldInsnNode(GETFIELD, ADVANCED_FRUSTUM_INT, FIELD_PACKED_PLANES, "[F"));
        out.add(new VarInsnNode(ASTORE, 8));
        out.add(new VarInsnNode(ALOAD, 8));
        out.add(new JumpInsnNode(IFNULL, fallbackPlanes));

        // int res = ShadowGraphReuseCompat.testPackedPlanes(packed, packedLen, lastReject, minX..maxZ);
        out.add(new VarInsnNode(ALOAD, 8));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new FieldInsnNode(GETFIELD, ADVANCED_FRUSTUM_INT, FIELD_PACKED_LEN, "I"));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new FieldInsnNode(GETFIELD, ADVANCED_FRUSTUM_INT, FIELD_LAST_REJECT, "I"));
        for (int i = 1; i <= 6; i++) {
            out.add(new VarInsnNode(FLOAD, i));
        }
        out.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INT, "testPackedPlanes",
                "([FIIFFFFFF)I", false));
        out.add(new VarInsnNode(ISTORE, 9));
        out.add(new VarInsnNode(ILOAD, 9));
        out.add(new JumpInsnNode(IFLT, insideTrue));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new VarInsnNode(ILOAD, 9));
        out.add(new FieldInsnNode(PUTFIELD, ADVANCED_FRUSTUM_INT, FIELD_LAST_REJECT, "I"));
        out.add(new InsnNode(ICONST_0));
        out.add(new InsnNode(IRETURN));

        // insideTrue:
        out.add(insideTrue);
        out.add(new FrameNode(F_APPEND, 2, new Object[]{"[F", INTEGER}, 0, null));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new InsnNode(ICONST_0));
        out.add(new FieldInsnNode(PUTFIELD, ADVANCED_FRUSTUM_INT, FIELD_LAST_REJECT, "I"));
        out.add(new InsnNode(ICONST_1));
        out.add(new InsnNode(IRETURN));

        // fallbackPlanes:
        out.add(fallbackPlanes);
        out.add(new FrameNode(F_CHOP, 1, null, 0, null));
        out.add(new VarInsnNode(ALOAD, 0));
        for (int i = 1; i <= 6; i++) {
            out.add(new VarInsnNode(FLOAD, i));
        }
        out.add(new MethodInsnNode(INVOKEVIRTUAL, ADVANCED_FRUSTUM_INT, "checkCornerVisibility", "(FFFFFF)I", false));
        out.add(new JumpInsnNode(IFLE, rejectFalse));
        out.add(new InsnNode(ICONST_1));
        out.add(new InsnNode(IRETURN));

        // rejectFalse:
        out.add(rejectFalse);
        out.add(new FrameNode(F_CHOP, 1, null, 0, null));
        out.add(new InsnNode(ICONST_0));
        out.add(new InsnNode(IRETURN));

        testAab.maxStack = 13;
        testAab.maxLocals = 10;
    }

    private static boolean isOriginalGetRenderList(MethodNode method) {
        if (!"getRenderList".equals(method.name) || !("()" + CHUNK_RENDER_LIST_DESC).equals(method.desc)
                || !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        return body.code().length == 3
                && body.matches(0, List.of(
                variable(ALOAD, 0),
                member(GETFIELD, RENDER_REGION_INT, "renderList", CHUNK_RENDER_LIST_DESC),
                opcode(ARETURN)));
    }

    private static boolean isUpstreamTestAab(MethodNode method) {
        if (!"testAab".equals(method.name) || !TEST_AAB_DESC.equals(method.desc)
                || !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();
        if (code.length != 32) {
            return false;
        }
        boolean matchedOwner = false;
        for (String owner : new String[]{
                ADVANCED_FRUSTUM_INT,
                IRIS_FRUSTUM_MIXIN.replace('.', '/')
        }) {
            if (body.matches(0, List.of(
                    variable(ALOAD, 0),
                    member(GETFIELD, owner, "boxCuller", BOX_CULLER_DESC),
                    opcode(IFNULL)))
                    && body.jumpsTo(2, 19)
                    && body.matches(3, List.of(
                    variable(ALOAD, 0),
                    member(GETFIELD, owner, "boxCuller", BOX_CULLER_DESC),
                    variable(FLOAD, 1), opcode(F2D),
                    variable(FLOAD, 2), opcode(F2D),
                    variable(FLOAD, 3), opcode(F2D),
                    variable(FLOAD, 4), opcode(F2D),
                    variable(FLOAD, 5), opcode(F2D),
                    variable(FLOAD, 6), opcode(F2D),
                    member(INVOKEVIRTUAL, BOX_CULLER_INT, "isCulledSodium", "(DDDDDD)Z"),
                    opcode(IFNE)))
                    && body.jumpsTo(18, 30)
                    && body.matches(19, List.of(
                    variable(ALOAD, 0),
                    variable(FLOAD, 1),
                    variable(FLOAD, 2),
                    variable(FLOAD, 3),
                    variable(FLOAD, 4),
                    variable(FLOAD, 5),
                    variable(FLOAD, 6),
                    member(INVOKEVIRTUAL, owner, "checkCornerVisibility", "(FFFFFF)I"),
                    opcode(IFLE)))
                    && body.jumpsTo(27, 30)
                    && body.matches(28, List.of(opcode(ICONST_1), opcode(GOTO)))
                    && body.jumpsTo(29, 31)
                    && body.matches(30, List.of(opcode(ICONST_0)))
                    && body.matches(31, List.of(opcode(IRETURN)))) {
                matchedOwner = true;
                break;
            }
        }
        return matchedOwner;
    }

    private static void prependEpochBump(MethodNode method) {
        InsnList bump = new InsnList();
        appendEpochBump(bump);
        method.instructions.insert(bump);
        method.maxStack = Math.max(method.maxStack, 4);
    }

    private static void appendEpochBump(InsnList list) {
        list.add(new VarInsnNode(ALOAD, 0));
        list.add(new InsnNode(DUP));
        list.add(new FieldInsnNode(GETFIELD, SECTION_MANAGER_INT, FIELD_EPOCH, "J"));
        list.add(new InsnNode(LCONST_1));
        list.add(new InsnNode(LADD));
        list.add(new FieldInsnNode(PUTFIELD, SECTION_MANAGER_INT, FIELD_EPOCH, "J"));
    }

    private static FrameNode sameEntryFrame(MethodNode method, Object[] entryLocals) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof FrameNode frame) {
                if (frame.type == F_NEW) {
                    return new FrameNode(F_NEW, entryLocals.length, entryLocals, 0, null);
                }
                break;
            }
        }
        return new FrameNode(F_SAME, 0, null, 0, null);
    }

    private static boolean hasField(ClassNode node, String name, String desc) {
        if (node.fields == null) {
            return false;
        }
        for (FieldNode field : node.fields) {
            if (name.equals(field.name) && desc.equals(field.desc)) {
                return true;
            }
        }
        return false;
    }

    private static MethodNode findMethod(ClassNode node, String name, String desc) {
        if (node.methods == null) {
            return null;
        }
        for (MethodNode method : node.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }
}
