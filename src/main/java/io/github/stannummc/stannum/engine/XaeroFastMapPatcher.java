package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.compat.xaero.XaeroFastMapCompat;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

/**
 * ASM {@code postApply} patcher eliminating Xaero's WorldMap &amp; Minimap render-thread hotspots:
 * <ol>
 *   <li>A single upload-state query skips the upload block for idle leaf textures and paces preparation.</li>
 *   <li>{@code DimensionHighlighterHandler} (WorldMap &amp; Minimap): replaces {@code for-each}
 *       unmodifiable-list iterators with zero-allocation indexed loops.</li>
 *   <li>{@code BiomeColorCalculator.getBiomeColor}: replaces per-sample {@code Registry.get(ResourceKey)}
 *       {@code HashMap} lookups with {@link XaeroFastMapCompat#lookupBiome}.</li>
 *   <li>{@code MapWriter.writeChunk} &amp; {@code XaeroWorldMapCore.chunkUpdateCallback}: replaces
 *       reflective {@code chunkCleanField.get/set} + {@code Boolean} boxing with zero-reflection
 *       {@link XaeroFastMapCompat#isChunkClean}/{@link XaeroFastMapCompat#setChunkClean}.</li>
 * </ol>
 */
public final class XaeroFastMapPatcher {
    public static final String WORLDMAP_MIXIN =
            "io.github.stannummc.stannum.mixin.xaero.XaeroFastMapMixin";
    public static final String MINIMAP_MIXIN =
            "io.github.stannummc.stannum.mixin.xaerominimap.XaeroMinimapFastHighlighterMixin";

    public static final String LEAF_TEXTURE = "xaero.map.region.texture.LeafRegionTexture";
    public static final String MAP_PROCESSOR = "xaero.map.MapProcessor";
    public static final String WM_HIGHLIGHTER = "xaero.map.highlight.DimensionHighlighterHandler";
    public static final String MM_HIGHLIGHTER = "xaero.common.minimap.highlight.DimensionHighlighterHandler";
    public static final String BIOME_COLOR_CALC = "xaero.map.biome.BiomeColorCalculator";
    public static final String MAP_WRITER = "xaero.map.MapWriter";
    public static final String WM_CORE = "xaero.map.core.XaeroWorldMapCore";

    private static final String LEAF_TEXTURE_INT = LEAF_TEXTURE.replace('.', '/');
    private static final String MAP_PROCESSOR_INT = MAP_PROCESSOR.replace('.', '/');
    private static final String WM_HIGHLIGHTER_INT = WM_HIGHLIGHTER.replace('.', '/');
    private static final String MM_HIGHLIGHTER_INT = MM_HIGHLIGHTER.replace('.', '/');
    private static final String BIOME_COLOR_CALC_INT = BIOME_COLOR_CALC.replace('.', '/');
    private static final String MAP_WRITER_INT = MAP_WRITER.replace('.', '/');
    private static final String WM_CORE_INT = WM_CORE.replace('.', '/');

    private static final String COMPAT_INT = XaeroFastMapCompat.class.getName().replace('.', '/');
    private static final String LEAF_ACCESS_INT = COMPAT_INT + "$LeafTextureAccess";

    private static final String MAP_REGION_INT = "xaero/map/region/MapRegion";
    private static final String MAP_TILE_CHUNK_INT = "xaero/map/region/MapTileChunk";
    private static final String MAP_TILE_CHUNK_DESC = "L" + MAP_TILE_CHUNK_INT + ";";
    private static final String REGION_TEXTURE_INT = "xaero/map/region/texture/RegionTexture";
    private static final String PRE_UPLOAD_DESC =
            "(Lxaero/map/MapProcessor;Lxaero/map/biome/BlockTintProvider;Lxaero/map/region/OverlayManager;"
                    + "Lxaero/map/region/LeveledRegion;ZLxaero/map/cache/BlockStateShortShapeCache;)V";
    private static final String LEAF_PRE_UPLOAD_BODY = "bfec1e3ed27483fef0cc40deb0179c6433c485a50d87006d53a6a24d4f9ed8b1";
    private static final String ON_RENDER_PROCESS_DESC = "(Lnet/minecraft/client/Minecraft;)V";
    private static final String BIOME_COLOR_DESC =
            "(Lnet/minecraft/world/level/ColorResolver;ZLnet/minecraft/core/BlockPos$MutableBlockPos;"
                    + "Lxaero/map/region/MapTile;ILnet/minecraft/core/Registry;Lxaero/map/MapProcessor;)I";
    private static final String WRITE_CHUNK_DESC =
            "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/Registry;IZLnet/minecraft/core/Registry;"
                    + "Lxaero/map/region/OverlayManager;ZZZZZLnet/minecraft/core/BlockPos$MutableBlockPos;"
                    + "Lxaero/map/biome/BlockTintProvider;IIIIIIIII)Z";

