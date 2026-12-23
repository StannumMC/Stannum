package io.github.stannummc.stannum.engine.terrain;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.compat.embeddium.AdaptiveTerrainQueue;
import io.github.stannummc.stannum.compat.embeddium.TerrainFastQueue;
import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import io.github.stannummc.stannum.engine.NativeKernelPatcher;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static org.objectweb.asm.Opcodes.*;

public final class TerrainQueuePatcher {
    public static final String PROPERTY = "stannum.adaptiveTerrainQueue";
    private static final String BASE = "me/jellysquid/mods/sodium/client/";
    private static final String QUEUE_OUTER = BASE + "util/collections/DoubleBufferedQueue";
    private static final String QUEUE = QUEUE_OUTER + "$QueueImpl";
    private static final String READER = BASE + "util/collections/ReadQueue";
    private static final String WRITER = BASE + "util/collections/WriteQueue";
    private static final String CULLER = BASE + "render/chunk/occlusion/OcclusionCuller";
    private static final String DISTANCE_HOLDER = CULLER + "$DistanceFilterHolder";
    private static final String DISTANCE_FILTER =
            "org/embeddedt/embeddium/api/render/chunk/RenderSectionDistanceFilter";
    private static final String VISITOR = CULLER + "$Visitor";
    private static final String VIS_ENCODING = BASE + "render/chunk/occlusion/VisibilityEncoding";
    private static final String VIEWPORT = BASE + "render/viewport/Viewport";
    private static final String SECTION = BASE + "render/chunk/RenderSection";
    private static final String SECTION_POS = "net/minecraft/core/SectionPos";
    private static final String ADAPTIVE = AdaptiveTerrainQueue.class.getName().replace('.', '/');
    private static final String FAST_QUEUE = TerrainFastQueue.class.getName().replace('.', '/');
    private static final String FAST_QUEUE_STATE = TerrainFastQueue.State.class.getName().replace('.', '/');
    private static final String VISIT = "(L" + WRITER + ";L" + SECTION + ";II)V";
    private static final String PROCESS_QUEUE_DESC =
            "(L" + VISITOR + ";L" + VIEWPORT + ";FZIL" + READER + ";L" + WRITER + ";)V";
    private static final String HOISTED_QUEUE_DESC =
            "(L" + VISITOR + ";L" + VIEWPORT + ";FIL" + FAST_QUEUE + ";L" + FAST_QUEUE + ";II)Z";
    private static final String FLEROVIUM_ANGLE_METHOD = "flerovium$processVisibilityByAngleOcculusion";
    private static final String FLEROVIUM_ANGLE_DESC = "(L" + VIEWPORT + ";L" + SECTION + ";J)J";
    private static final String HOISTED_WITH_INCOMING = "stannum$processQueueWithIncoming";
    private static final String HOISTED_NO_INCOMING = "stannum$processQueueNoIncoming";
    private static final String INTEGER = "(I)V";
    private static final int MIN_WAVE_SECTIONS = 8;
    private static final String DEQUEUE_BODY = "7fc7127dabdf2e15720b3627c58ff76e1e4d4cba34a437a18ef2f38b60f2449b";
    private static final String VISIT_NEIGHBORS_BODY = "6146c8ce307d8ae1c372f6be6fe5403a4a7ed9baeac55453b1d92c09fb0c2fdb";
    private static final String VISIT_NODE_BODY = "0c73bddf303b805c18055a2faf43d22a26d4b4fb54e88b61fada95f68ec98f87";
    private static final String OUTWARD_BODY = "601924ed783119c9d98ae35097d2920bb076341136ce430b7b71acee5b28d3ee";
    private static final String EMBEDDIUM_PROCESS_BODY = "40e803f9943957d457352308c6f408ebd935ef9d362eba1c3cceeb79ae2c8963";
    private static final String FLEROVIUM_PROCESS_BODY = "f8867a9c031b7776531f636f5a91eda069c51df72116d781143855cc2cc60c85";
    private static final String SECTION_VISIBLE_BODY = "16a0424de5d920261b5bd190acbbd6732ffc733679170f082f2e898aba6e5b8b";
    private static final String DISTANCE_BODY = "653dbad18b3c144872c2aa1aa80af294e72bd9e33300d0101462213a89ae828a";
    private static final String NEAREST_BODY = "540f25d1f688a50f7301e6acfd30051c4699681becc5afb6924d85a7dabb9ce3";

    private static final String[] ADJ_FIELDS = {
            "adjacentDown", "adjacentUp", "adjacentNorth", "adjacentSouth", "adjacentWest", "adjacentEast"
    };
    private static final int[] OPP_BITS = { 2, 1, 8, 4, 32, 16 };

    private enum ProcessQueueKind {
        NONE,
        VANILLA,
        FLEROVIUM
    }