    private XaeroFastMapPatcher() {}

    public static boolean matchesWorldMap(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return matchesLeafTexture(probe)
                || matchesMapProcessor(probe)
                || matchesHighlighter(probe, WM_HIGHLIGHTER, "xaero/map/highlight")
                || matchesBiomeColorCalculator(probe)
                || matchesChunkClean(probe);
    }

    public static boolean matchesMinimap(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return matchesHighlighter(probe, MM_HIGHLIGHTER, "xaero/common/minimap/highlight");
    }

    public static boolean matchesLeafTexture(BytecodeProbe probe) {
        return matchesLeafPreUpload(probe.findClass(LEAF_TEXTURE))
                && probe.hasMethod("xaero.map.region.texture.RegionTexture", "shouldUpload", "()Z");
    }

    private static boolean matchesLeafPreUpload(ClassNode target) {
        if (target == null || !LEAF_TEXTURE_INT.equals(target.name)) {
            return false;
        }
        MethodNode preUpload = findMethod(target, "preUpload", PRE_UPLOAD_DESC);
        return preUpload != null && LEAF_PRE_UPLOAD_BODY.equals(NativeKernelPatcher.shape(target, preUpload));
    }

    public static boolean matchesMapProcessor(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return probe.resolveMethod(MAP_PROCESSOR, "onRenderProcess", ON_RENDER_PROCESS_DESC,
                m -> findNanoTimeUploadGuard(m) != null) != null;
    }

    public static boolean matchesBiomeColorCalculator(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return probe.methodCalls(BIOME_COLOR_CALC, "getBiomeColor", BIOME_COLOR_DESC,
                "net/minecraft/core/Registry", "m_6246_",
                "(Lnet/minecraft/resources/ResourceKey;)Ljava/lang/Object;");
    }

    public static boolean matchesChunkClean(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return probe.hasField(WM_CORE, "chunkCleanField", "Ljava/lang/reflect/Field;")
                && (probe.resolveMethod(MAP_WRITER, "writeChunk", WRITE_CHUNK_DESC,
                        m -> findChunkCleanGet(m) != null) != null
                || probe.resolveMethod(WM_CORE, "chunkUpdateCallback", "(II)V",
                        m -> findChunkCleanSet(m) != null) != null);
    }

    public static boolean matchesHighlighter(BytecodeProbe probe, String className, String pkgInt) {
        if (probe == null) {
            return false;
        }
        String regDesc = "L" + pkgInt + "/HighlighterRegistry;";
        return probe.hasField(className, "dimension", "Lnet/minecraft/resources/ResourceKey;")
                && probe.hasField(className, "registry", regDesc)
                && (probe.resolveMethod(className, "shouldApplyRegionHighlights", "(IIZ)Z",
                        m -> isOriginalRegionHighlights(m, className.replace('.', '/'), pkgInt)) != null
                || probe.resolveMethod(className, "shouldApplyTileChunkHighlights", "(IIIIZ)Z",
                        m -> isOriginalTileChunkHighlights(m, className.replace('.', '/'), pkgInt)) != null);
    }

    public static boolean patchPostApply(String targetClassName, ClassNode targetClass) {
        if (targetClass == null || targetClassName == null || !XaeroFastMapCompat.isEnabled()) {
            return false;
        }
        try {
            return switch (targetClassName) {
                case LEAF_TEXTURE -> patchLeafRegionTexture(targetClass);
                case MAP_PROCESSOR -> patchMapProcessor(targetClass);
                case WM_HIGHLIGHTER -> patchDimensionHighlighter(targetClass, "xaero/map/highlight");
                case MM_HIGHLIGHTER -> patchDimensionHighlighter(targetClass, "xaero/common/minimap/highlight");
                case BIOME_COLOR_CALC -> patchBiomeColorCalculator(targetClass);
                case MAP_WRITER -> patchMapWriterChunkClean(targetClass);
                case WM_CORE -> patchWorldMapCoreChunkClean(targetClass);
                default -> false;
            };
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("xaero:XaeroFastMapPatcher", targetClassName, failure);
            return false;
        }
    }

    public static boolean patchLeafRegionTexture(ClassNode target) {
        if (!matchesLeafPreUpload(target) || target.interfaces.contains(LEAF_ACCESS_INT)) {
            return false;
        }
        MethodNode uploadWork = new MethodNode(ACC_PUBLIC, "stannum$uploadWork", "()I", null, null);
        LabelNode checkBuffers = new LabelNode();
        var out = uploadWork.instructions;
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new MethodInsnNode(INVOKEVIRTUAL, LEAF_TEXTURE_INT, "shouldUpload", "()Z", false));
        out.add(new JumpInsnNode(IFEQ, checkBuffers));
        out.add(new InsnNode(ICONST_1));
        out.add(new InsnNode(IRETURN));
        out.add(checkBuffers);
        out.add(new FrameNode(F_SAME, 0, null, 0, null));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new FieldInsnNode(GETFIELD, LEAF_TEXTURE_INT, "tileChunk", MAP_TILE_CHUNK_DESC));
        out.add(new MethodInsnNode(INVOKEVIRTUAL, MAP_TILE_CHUNK_INT, "getToUpdateBuffers", "()Z", false));
        out.add(new InsnNode(ICONST_1));
        out.add(new InsnNode(ISHL));
        out.add(new InsnNode(IRETURN));
        uploadWork.maxStack = 2;
        uploadWork.maxLocals = 1;
        target.interfaces.add(LEAF_ACCESS_INT);
        target.methods.add(uploadWork);
        return true;
    }

    public static boolean patchMapProcessor(ClassNode target) {
        if (target == null || !MAP_PROCESSOR_INT.equals(target.name) || target.methods == null) {
            return false;
        }
        MethodNode onRenderProcess = findMethod(target, "onRenderProcess", ON_RENDER_PROCESS_DESC);
        if (onRenderProcess == null || alreadyCalls(onRenderProcess, COMPAT_INT, "beginRenderProcess")) {
            return false;
        }
        NanoGuardSite site = findNanoTimeUploadGuard(onRenderProcess);
        if (site == null) {
            return false;
        }

        // Guard the System.nanoTime() + preUpload() + shouldUpload() block with needsUploadWork(texture).
        // Zero new FrameNodes needed because `site.postUploadLabel` already has a StackMap frame!
        InsnList skipIdle = new InsnList();
        skipIdle.add(new VarInsnNode(ALOAD, site.textureLocal));
        skipIdle.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INT, "needsUploadWork", "(Ljava/lang/Object;)Z", false));
        skipIdle.add(new JumpInsnNode(IFEQ, site.postUploadLabel));
        onRenderProcess.instructions.insertBefore(site.insertBeforeInsn, skipIdle);

        onRenderProcess.instructions.insert(
                new MethodInsnNode(INVOKESTATIC, COMPAT_INT, "beginRenderProcess", "()V", false));
        onRenderProcess.maxStack = Math.max(onRenderProcess.maxStack, 2);
        return true;
    }

    public static boolean patchDimensionHighlighter(ClassNode target, String pkgInt) {
        if (target == null || target.methods == null) {
            return false;
        }
        boolean modified = false;
        String owner = target.name;
        MethodNode regionMethod = findMethod(target, "shouldApplyRegionHighlights", "(IIZ)Z");
        if (regionMethod != null && isOriginalRegionHighlights(regionMethod, owner, pkgInt)) {
            rewriteRegionHighlights(regionMethod, owner, pkgInt);
            modified = true;
        }
        MethodNode tileChunkMethod = findMethod(target, "shouldApplyTileChunkHighlights", "(IIIIZ)Z");
        if (tileChunkMethod != null && isOriginalTileChunkHighlights(tileChunkMethod, owner, pkgInt)) {
            rewriteTileChunkHighlights(tileChunkMethod, owner, pkgInt);
            modified = true;
        }
        return modified;
    }

    private static void rewriteRegionHighlights(MethodNode method, String owner, String pkgInt) {
        boolean expanded = usesExpandedFrames(method);
        String regInt = pkgInt + "/HighlighterRegistry";
        String hlInt = pkgInt + "/AbstractHighlighter";
        InsnList out = method.instructions;
        out.clear();
        if (method.localVariables != null) {
            method.localVariables.clear();
        }
        method.visibleLocalVariableAnnotations = null;
        method.invisibleLocalVariableAnnotations = null;

        // Params: 0=this, 1=regionX, 2=regionZ, 3=discovered
        // Locals: 4=list (List), 5=size (I), 6=dimension (ResourceKey), 7=i (I), 8=hl (AbstractHighlighter)
        LabelNode loop = new LabelNode();
        LabelNode checkRegion = new LabelNode();
        LabelNode next = new LabelNode();
        LabelNode retFalse = new LabelNode();

        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new FieldInsnNode(GETFIELD, owner, "registry", "L" + regInt + ";"));
        out.add(new MethodInsnNode(INVOKEVIRTUAL, regInt, "getHighlighters", "()Ljava/util/List;", false));
        out.add(new VarInsnNode(ASTORE, 4));
        out.add(new VarInsnNode(ALOAD, 4));
        out.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/List", "size", "()I", true));
        out.add(new VarInsnNode(ISTORE, 5));
        out.add(new VarInsnNode(ILOAD, 5));
        out.add(new JumpInsnNode(IFLE, retFalse));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new FieldInsnNode(GETFIELD, owner, "dimension", "Lnet/minecraft/resources/ResourceKey;"));
        out.add(new VarInsnNode(ASTORE, 6));
        out.add(new InsnNode(ICONST_0));
        out.add(new VarInsnNode(ISTORE, 7));

        out.add(loop);
        if (expanded) {
            out.add(new FrameNode(F_NEW, 8, new Object[]{
                    owner, INTEGER, INTEGER, INTEGER,
                    "java/util/List", INTEGER, "net/minecraft/resources/ResourceKey", INTEGER
            }, 0, null));
        } else {
            out.add(new FrameNode(F_FULL, 8, new Object[]{
                    owner, INTEGER, INTEGER, INTEGER,
                    "java/util/List", INTEGER, "net/minecraft/resources/ResourceKey", INTEGER
            }, 0, null));
        }
        out.add(new VarInsnNode(ILOAD, 7));
        out.add(new VarInsnNode(ILOAD, 5));
        out.add(new JumpInsnNode(IF_ICMPGE, retFalse));
        out.add(new VarInsnNode(ALOAD, 4));
        out.add(new VarInsnNode(ILOAD, 7));
        out.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/List", "get", "(I)Ljava/lang/Object;", true));
        out.add(new TypeInsnNode(CHECKCAST, hlInt));
        out.add(new VarInsnNode(ASTORE, 8));
        out.add(new VarInsnNode(ILOAD, 3));
        out.add(new JumpInsnNode(IFNE, checkRegion));
        out.add(new VarInsnNode(ALOAD, 8));
        out.add(new MethodInsnNode(INVOKEVIRTUAL, hlInt, "isCoveringOutsideDiscovered", "()Z", false));
        out.add(new JumpInsnNode(IFEQ, next));

        out.add(checkRegion);
        if (expanded) {
            out.add(new FrameNode(F_NEW, 9, new Object[]{
                    owner, INTEGER, INTEGER, INTEGER,
                    "java/util/List", INTEGER, "net/minecraft/resources/ResourceKey", INTEGER, hlInt
            }, 0, null));
        } else {
            out.add(new FrameNode(F_APPEND, 1, new Object[]{hlInt}, 0, null));
        }
        out.add(new VarInsnNode(ALOAD, 8));
        out.add(new VarInsnNode(ALOAD, 6));
        out.add(new VarInsnNode(ILOAD, 1));
        out.add(new VarInsnNode(ILOAD, 2));
        out.add(new MethodInsnNode(INVOKEVIRTUAL, hlInt, "regionHasHighlights",
                "(Lnet/minecraft/resources/ResourceKey;II)Z", false));
        out.add(new JumpInsnNode(IFEQ, next));
        out.add(new InsnNode(ICONST_1));
        out.add(new InsnNode(IRETURN));

        out.add(next);
        if (expanded) {
            out.add(new FrameNode(F_NEW, 8, new Object[]{
                    owner, INTEGER, INTEGER, INTEGER,
                    "java/util/List", INTEGER, "net/minecraft/resources/ResourceKey", INTEGER
            }, 0, null));
        } else {
            out.add(new FrameNode(F_CHOP, 1, null, 0, null));
        }
        out.add(new IincInsnNode(7, 1));
        out.add(new JumpInsnNode(GOTO, loop));

        out.add(retFalse);
        if (expanded) {
            out.add(new FrameNode(F_NEW, 4, new Object[]{owner, INTEGER, INTEGER, INTEGER}, 0, null));
        } else {
            out.add(new FrameNode(F_FULL, 4, new Object[]{owner, INTEGER, INTEGER, INTEGER}, 0, null));
        }
        out.add(new InsnNode(ICONST_0));
        out.add(new InsnNode(IRETURN));
        method.maxStack = 4;
        method.maxLocals = 9;
    }

    private static void rewriteTileChunkHighlights(MethodNode method, String owner, String pkgInt) {
        boolean expanded = usesExpandedFrames(method);
        String regInt = pkgInt + "/HighlighterRegistry";
        String hlInt = pkgInt + "/AbstractHighlighter";
        String helpDesc = "(L" + hlInt + ";IIIIZ)Z";
        InsnList out = method.instructions;
        out.clear();
        if (method.localVariables != null) {
            method.localVariables.clear();
        }
        method.visibleLocalVariableAnnotations = null;
        method.invisibleLocalVariableAnnotations = null;

        // Params: 0=this, 1=regionX, 2=regionZ, 3=insideTileChunkX, 4=insideTileChunkZ, 5=discovered
        // Locals: 6=list (List), 7=size (I), 8=startChunkX (I), 9=startChunkZ (I), 10=i (I)
        LabelNode loop = new LabelNode();
        LabelNode retFalse = new LabelNode();

        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new FieldInsnNode(GETFIELD, owner, "registry", "L" + regInt + ";"));
        out.add(new MethodInsnNode(INVOKEVIRTUAL, regInt, "getHighlighters", "()Ljava/util/List;", false));
        out.add(new VarInsnNode(ASTORE, 6));
        out.add(new VarInsnNode(ALOAD, 6));
        out.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/List", "size", "()I", true));
        out.add(new VarInsnNode(ISTORE, 7));
        out.add(new VarInsnNode(ILOAD, 7));
        out.add(new JumpInsnNode(IFLE, retFalse));

        out.add(new VarInsnNode(ILOAD, 1));
        out.add(new InsnNode(ICONST_5));
        out.add(new InsnNode(ISHL));
        out.add(new VarInsnNode(ILOAD, 3));
        out.add(new InsnNode(ICONST_2));
        out.add(new InsnNode(ISHL));
        out.add(new InsnNode(IOR));
        out.add(new VarInsnNode(ISTORE, 8));

        out.add(new VarInsnNode(ILOAD, 2));
        out.add(new InsnNode(ICONST_5));
        out.add(new InsnNode(ISHL));
        out.add(new VarInsnNode(ILOAD, 4));
        out.add(new InsnNode(ICONST_2));
        out.add(new InsnNode(ISHL));
        out.add(new InsnNode(IOR));
        out.add(new VarInsnNode(ISTORE, 9));

        out.add(new InsnNode(ICONST_0));
        out.add(new VarInsnNode(ISTORE, 10));

        out.add(loop);
        if (expanded) {
            out.add(new FrameNode(F_NEW, 11, new Object[]{
                    owner, INTEGER, INTEGER, INTEGER, INTEGER, INTEGER,
                    "java/util/List", INTEGER, INTEGER, INTEGER, INTEGER
            }, 0, null));
        } else {
            out.add(new FrameNode(F_FULL, 11, new Object[]{
                    owner, INTEGER, INTEGER, INTEGER, INTEGER, INTEGER,
                    "java/util/List", INTEGER, INTEGER, INTEGER, INTEGER
            }, 0, null));
        }
        out.add(new VarInsnNode(ILOAD, 10));
        out.add(new VarInsnNode(ILOAD, 7));
        out.add(new JumpInsnNode(IF_ICMPGE, retFalse));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new VarInsnNode(ALOAD, 6));
        out.add(new VarInsnNode(ILOAD, 10));
        out.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/List", "get", "(I)Ljava/lang/Object;", true));
        out.add(new TypeInsnNode(CHECKCAST, hlInt));
        out.add(new VarInsnNode(ILOAD, 1));
        out.add(new VarInsnNode(ILOAD, 2));
        out.add(new VarInsnNode(ILOAD, 8));
        out.add(new VarInsnNode(ILOAD, 9));
        out.add(new VarInsnNode(ILOAD, 5));
        out.add(new MethodInsnNode(INVOKEVIRTUAL, owner, "shouldApplyTileChunkHighlightsHelp", helpDesc, false));
        out.add(new JumpInsnNode(IFEQ, new LabelNode()));
        // Fix branch target cleanly:
        JumpInsnNode ifeq = (JumpInsnNode) out.getLast();
        out.add(new InsnNode(ICONST_1));
        out.add(new InsnNode(IRETURN));
        out.add(ifeq.label);
        if (expanded) {
            out.add(new FrameNode(F_NEW, 11, new Object[]{
                    owner, INTEGER, INTEGER, INTEGER, INTEGER, INTEGER,
                    "java/util/List", INTEGER, INTEGER, INTEGER, INTEGER
            }, 0, null));
        } else {
            out.add(new FrameNode(F_SAME, 0, null, 0, null));
        }
        out.add(new IincInsnNode(10, 1));
        out.add(new JumpInsnNode(GOTO, loop));

        out.add(retFalse);
        if (expanded) {
            out.add(new FrameNode(F_NEW, 6, new Object[]{owner, INTEGER, INTEGER, INTEGER, INTEGER, INTEGER}, 0, null));
        } else {
            out.add(new FrameNode(F_FULL, 6, new Object[]{owner, INTEGER, INTEGER, INTEGER, INTEGER, INTEGER}, 0, null));
        }
        out.add(new InsnNode(ICONST_0));
        out.add(new InsnNode(IRETURN));
        method.maxStack = 7;
        method.maxLocals = 11;
    }

    public static boolean patchBiomeColorCalculator(ClassNode target) {
        if (target == null || !BIOME_COLOR_CALC_INT.equals(target.name) || target.methods == null) {
            return false;
        }
        MethodNode method = findMethod(target, "getBiomeColor", BIOME_COLOR_DESC);
        if (method == null || alreadyCalls(method, COMPAT_INT, "lookupBiome")) {
            return false;
        }
        int replaced = 0;
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call
                    && call.getOpcode() == INVOKEINTERFACE
                    && "net/minecraft/core/Registry".equals(call.owner)
                    && "m_6246_".equals(call.name)
                    && "(Lnet/minecraft/resources/ResourceKey;)Ljava/lang/Object;".equals(call.desc)) {
                call.setOpcode(INVOKESTATIC);
                call.owner = COMPAT_INT;
                call.name = "lookupBiome";
                call.desc = "(Lnet/minecraft/core/Registry;Lnet/minecraft/resources/ResourceKey;)Ljava/lang/Object;";
                call.itf = false;
                replaced++;
            }
        }
        return replaced > 0;
    }

    public static boolean patchMapWriterChunkClean(ClassNode target) {
        if (target == null || !MAP_WRITER_INT.equals(target.name) || target.methods == null) {
            return false;
        }
        MethodNode writeChunk = findMethod(target, "writeChunk", WRITE_CHUNK_DESC);
        if (writeChunk == null || alreadyCalls(writeChunk, COMPAT_INT, "isChunkClean")) {
            return false;
        }
        boolean modified = false;

        // 1. Replace `getstatic chunkCleanField; aload <chunk>; invokevirtual Field.get; checkcast Boolean; booleanValue`
        AbstractInsnNode[] getSeq = findChunkCleanGet(writeChunk);
        if (getSeq != null) {
            int chunkLocal = ((VarInsnNode) getSeq[1]).var;
            InsnList rep = new InsnList();
            rep.add(new VarInsnNode(ALOAD, chunkLocal));
            rep.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INT, "isChunkClean", "(Ljava/lang/Object;)Z", false));
            writeChunk.instructions.insertBefore(getSeq[0], rep);
            for (AbstractInsnNode insn : getSeq) {
                writeChunk.instructions.remove(insn);
            }
            modified = true;
        }

        // 2. Replace `aload <chunk>; getstatic chunkCleanField; iconst_1; Boolean.valueOf; Misc.setReflectFieldValue`
        BytecodeInstructions body = BytecodeInstructions.of(writeChunk);
        AbstractInsnNode[] code = body.code();
        for (int i = 0; i + 4 < code.length; i++) {
            if (code[i] instanceof VarInsnNode load && load.getOpcode() == ALOAD
                    && body.matches(i + 1, List.of(
                    member(GETSTATIC, WM_CORE_INT, "chunkCleanField", "Ljava/lang/reflect/Field;"),
                    opcode(ICONST_1),
                    member(INVOKESTATIC, "java/lang/Boolean", "valueOf", "(Z)Ljava/lang/Boolean;"),
                    member(INVOKESTATIC, "xaero/map/misc/Misc", "setReflectFieldValue",
                            "(Ljava/lang/Object;Ljava/lang/reflect/Field;Ljava/lang/Object;)V")))) {
                InsnList rep = new InsnList();
                rep.add(new VarInsnNode(ALOAD, load.var));
                rep.add(new InsnNode(ICONST_1));
                rep.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INT, "setChunkClean", "(Ljava/lang/Object;Z)V", false));
                writeChunk.instructions.insertBefore(code[i], rep);
                for (int k = 0; k < 5; k++) {
                    writeChunk.instructions.remove(code[i + k]);
                }
                modified = true;
                break;
            }
        }
        return modified;
    }

    public static boolean patchWorldMapCoreChunkClean(ClassNode target) {
        if (target == null || !WM_CORE_INT.equals(target.name) || target.methods == null) {
            return false;
        }
        MethodNode cb = findMethod(target, "chunkUpdateCallback", "(II)V");
        if (cb == null || alreadyCalls(cb, COMPAT_INT, "setChunkClean")) {
            return false;
        }
        AbstractInsnNode[] setSeq = findChunkCleanSet(cb);
        if (setSeq == null) {
            return false;
        }
        int chunkLocal = ((VarInsnNode) setSeq[1]).var;
        InsnList rep = new InsnList();
        rep.add(new VarInsnNode(ALOAD, chunkLocal));
        rep.add(new InsnNode(ICONST_0));
        rep.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INT, "setChunkClean", "(Ljava/lang/Object;Z)V", false));
        cb.instructions.insertBefore(setSeq[0], rep);
        for (AbstractInsnNode insn : setSeq) {
            cb.instructions.remove(insn);
        }
        return true;
    }

    private record NanoGuardSite(AbstractInsnNode insertBeforeInsn, int textureLocal, LabelNode postUploadLabel) {}

    private static NanoGuardSite findNanoTimeUploadGuard(MethodNode method) {
        if (!"onRenderProcess".equals(method.name) || !ON_RENDER_PROCESS_DESC.equals(method.desc)) {
            return null;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();
        for (int i = 0; i + 12 < code.length; i++) {
            // Pattern inside 8x8 loop:
            //   iload <noLimits>; ifne <preUpload>;
            //   lload <budget>; lconst_0; lcmp; ifle <postUpload>;
            //   invokestatic System.nanoTime()J; lload <limit>; lcmp; ifge <postUpload>;
            //   aload <texture>; aload_0; ... invokevirtual RegionTexture.preUpload
            if (code[i] instanceof VarInsnNode noLimits && noLimits.getOpcode() == ILOAD
                    && code[i + 1] instanceof JumpInsnNode ifNoLimits && ifNoLimits.getOpcode() == IFNE
                    && code[i + 2] instanceof VarInsnNode budget && budget.getOpcode() == LLOAD
                    && code[i + 3].getOpcode() == LCONST_0
                    && code[i + 4].getOpcode() == LCMP
                    && code[i + 5] instanceof JumpInsnNode ifBudget && ifBudget.getOpcode() == IFLE
                    && code[i + 6] instanceof MethodInsnNode nano
                    && nano.getOpcode() == INVOKESTATIC
                    && "java/lang/System".equals(nano.owner)
                    && "nanoTime".equals(nano.name)
                    && "()J".equals(nano.desc)
                    && code[i + 7] instanceof VarInsnNode limit && limit.getOpcode() == LLOAD
                    && code[i + 8].getOpcode() == LCMP
                    && code[i + 9] instanceof JumpInsnNode ifTime && ifTime.getOpcode() == IFGE
                    && ifBudget.label == ifTime.label
                    && code[i + 10] instanceof VarInsnNode texLoad && texLoad.getOpcode() == ALOAD) {
                Integer postIdx = body.labels().get(ifTime.label);
                if (postIdx != null && postIdx + 4 < code.length
                        && code[postIdx] instanceof VarInsnNode postTex && postTex.getOpcode() == ALOAD
                        && body.jumpsTo(i + 1, i + 10)
                        && postTex.var == texLoad.var
                        && code[postIdx + 4] instanceof MethodInsnNode postCall
                        && REGION_TEXTURE_INT.equals(postCall.owner)
                        && "postUpload".equals(postCall.name)) {
                    return new NanoGuardSite(code[i], texLoad.var, ifTime.label);
                }
            }
        }
        return null;
    }

    private static boolean isOriginalRegionHighlights(MethodNode method, String owner, String pkgInt) {
        if (!"shouldApplyRegionHighlights".equals(method.name) || !"(IIZ)Z".equals(method.desc)
                || !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        String regInt = pkgInt + "/HighlighterRegistry";
        String hlInt = pkgInt + "/AbstractHighlighter";
        BytecodeInstructions body = BytecodeInstructions.of(method);
        return body.code().length == 31
                && body.matches(0, List.of(
                variable(ALOAD, 0),
                member(GETFIELD, owner, "dimension", "Lnet/minecraft/resources/ResourceKey;"),
                variable(ASTORE, 4),
                variable(ALOAD, 0),
                member(GETFIELD, owner, "registry", "L" + regInt + ";"),
                member(INVOKEVIRTUAL, regInt, "getHighlighters", "()Ljava/util/List;"),
                member(INVOKEINTERFACE, "java/util/List", "iterator", "()Ljava/util/Iterator;"),
                variable(ASTORE, 5)))
                && body.matches(13, List.of(
                n -> n instanceof TypeInsnNode t && t.getOpcode() == CHECKCAST && hlInt.equals(t.desc),
                variable(ASTORE, 6),
                variable(ILOAD, 3),
                opcode(IFNE)))
                && body.matches(17, List.of(
                variable(ALOAD, 6),
                member(INVOKEVIRTUAL, hlInt, "isCoveringOutsideDiscovered", "()Z"),
                opcode(IFEQ)))
                && body.matches(20, List.of(
                variable(ALOAD, 6),
                variable(ALOAD, 4),
                variable(ILOAD, 1),
                variable(ILOAD, 2),
                member(INVOKEVIRTUAL, hlInt, "regionHasHighlights",
                        "(Lnet/minecraft/resources/ResourceKey;II)Z"),
                opcode(IFEQ)));
    }

    private static boolean isOriginalTileChunkHighlights(MethodNode method, String owner, String pkgInt) {
        if (!"shouldApplyTileChunkHighlights".equals(method.name) || !"(IIIIZ)Z".equals(method.desc)
                || !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        String regInt = pkgInt + "/HighlighterRegistry";
        String hlInt = pkgInt + "/AbstractHighlighter";
        String helpDesc = "(L" + hlInt + ";IIIIZ)Z";
        BytecodeInstructions body = BytecodeInstructions.of(method);
        return body.code().length == 42
                && body.matches(0, List.of(
                variable(ILOAD, 1), opcode(ICONST_5), opcode(ISHL),
                variable(ILOAD, 3), opcode(ICONST_2), opcode(ISHL), opcode(IOR), variable(ISTORE, 6),
                variable(ILOAD, 2), opcode(ICONST_5), opcode(ISHL),
                variable(ILOAD, 4), opcode(ICONST_2), opcode(ISHL), opcode(IOR), variable(ISTORE, 7),
                variable(ALOAD, 0),
                member(GETFIELD, owner, "registry", "L" + regInt + ";"),
                member(INVOKEVIRTUAL, regInt, "getHighlighters", "()Ljava/util/List;"),
                member(INVOKEINTERFACE, "java/util/List", "iterator", "()Ljava/util/Iterator;"),
                variable(ASTORE, 8)))
                && body.matches(28, List.of(
                variable(ALOAD, 0),
                variable(ALOAD, 9),
                variable(ILOAD, 1),
                variable(ILOAD, 2),
                variable(ILOAD, 6),
                variable(ILOAD, 7),
                variable(ILOAD, 5),
                member(INVOKEVIRTUAL, owner, "shouldApplyTileChunkHighlightsHelp", helpDesc),
                opcode(IFEQ)));
    }

    private static AbstractInsnNode[] findChunkCleanGet(MethodNode method) {
        BytecodeInstructions body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();
        for (int i = 0; i + 4 < code.length; i++) {
            if (body.matches(i, List.of(
                    member(GETSTATIC, WM_CORE_INT, "chunkCleanField", "Ljava/lang/reflect/Field;"),
                    n -> n instanceof VarInsnNode v && v.getOpcode() == ALOAD,
                    member(INVOKEVIRTUAL, "java/lang/reflect/Field", "get",
                            "(Ljava/lang/Object;)Ljava/lang/Object;"),
                    n -> n instanceof TypeInsnNode t && t.getOpcode() == CHECKCAST
                            && "java/lang/Boolean".equals(t.desc),
                    member(INVOKEVIRTUAL, "java/lang/Boolean", "booleanValue", "()Z")))) {
                return new AbstractInsnNode[]{code[i], code[i + 1], code[i + 2], code[i + 3], code[i + 4]};
            }
        }
        return null;
    }

    private static AbstractInsnNode[] findChunkCleanSet(MethodNode method) {
        BytecodeInstructions body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();
        for (int i = 0; i + 4 < code.length; i++) {
            if (body.matches(i, List.of(
                    member(GETSTATIC, WM_CORE_INT, "chunkCleanField", "Ljava/lang/reflect/Field;"),
                    n -> n instanceof VarInsnNode v && v.getOpcode() == ALOAD,
                    opcode(ICONST_0),
                    member(INVOKESTATIC, "java/lang/Boolean", "valueOf", "(Z)Ljava/lang/Boolean;"),
                    member(INVOKEVIRTUAL, "java/lang/reflect/Field", "set",
                            "(Ljava/lang/Object;Ljava/lang/Object;)V")))) {
                return new AbstractInsnNode[]{code[i], code[i + 1], code[i + 2], code[i + 3], code[i + 4]};
            }
        }
        return null;
    }

    private static boolean alreadyCalls(MethodNode method, String owner, String name) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call && owner.equals(call.owner) && name.equals(call.name)) {
                return true;
            }
        }
        return false;
    }

    private static boolean usesExpandedFrames(MethodNode method) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof FrameNode frame) {
                return frame.type == F_NEW;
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