    private TerrainQueuePatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        String queueDot = QUEUE.replace('/', '.');
        String cullerDot = CULLER.replace('/', '.');
        String sectionDot = SECTION.replace('/', '.');
        String sectionFieldDesc = "L" + SECTION + ";";
        return probe.resolveMethod(queueDot, "enqueue", "(Ljava/lang/Object;)V",
                method -> checkedResize(method) != null) != null
                && probe.resolveMethod(queueDot, "grow", INTEGER, TerrainQueuePatcher::geometricGrow) != null
                && probe.resolveMethod(queueDot, "resize", INTEGER, TerrainQueuePatcher::resizesArray) != null
                && probe.hasField(queueDot, "elements", "[Ljava/lang/Object;")
                && probe.hasField(queueDot, "readIndex", "I")
                && probe.hasField(queueDot, "writeIndex", "I")
                && probe.resolveMethod(cullerDot, "visitNeighbors", VISIT,
                method -> reservation(method) != null) != null
                && probe.hasField(sectionDot, "adjacentDown", sectionFieldDesc)
                && probe.hasField(sectionDot, "adjacentUp", sectionFieldDesc)
                && probe.hasField(sectionDot, "adjacentNorth", sectionFieldDesc)
                && probe.hasField(sectionDot, "adjacentSouth", sectionFieldDesc)
                && probe.hasField(sectionDot, "adjacentWest", sectionFieldDesc)
                && probe.hasField(sectionDot, "adjacentEast", sectionFieldDesc)
                && probe.hasMethod(sectionDot, "getLastVisibleFrame", "()I")
                && probe.hasMethod(sectionDot, "setLastVisibleFrame", INTEGER)
                && probe.hasMethod(sectionDot, "setIncomingDirections", INTEGER)
                && probe.hasMethod(sectionDot, "addIncomingDirections", INTEGER);
    }

    public static boolean patchQueue(ClassNode target) {
        try {
            if (target == null || !QUEUE.equals(target.name) || (target.access & ACC_FINAL) == 0
                    || target.interfaces.contains(ADAPTIVE)
                    || !matchesBody(target, "dequeue", "()Ljava/lang/Object;", DEQUEUE_BODY)
                    || target.methods.stream().noneMatch(TerrainQueuePatcher::geometricGrow)
                    || target.methods.stream().noneMatch(TerrainQueuePatcher::growthSize)
                    || target.methods.stream().noneMatch(TerrainQueuePatcher::resizesArray)) return false;
            for (MethodNode method : target.methods) {
                MethodInsnNode resize = checkedResize(method);
                if (resize != null) {
                    resize.name = "grow";
                    target.interfaces.add(ADAPTIVE);
                    return true;
                }
            }
            return false;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("embeddium:TerrainQueuePatcher.patchQueue",
                    target == null ? QUEUE : target.name, failure);
            return false;
        }
    }

    public static boolean patchCuller(ClassNode target) {
        try {
            if (target == null || !CULLER.equals(target.name)) return false;
            boolean patchedNeighbors = false;
            for (MethodNode method : target.methods) {
                var code = reservation(method);
                if (code == null) continue;
                LabelNode append = new LabelNode();
                InsnList guard = new InsnList();
                // Only skip ensureCapacity(6) when the queue actually has geometric growth installed.
                guard.add(new VarInsnNode(ALOAD, 0));
                guard.add(new TypeInsnNode(INSTANCEOF, ADAPTIVE));
                guard.add(new JumpInsnNode(IFNE, append));
                boolean originalNeighbors = matchesBody(target, "visitNeighbors", VISIT, VISIT_NEIGHBORS_BODY);
                method.instructions.insertBefore(code[8], guard);
                method.instructions.insert(code[10], append);
                method.maxStack = Math.max(method.maxStack, 4);
                if (originalNeighbors
                        && matchesBody(target, "visitNode", VISIT, VISIT_NODE_BODY)
                        && matchesBody(target, "getOutwardDirections",
                                "(L" + SECTION_POS + ";L" + SECTION + ";)I", OUTWARD_BODY)) {
                    patchProcessQueue(target);
                }
                patchedNeighbors = true;
                break;
            }
            return patchedNeighbors;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("embeddium:TerrainQueuePatcher.patchCuller",
                    target == null ? CULLER : target.name, failure);
            return false;
        }
    }

    /**
     * Patches {@code OcclusionCuller.processQueue} (supporting both vanilla Embeddium and Flerovium's
     * {@code @Overwrite} angle-occlusion variant) to hoist read/write array + index + camera origin
     * state once per wave. An upstream failure is rethrown after publishing the queue indices.
     */
    private static void patchProcessQueue(ClassNode target) {
        try {
            if (findMethod(target, HOISTED_WITH_INCOMING, HOISTED_QUEUE_DESC) != null) {
                return;
            }
            MethodNode processQueue = findMethod(target, "processQueue", PROCESS_QUEUE_DESC);
            ProcessQueueKind kind = classifyProcessQueue(target, processQueue);
            if (kind == ProcessQueueKind.NONE) {
                return;
            }
            boolean flerovium = kind == ProcessQueueKind.FLEROVIUM;
            boolean hasDefaultFilter = matchesBody(target, "isSectionVisible",
                    "(L" + SECTION + ";L" + VIEWPORT + ";F)Z", SECTION_VISIBLE_BODY)
                    && matchesBody(target, "isWithinRenderDistance",
                    "(L" + BASE + "render/viewport/CameraTransform;L" + SECTION + ";F)Z", DISTANCE_BODY)
                    && matchesBody(target, "nearestToZero", "(II)I", NEAREST_BODY);
            target.methods.add(buildHoistedProcessQueue(true, flerovium, hasDefaultFilter));
            target.methods.add(buildHoistedProcessQueue(false, flerovium, hasDefaultFilter));

            LabelNode checkNoIncoming = new LabelNode();
            LabelNode fallback = new LabelNode();
            InsnList head = new InsnList();
            // if (readQueue instanceof TerrainFastQueue && writeQueue instanceof TerrainFastQueue)
            head.add(new VarInsnNode(ALOAD, 5));
            head.add(new TypeInsnNode(INSTANCEOF, FAST_QUEUE));
            head.add(new JumpInsnNode(IFEQ, fallback));
            head.add(new VarInsnNode(ALOAD, 6));
            head.add(new TypeInsnNode(INSTANCEOF, FAST_QUEUE));
            head.add(new JumpInsnNode(IFEQ, fallback));
            head.add(new VarInsnNode(ALOAD, 5));
            head.add(new TypeInsnNode(INSTANCEOF, ADAPTIVE));
            head.add(new JumpInsnNode(IFEQ, fallback));
            head.add(new VarInsnNode(ALOAD, 6));
            head.add(new TypeInsnNode(INSTANCEOF, ADAPTIVE));
            head.add(new JumpInsnNode(IFEQ, fallback));

            // Small waves stay in the original loop. Larger waves reuse the indices read here.
            int endIndexSlot = processQueue.maxLocals;
            int firstIndexSlot = endIndexSlot + 1;
            head.add(new VarInsnNode(ALOAD, 5));
            head.add(new TypeInsnNode(CHECKCAST, FAST_QUEUE));
            head.add(new MethodInsnNode(INVOKEINTERFACE, FAST_QUEUE, "stannum$writeIndex", "()I", true));
            head.add(new InsnNode(DUP));
            head.add(new VarInsnNode(ISTORE, endIndexSlot));
            head.add(new VarInsnNode(ALOAD, 5));
            head.add(new TypeInsnNode(CHECKCAST, FAST_QUEUE));
            head.add(new MethodInsnNode(INVOKEINTERFACE, FAST_QUEUE, "stannum$readIndex", "()I", true));
            head.add(new InsnNode(DUP));
            head.add(new VarInsnNode(ISTORE, firstIndexSlot));
            head.add(new InsnNode(ISUB));
            head.add(new IntInsnNode(BIPUSH, MIN_WAVE_SECTIONS));
            head.add(new JumpInsnNode(IF_ICMPLT, fallback));

            // if (useOcclusionCulling) { ... } else { ... }
            head.add(new VarInsnNode(ILOAD, 3));
            head.add(new JumpInsnNode(IFEQ, checkNoIncoming));
            head.add(new MethodInsnNode(INVOKESTATIC, FAST_QUEUE_STATE, "isWithIncomingEnabled", "()Z", false));
            head.add(new JumpInsnNode(IFEQ, fallback));
            head.add(new VarInsnNode(ALOAD, 0));
            head.add(new VarInsnNode(ALOAD, 1));
            head.add(new VarInsnNode(FLOAD, 2));
            head.add(new VarInsnNode(ILOAD, 4));
            head.add(new VarInsnNode(ALOAD, 5));
            head.add(new TypeInsnNode(CHECKCAST, FAST_QUEUE));
            head.add(new VarInsnNode(ALOAD, 6));
            head.add(new TypeInsnNode(CHECKCAST, FAST_QUEUE));
            head.add(new VarInsnNode(ILOAD, endIndexSlot));
            head.add(new VarInsnNode(ILOAD, firstIndexSlot));
            head.add(new MethodInsnNode(INVOKESTATIC, CULLER, HOISTED_WITH_INCOMING, HOISTED_QUEUE_DESC, false));
            head.add(new JumpInsnNode(IFEQ, fallback));
            head.add(new InsnNode(RETURN));

            head.add(checkNoIncoming);
            head.add(new MethodInsnNode(INVOKESTATIC, FAST_QUEUE_STATE, "isNoIncomingEnabled", "()Z", false));
            head.add(new JumpInsnNode(IFEQ, fallback));
            head.add(new VarInsnNode(ALOAD, 0));
            head.add(new VarInsnNode(ALOAD, 1));
            head.add(new VarInsnNode(FLOAD, 2));
            head.add(new VarInsnNode(ILOAD, 4));
            head.add(new VarInsnNode(ALOAD, 5));
            head.add(new TypeInsnNode(CHECKCAST, FAST_QUEUE));
            head.add(new VarInsnNode(ALOAD, 6));
            head.add(new TypeInsnNode(CHECKCAST, FAST_QUEUE));
            head.add(new VarInsnNode(ILOAD, endIndexSlot));
            head.add(new VarInsnNode(ILOAD, firstIndexSlot));
            head.add(new MethodInsnNode(INVOKESTATIC, CULLER, HOISTED_NO_INCOMING, HOISTED_QUEUE_DESC, false));
            head.add(new JumpInsnNode(IFEQ, fallback));
            head.add(new InsnNode(RETURN));

            head.add(fallback);
            stripFrames(processQueue);
            processQueue.instructions.insert(head);
            processQueue.maxStack = Math.max(processQueue.maxStack, 8);
            processQueue.maxLocals = firstIndexSlot + 1;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("embeddium:TerrainQueuePatcher.patchProcessQueue",
                    target == null ? CULLER : target.name, failure);
        }
    }

    private static boolean matchesBody(ClassNode target, String name, String desc, String shape) {
        MethodNode method = findMethod(target, name, desc);
        return method != null && method.tryCatchBlocks.isEmpty() && shape.equals(NativeKernelPatcher.shape(target, method));
    }

    private static MethodNode buildHoistedProcessQueue(boolean withIncoming, boolean flerovium, boolean hasDefaultFilter) {
        MethodNode m = new MethodNode(
                ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC,
                withIncoming ? HOISTED_WITH_INCOMING : HOISTED_NO_INCOMING,
                HOISTED_QUEUE_DESC,
                null,
                null);
        InsnList out = m.instructions;

        // Copy inputEnd to slot 8 before reusing slot 6 for the read array. Slot 7 is the read cursor.
        // Locals: 6=readElems, 7=r, 8=rEnd, 9=writeElems, 10=w, 11=wLimit,
        //         12=originX, 13=originY, 14=originZ, 15=section, 16=outgoing,
        //         17=adj, 18=visible, 19=caught, 20=safeBoxChunks, 21=outwardHint
        LabelNode waveStart = new LabelNode();
        LabelNode waveEnd = new LabelNode();
        LabelNode waveFailure = new LabelNode();
        LabelNode loop = new LabelNode();
        LabelNode loopEnd = new LabelNode();
        LabelNode hasCap = new LabelNode();
        LabelNode customFilter = new LabelNode();
        LabelNode filterReady = new LabelNode();

        out.add(new VarInsnNode(ILOAD, 6));
        out.add(new VarInsnNode(ISTORE, 8));
        // Compute inscribed-cube safeBoxChunks when using Embeddium's default cylinder distance filter;
        // if any mod replaced DistanceFilterHolder.INSTANCE (or on forks without DistanceFilterHolder),
        // set safeBoxChunks = -1 so every section runs exact OcclusionCuller.isSectionVisible while
        // keeping the hoisted queue fast path!
        if (hasDefaultFilter) {
            out.add(new FieldInsnNode(GETSTATIC, DISTANCE_HOLDER, "INSTANCE", "L" + DISTANCE_FILTER + ";"));
            out.add(new FieldInsnNode(GETSTATIC, DISTANCE_FILTER, "DEFAULT", "L" + DISTANCE_FILTER + ";"));
            out.add(new JumpInsnNode(IF_ACMPNE, customFilter));
            out.add(new VarInsnNode(FLOAD, 2));
            out.add(new MethodInsnNode(INVOKESTATIC, FAST_QUEUE, "computeSafeBoxChunks", "(F)I", true));
            out.add(new JumpInsnNode(GOTO, filterReady));
            out.add(customFilter);
            out.add(new InsnNode(ICONST_M1));
            out.add(filterReady);
            out.add(new VarInsnNode(ISTORE, 20));
        } else {
            out.add(new InsnNode(ICONST_M1));
            out.add(new VarInsnNode(ISTORE, 20));
        }

        // Both queues have been checked against the final QueueImpl layout.
        out.add(new VarInsnNode(ALOAD, 4));
        out.add(new MethodInsnNode(INVOKEINTERFACE, FAST_QUEUE, "stannum$elements", "()[Ljava/lang/Object;", true));
        out.add(new VarInsnNode(ASTORE, 6));
        out.add(new VarInsnNode(ALOAD, 5));
        out.add(new MethodInsnNode(INVOKEINTERFACE, FAST_QUEUE, "stannum$elements", "()[Ljava/lang/Object;", true));
        out.add(new VarInsnNode(ASTORE, 9));
        out.add(new VarInsnNode(ALOAD, 5));
        out.add(new MethodInsnNode(INVOKEINTERFACE, FAST_QUEUE, "stannum$writeIndex", "()I", true));
        out.add(new VarInsnNode(ISTORE, 10));

        // wLimit = writeElems.length - 6
        out.add(new VarInsnNode(ALOAD, 9));
        out.add(new InsnNode(ARRAYLENGTH));
        out.add(new IntInsnNode(BIPUSH, 6));
        out.add(new InsnNode(ISUB));
        out.add(new VarInsnNode(ISTORE, 11));

        // Hoist camera SectionPos coords into registers 12/13/14 (temporarily holding SectionPos in local 15).
        out.add(new VarInsnNode(ALOAD, 1));
        out.add(new MethodInsnNode(INVOKEVIRTUAL, VIEWPORT, "getChunkCoord", "()L" + SECTION_POS + ";", false));
        out.add(new VarInsnNode(ASTORE, 15));
        out.add(new VarInsnNode(ALOAD, 15));
        out.add(new MethodInsnNode(INVOKEVIRTUAL, SECTION_POS, "m_123341_", "()I", false));
        out.add(new VarInsnNode(ISTORE, 12));
        out.add(new VarInsnNode(ALOAD, 15));
        out.add(new MethodInsnNode(INVOKEVIRTUAL, SECTION_POS, "m_123342_", "()I", false));
        out.add(new VarInsnNode(ISTORE, 13));
        out.add(new VarInsnNode(ALOAD, 15));
        out.add(new MethodInsnNode(INVOKEVIRTUAL, SECTION_POS, "m_123343_", "()I", false));
        out.add(new VarInsnNode(ISTORE, 14));

        out.add(waveStart);
        out.add(loop);
        out.add(new VarInsnNode(ILOAD, 7));
        out.add(new VarInsnNode(ILOAD, 8));
        out.add(new JumpInsnNode(IF_ICMPGE, loopEnd));

        // Dequeue matching upstream readQueue.dequeue() semantics (r advances before visibility/visit).
        out.add(new VarInsnNode(ALOAD, 6));
        out.add(new VarInsnNode(ILOAD, 7));
        out.add(new IincInsnNode(7, 1));
        out.add(new InsnNode(AALOAD));
        out.add(new TypeInsnNode(CHECKCAST, SECTION));
        out.add(new VarInsnNode(ASTORE, 15));
        out.add(new VarInsnNode(ALOAD, 15));
        out.add(new JumpInsnNode(IFNULL, loopEnd));

        // Fused inscribed-box check + outward mask: >= 0 means guaranteed inside default distance AND
        // local 21 already holds exact outwardDirections; < 0 falls back to full isSectionVisible.
        out.add(new VarInsnNode(ILOAD, 12));
        out.add(new VarInsnNode(ILOAD, 13));
        out.add(new VarInsnNode(ILOAD, 14));
        out.add(new VarInsnNode(ILOAD, 20));
        out.add(new VarInsnNode(ALOAD, 15));
        out.add(new MethodInsnNode(INVOKESTATIC, FAST_QUEUE, "outwardIfInsideSafeBox",
                "(IIIIL" + SECTION + ";)I", true));
        out.add(new VarInsnNode(ISTORE, 21));

        LabelNode slowVisibility = new LabelNode();
        LabelNode visChecked = new LabelNode();
        out.add(new VarInsnNode(ILOAD, 21));
        out.add(new JumpInsnNode(IFLT, slowVisibility));
        out.add(new VarInsnNode(ALOAD, 1));
        out.add(new VarInsnNode(ALOAD, 15));
        out.add(new MethodInsnNode(INVOKESTATIC, CULLER, "isWithinFrustum",
                "(L" + VIEWPORT + ";L" + SECTION + ";)Z", false));
        out.add(new JumpInsnNode(GOTO, visChecked));
        out.add(slowVisibility);
        out.add(new VarInsnNode(ALOAD, 15));
        out.add(new VarInsnNode(ALOAD, 1));
        out.add(new VarInsnNode(FLOAD, 2));
        out.add(new MethodInsnNode(INVOKESTATIC, CULLER, "isSectionVisible",
                "(L" + SECTION + ";L" + VIEWPORT + ";F)Z", false));
        out.add(visChecked);

        if (flerovium) {
            out.add(new JumpInsnNode(IFEQ, loop));
            out.add(new VarInsnNode(ALOAD, 0));
            out.add(new VarInsnNode(ALOAD, 15));
            out.add(new InsnNode(ICONST_1));
            out.add(new MethodInsnNode(INVOKEINTERFACE, VISITOR, "visit", "(L" + SECTION + ";Z)V", true));
        } else {
            out.add(new VarInsnNode(ISTORE, 18));
            out.add(new VarInsnNode(ALOAD, 0));
            out.add(new VarInsnNode(ALOAD, 15));
            out.add(new VarInsnNode(ILOAD, 18));
            out.add(new MethodInsnNode(INVOKEINTERFACE, VISITOR, "visit", "(L" + SECTION + ";Z)V", true));
            out.add(new VarInsnNode(ILOAD, 18));
            out.add(new JumpInsnNode(IFEQ, loop));
        }
        // Reuse the outgoing mask from the distance check when available.
        LabelNode haveOutward = new LabelNode();
        out.add(new VarInsnNode(ILOAD, 21));
        out.add(new JumpInsnNode(IFGE, haveOutward));
        out.add(new VarInsnNode(ILOAD, 12));
        out.add(new VarInsnNode(ILOAD, 13));
        out.add(new VarInsnNode(ILOAD, 14));
        out.add(new VarInsnNode(ALOAD, 15));
        out.add(new MethodInsnNode(INVOKESTATIC, FAST_QUEUE, "outwardDirections",
                "(IIIL" + SECTION + ";)I", true));
        out.add(new VarInsnNode(ISTORE, 21));
        out.add(haveOutward);

        if (withIncoming) {
            if (flerovium) {
                out.add(new VarInsnNode(ALOAD, 1));
                out.add(new VarInsnNode(ALOAD, 15));
                out.add(new VarInsnNode(ALOAD, 15));
                out.add(new MethodInsnNode(INVOKEVIRTUAL, SECTION, "getVisibilityData", "()J", false));
                out.add(new MethodInsnNode(INVOKESTATIC, CULLER, FLEROVIUM_ANGLE_METHOD, FLEROVIUM_ANGLE_DESC, false));
            } else {
                out.add(new VarInsnNode(ALOAD, 15));
                out.add(new MethodInsnNode(INVOKEVIRTUAL, SECTION, "getVisibilityData", "()J", false));
            }
            out.add(new VarInsnNode(ALOAD, 15));
            out.add(new MethodInsnNode(INVOKEVIRTUAL, SECTION, "getIncomingDirections", "()I", false));
            out.add(new MethodInsnNode(INVOKESTATIC, VIS_ENCODING, "getConnections", "(JI)I", false));
            out.add(new VarInsnNode(ILOAD, 21));
            out.add(new InsnNode(IAND));
            out.add(new VarInsnNode(ALOAD, 15));
            out.add(new MethodInsnNode(INVOKEVIRTUAL, SECTION, "getAdjacentMask", "()I", false));
            out.add(new InsnNode(IAND));
            out.add(new InsnNode(DUP));
            out.add(new VarInsnNode(ISTORE, 16));
            out.add(new JumpInsnNode(IFEQ, loop));
        } else {
            out.add(new VarInsnNode(ILOAD, 21));
            out.add(new VarInsnNode(ALOAD, 15));
            out.add(new MethodInsnNode(INVOKEVIRTUAL, SECTION, "getAdjacentMask", "()I", false));
            out.add(new InsnNode(IAND));
            out.add(new InsnNode(DUP));
            out.add(new VarInsnNode(ISTORE, 16));
            out.add(new JumpInsnNode(IFEQ, loop));
        }

        // Grow before changing any neighbors of this section.
        out.add(new VarInsnNode(ILOAD, 10));
        out.add(new VarInsnNode(ILOAD, 11));
        out.add(new JumpInsnNode(IF_ICMPLE, hasCap));
        out.add(new VarInsnNode(ALOAD, 5));
        out.add(new VarInsnNode(ILOAD, 10));
        out.add(new MethodInsnNode(INVOKEINTERFACE, FAST_QUEUE, "stannum$setWriteIndex", "(I)V", true));
        out.add(new VarInsnNode(ALOAD, 5));
        out.add(new VarInsnNode(ILOAD, 10));
        out.add(new IntInsnNode(BIPUSH, 6));
        out.add(new InsnNode(IADD));
        out.add(new MethodInsnNode(INVOKEINTERFACE, FAST_QUEUE, "stannum$growAndGetElements",
                "(I)[Ljava/lang/Object;", true));
        out.add(new InsnNode(DUP));
        out.add(new VarInsnNode(ASTORE, 9));
        out.add(new InsnNode(ARRAYLENGTH));
        out.add(new IntInsnNode(BIPUSH, 6));
        out.add(new InsnNode(ISUB));
        out.add(new VarInsnNode(ISTORE, 11));
        out.add(hasCap);

        // Unrolled 6-direction enqueue straight into register-cached writeElems[w++]!
        // The adjacent mask guarantees each selected adjacent field is non-null.
        String sectionDesc = "L" + SECTION + ";";
        for (int dir = 0; dir < 6; dir++) {
            int bit = 1 << dir;
            int opp = OPP_BITS[dir];
            LabelNode nextDir = new LabelNode();
            out.add(new VarInsnNode(ILOAD, 16));
            pushInt(out, bit);
            out.add(new InsnNode(IAND));
            out.add(new JumpInsnNode(IFEQ, nextDir));
            out.add(new VarInsnNode(ALOAD, 15));
            out.add(new FieldInsnNode(GETFIELD, SECTION, ADJ_FIELDS[dir], sectionDesc));
            out.add(new VarInsnNode(ASTORE, 17));

            if (withIncoming) {
                LabelNode firstVisit = new LabelNode();
                out.add(new VarInsnNode(ALOAD, 17));
                out.add(new MethodInsnNode(INVOKEVIRTUAL, SECTION, "getLastVisibleFrame", "()I", false));
                out.add(new VarInsnNode(ILOAD, 3));
                out.add(new JumpInsnNode(IF_ICMPNE, firstVisit));
                out.add(new VarInsnNode(ALOAD, 17));
                pushInt(out, opp);
                out.add(new MethodInsnNode(INVOKEVIRTUAL, SECTION, "addIncomingDirections", "(I)V", false));
                out.add(new JumpInsnNode(GOTO, nextDir));
                out.add(firstVisit);
                out.add(new VarInsnNode(ALOAD, 17));
                out.add(new VarInsnNode(ILOAD, 3));
                out.add(new MethodInsnNode(INVOKEVIRTUAL, SECTION, "setLastVisibleFrame", "(I)V", false));
                out.add(new VarInsnNode(ALOAD, 17));
                pushInt(out, opp);
                out.add(new MethodInsnNode(INVOKEVIRTUAL, SECTION, "setIncomingDirections", "(I)V", false));
                out.add(new VarInsnNode(ALOAD, 9));
                out.add(new VarInsnNode(ILOAD, 10));
                out.add(new IincInsnNode(10, 1));
                out.add(new VarInsnNode(ALOAD, 17));
                out.add(new InsnNode(AASTORE));
            } else {
                out.add(new VarInsnNode(ALOAD, 17));
                out.add(new MethodInsnNode(INVOKEVIRTUAL, SECTION, "getLastVisibleFrame", "()I", false));
                out.add(new VarInsnNode(ILOAD, 3));
                out.add(new JumpInsnNode(IF_ICMPEQ, nextDir));
                out.add(new VarInsnNode(ALOAD, 17));
                out.add(new VarInsnNode(ILOAD, 3));
                out.add(new MethodInsnNode(INVOKEVIRTUAL, SECTION, "setLastVisibleFrame", "(I)V", false));
                out.add(new VarInsnNode(ALOAD, 9));
                out.add(new VarInsnNode(ILOAD, 10));
                out.add(new IincInsnNode(10, 1));
                out.add(new VarInsnNode(ALOAD, 17));
                out.add(new InsnNode(AASTORE));
            }
            out.add(nextDir);
        }
        out.add(new JumpInsnNode(GOTO, loop));
        out.add(waveEnd);

        out.add(loopEnd);
        commitQueueProgress(out);
        out.add(new InsnNode(ICONST_1));
        out.add(new InsnNode(IRETURN));

        // Publish progress on exceptions and let the original failure propagate.
        out.add(waveFailure);
        out.add(new VarInsnNode(ASTORE, 19));
        commitQueueProgress(out);
        out.add(new VarInsnNode(ALOAD, 19));
        out.add(new InsnNode(ATHROW));

        m.tryCatchBlocks.add(new TryCatchBlockNode(waveStart, waveEnd, waveFailure, null));
        m.maxStack = 6;
        m.maxLocals = 22;
        return m;
    }

    private static void commitQueueProgress(InsnList out) {
        out.add(new VarInsnNode(ALOAD, 4));
        out.add(new VarInsnNode(ILOAD, 7));
        out.add(new MethodInsnNode(INVOKEINTERFACE, FAST_QUEUE, "stannum$setReadIndex", "(I)V", true));
        out.add(new VarInsnNode(ALOAD, 5));
        out.add(new VarInsnNode(ILOAD, 10));
        out.add(new MethodInsnNode(INVOKEINTERFACE, FAST_QUEUE, "stannum$setWriteIndex", "(I)V", true));
    }

    private static ProcessQueueKind classifyProcessQueue(ClassNode target, MethodNode method) {
        if (method == null || (method.access & ACC_STATIC) == 0 || !method.tryCatchBlocks.isEmpty()) {
            return ProcessQueueKind.NONE;
        }
        String shape = NativeKernelPatcher.shape(target, method);
        if (EMBEDDIUM_PROCESS_BODY.equals(shape)) {
            return ProcessQueueKind.VANILLA;
        }
        if (FLEROVIUM_PROCESS_BODY.equals(shape)
                && findMethod(target, FLEROVIUM_ANGLE_METHOD, FLEROVIUM_ANGLE_DESC) != null) {
            return ProcessQueueKind.FLEROVIUM;
        }
        return ProcessQueueKind.NONE;
    }

    private static MethodInsnNode checkedResize(MethodNode method) {
        if (!"enqueue".equals(method.name) || !"(Ljava/lang/Object;)V".equals(method.desc)) return null;
        var body = BytecodeInstructions.of(method);
        var code = body.code();
        var prefix = List.of(local(ALOAD, 0), member(GETFIELD, QUEUE, "writeIndex", "I"),
                local(ALOAD, 0), member(GETFIELD, QUEUE, "elements", "[Ljava/lang/Object;"), opcode(ARRAYLENGTH));
        if (code.length != 24 || !body.matches(0, prefix)
                || !(code[5] instanceof JumpInsnNode full) || full.getOpcode() != IF_ICMPLT
                || !Integer.valueOf(12).equals(body.labels().get(full.label))
                || !body.matches(6, List.of(local(ALOAD, 0), local(ALOAD, 0), member(GETFIELD, QUEUE, "writeIndex", "I"),
                        opcode(ICONST_1), opcode(IADD), member(INVOKEVIRTUAL, QUEUE, "resize", INTEGER)))
                || !body.matches(12, List.of(local(ALOAD, 0), member(GETFIELD, QUEUE, "elements", "[Ljava/lang/Object;"),
                        local(ALOAD, 0), opcode(DUP), member(GETFIELD, QUEUE, "writeIndex", "I"), opcode(DUP_X1),
                        opcode(ICONST_1), opcode(IADD), member(PUTFIELD, QUEUE, "writeIndex", "I"),
                        local(ALOAD, 1), opcode(AASTORE), opcode(RETURN)))) return null;
        return (MethodInsnNode) code[11];
    }

    private static boolean geometricGrow(MethodNode method) {
        return "grow".equals(method.name) && INTEGER.equals(method.desc) && whole(method, List.of(
                local(ALOAD, 0), local(ILOAD, 1), local(ALOAD, 0), member(GETFIELD, QUEUE, "elements", "[Ljava/lang/Object;"),
                opcode(ARRAYLENGTH), member(INVOKESTATIC, QUEUE, "getNextSize", "(II)I"),
                member(INVOKEVIRTUAL, QUEUE, "resize", INTEGER), opcode(RETURN)));
    }

    private static boolean growthSize(MethodNode method) {
        return "getNextSize".equals(method.name) && "(II)I".equals(method.desc) && whole(method, List.of(
                local(ILOAD, 0), local(ILOAD, 1), opcode(ICONST_1), opcode(ISHL),
                member(INVOKESTATIC, "java/lang/Math", "max", "(II)I"), opcode(IRETURN)));
    }

    private static boolean resizesArray(MethodNode method) {
        return "resize".equals(method.name) && INTEGER.equals(method.desc) && whole(method, List.of(
                local(ILOAD, 1), n -> n instanceof TypeInsnNode type
                        && type.getOpcode() == ANEWARRAY && type.desc.equals("java/lang/Object"),
                local(ASTORE, 2), local(ALOAD, 0), member(GETFIELD, QUEUE, "elements", "[Ljava/lang/Object;"),
                opcode(ICONST_0), local(ALOAD, 2), opcode(ICONST_0), local(ALOAD, 0),
                member(GETFIELD, QUEUE, "writeIndex", "I"),
                member(INVOKESTATIC, "java/lang/System", "arraycopy", "(Ljava/lang/Object;ILjava/lang/Object;II)V"),
                local(ALOAD, 0), local(ALOAD, 2), member(PUTFIELD, QUEUE, "elements", "[Ljava/lang/Object;"), opcode(RETURN)));
    }

    private static AbstractInsnNode[] reservation(MethodNode method) {
        if (!"visitNeighbors".equals(method.name) || !VISIT.equals(method.desc)) return null;
        var body = BytecodeInstructions.of(method);
        var code = body.code();
        var ensure = member(INVOKEINTERFACE, WRITER, "ensureCapacity", INTEGER);
        if (code.length <= 11 || !body.matches(0, List.of(local(ILOAD, 2), local(ALOAD, 1),
                member(INVOKEVIRTUAL, SECTION, "getAdjacentMask", "()I"), opcode(IAND), local(ISTORE, 2),
                local(ILOAD, 2), opcode(IFNE)))
                || code[7].getOpcode() != RETURN
                || !(code[6] instanceof JumpInsnNode neighbors) || !Integer.valueOf(8).equals(body.labels().get(neighbors.label))
                || !body.matches(8, List.of(local(ALOAD, 0), n -> BytecodeInstructions.isInt(n, 6), ensure))) return null;
        int calls = 0;
        for (var instruction : code) if (ensure.test(instruction)) calls++;
        return calls == 1 ? code : null;
    }

    private static boolean whole(MethodNode method, List<Predicate<AbstractInsnNode>> sequence) {
        var body = BytecodeInstructions.of(method);
        return body.code().length == sequence.size() && body.matches(0, sequence);
    }

    private static Predicate<AbstractInsnNode> local(int opcode, int slot) {
        return node -> node instanceof VarInsnNode var && var.getOpcode() == opcode && var.var == slot;
    }

    private static MethodNode findMethod(ClassNode node, String name, String desc) {
        if (node == null || node.methods == null) return null;
        for (MethodNode m : node.methods) {
            if (name.equals(m.name) && desc.equals(m.desc)) return m;
        }
        return null;
    }

    private static void stripFrames(MethodNode method) {
        for (AbstractInsnNode node = method.instructions.getFirst(); node != null; ) {
            AbstractInsnNode next = node.getNext();
            if (node instanceof FrameNode) {
                method.instructions.remove(node);
            }
            node = next;
        }
    }

    private static void pushInt(InsnList out, int value) {
        if (value >= -1 && value <= 5) {
            out.add(new InsnNode(ICONST_0 + value));
        } else {
            out.add(new IntInsnNode(BIPUSH, value));
        }
    }
}
