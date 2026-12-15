package io.github.stannummc.stannum;

import io.github.stannummc.stannum.compat.CitadelPathfindingCompat;
import io.github.stannummc.stannum.compat.PotsAndMimicsShapeCache;
import io.github.stannummc.stannum.compat.ShetiphianCollisionBytecodePatcher;
import io.github.stannummc.stannum.compat.SlashBladeCollisionBytecodePatcher;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

public final class PotsSlashBladeCitadelSmokeTest {
    private static final Path DEFAULT_MC_DIR = TestPaths.minecraft();
    private static final Path DEFAULT_CITADEL_263 = TestPaths.fixtures().resolve("sliceB/citadel-2.6.3-1.20.1.jar");

    private static final String CIR_NAME =
            "org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable";
    private static final String CIR_INTERNAL =
            "org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable";
    private static final String CI_INTERNAL =
            "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    private static final String STATE_BASE_INTERNAL =
            SlashBladeCollisionBytecodePatcher.TARGET_INTERNAL_NAME;
    private static final String SHAPE_DESC =
            SlashBladeCollisionBytecodePatcher.STATE_BASE_SHAPE_DESC;

    public static void main(String[] args) throws Exception {
        testPotsAndMimicsShapeParityAndThreadSafety();
        testSlashBladePatcherSingleHandlerZeroAllocAndCancel();
        testSlashBladePatcherMultiHandlerIsolatedAndSharedCirSafety();
        testCollisionHandlerProvenanceAndUniqueness();
        testShetiphianPatcherSingleMultiAndBehavioralParity();
        testCitadelGetXZFacingAndNodeKeyEquivalence();
        testRealJarBytecodeProbeContracts();
        System.out.println("PASS: PotsSlashBladeCitadelSmokeTest verified PotsAndMimics shape parity, "
                + "SlashBlade & ShetiPhianCore zero-CIR collision/visual guards (single + multi-handler safety), "
                + "Citadel getXZFacing/nodeKey equivalence (14,400+ cases), and BytecodeProbe contracts.");
    }

    private static void testCollisionHandlerProvenanceAndUniqueness() {
        ClassNode foreign = collisionOnly(false);
        MethodNode ownerHandler = foreign.methods.stream().filter(m -> m.name.endsWith("$slashblade$getCollisionShape"))
                .findFirst().orElseThrow();
        stampMergedOwner(ownerHandler, "example.ForeignMixin");
        if (SlashBladeCollisionBytecodePatcher.patch(foreign)) {
            throw new AssertionError("A foreign merged handler cannot match by a familiar name alone");
        }

        String oldName = ownerHandler.name;
        ownerHandler.name = "handler$abc000$renamedCollisionHook";
        stampMergedOwner(ownerHandler, SlashBladeCollisionBytecodePatcher.SLASHBLADE_MIXIN_CLASS);
        for (AbstractInsnNode insn : collisionMethod(foreign).instructions) {
            if (insn instanceof MethodInsnNode call && oldName.equals(call.name)) {
                call.name = ownerHandler.name;
            }
        }
        if (!SlashBladeCollisionBytecodePatcher.patch(foreign)) {
            throw new AssertionError("A renamed handler with the expected source and body must match");
        }

        ClassNode duplicate = collisionOnly(true);
        MethodNode original = duplicate.methods.stream().filter(m -> m.name.endsWith("$slashblade$getCollisionShape"))
                .findFirst().orElseThrow();
        MethodNode other = duplicate.methods.stream().filter(m -> m.name.endsWith("$other$onGetCollisionShape"))
                .findFirst().orElseThrow();
        MethodNode equivalent = new MethodNode(other.access, other.name, other.desc, null, null);
        original.accept(equivalent);
        stampMergedOwner(equivalent, SlashBladeCollisionBytecodePatcher.SLASHBLADE_MIXIN_CLASS);
        duplicate.methods.set(duplicate.methods.indexOf(other), equivalent);
        if (SlashBladeCollisionBytecodePatcher.patch(duplicate)) {
            throw new AssertionError("Two matching callbacks must retain the upstream collision method");
        }

        ClassNode protectedCallback = collisionOnly(false);
        MethodNode protectedMethod = collisionMethod(protectedCallback);
        LabelNode start = new LabelNode();
        LabelNode resume = null;
        for (AbstractInsnNode insn : protectedMethod.instructions) {
            if (insn instanceof JumpInsnNode jump && jump.getOpcode() == Opcodes.IFEQ) {
                resume = jump.label;
                break;
            }
        }
        LabelNode exceptionHandler = new LabelNode();
        protectedMethod.instructions.insert(start);
        protectedMethod.instructions.add(exceptionHandler);
        protectedMethod.instructions.add(new InsnNode(Opcodes.ATHROW));
        protectedMethod.tryCatchBlocks.add(new TryCatchBlockNode(start, resume, exceptionHandler, null));
        if (SlashBladeCollisionBytecodePatcher.patch(protectedCallback)) {
            throw new AssertionError("A callback within an exception handler range must stay unmodified");
        }
        ClassNode callbackEscape = collisionOnly(false);
        MethodNode escaping = callbackEscape.methods.stream()
                .filter(method -> method.name.endsWith("$slashblade$getCollisionShape")).findFirst().orElseThrow();
        escaping.instructions.insert(new InsnNode(Opcodes.POP));
        escaping.instructions.insert(new VarInsnNode(Opcodes.ALOAD, 4));
        if (SlashBladeCollisionBytecodePatcher.patch(callbackEscape)) {
            throw new AssertionError("An unfamiliar use of the callback must retain the upstream method");
        }
    }

    private static ClassNode collisionOnly(boolean otherHandler) {
        ClassNode result = buildSyntheticBlockStateBaseNode(otherHandler, false);
        result.methods.removeIf(method -> "m_60771_".equals(method.name));
        return result;
    }

    private static MethodNode collisionMethod(ClassNode node) {
        return node.methods.stream().filter(method -> "m_60742_".equals(method.name) && SHAPE_DESC.equals(method.desc))
                .findFirst().orElseThrow();
    }

    private static void stampMergedOwner(MethodNode method, String mixin) {
        AnnotationNode annotation = new AnnotationNode("Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;");
        annotation.visit("mixin", mixin);
        method.visibleAnnotations = List.of(annotation);
    }

    private static void testPotsAndMimicsShapeParityAndThreadSafety() throws Exception {
        VoxelShape expected = PotsAndMimicsShapeCache.buildPotShape();
        VoxelShape cached = PotsAndMimicsShapeCache.getPotShape();
        if (cached == null) {
            throw new AssertionError("Cached pot shape must not be null");
        }
        if (cached != PotsAndMimicsShapeCache.getPotShape()) {
            throw new AssertionError("PotsAndMimicsShapeCache must return singleton constant VoxelShape");
        }
        if (Shapes.m_83157_(expected, cached, BooleanOp.f_82687_)) {
            throw new AssertionError("Cached pot shape differs geometrically from freshly built pot shape");
        }
        List<AABB> expectedBoxes = expected.m_83299_();
        List<AABB> cachedBoxes = cached.m_83299_();
        if (!expectedBoxes.equals(cachedBoxes)) {
            throw new AssertionError("AABB list mismatch: " + expectedBoxes + " vs " + cachedBoxes);
        }

        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Callable<VoxelShape>> tasks = new ArrayList<>();
            for (int i = 0; i < 16; i++) {
                tasks.add(PotsAndMimicsShapeCache::getPotShape);
            }
            for (Future<VoxelShape> f : pool.invokeAll(tasks)) {
                if (f.get() != cached) {
                    throw new AssertionError("Concurrent callers observed distinct VoxelShape instances");
                }
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private static void testSlashBladePatcherSingleHandlerZeroAllocAndCancel() throws Exception {
        Map<String, byte[]> classes = buildSyntheticSlashBladeEnvironment();
        ClassNode stateBaseNode = buildSyntheticBlockStateBaseNode(false, false);

        if (!SlashBladeCollisionBytecodePatcher.patch(stateBaseNode)) {
            throw new AssertionError("Expected SlashBladeCollisionBytecodePatcher.patch to succeed on single-handler node");
        }
        if (SlashBladeCollisionBytecodePatcher.patch(stateBaseNode)) {
            throw new AssertionError("Expected second patch() call on already-patched ClassNode to be a no-op (false)");
        }

        byte[] patchedBytes = writeWithComputeFrames(stateBaseNode, classes);
        classes.put(STATE_BASE_INTERNAL, patchedBytes);

        IsolatedMapClassLoader loader = new IsolatedMapClassLoader(classes);
        Class<?> cirClass = Class.forName(CIR_NAME, true, loader);
        AtomicInteger allocCounter = (AtomicInteger) cirClass.getField("ALLOC_COUNT").get(null);

        Class<?> blockStateCls = Class.forName("net.minecraft.world.level.block.state.BlockState", true, loader);
        Constructor<?> stateCtor = blockStateCls.getConstructor(boolean.class);
        Object leavesState = stateCtor.newInstance(true);
        Object stoneState = stateCtor.newInstance(false);

        Class<?> collisionCtxCls = Class.forName("net.minecraft.world.phys.shapes.CollisionContext", true, loader);
        Class<?> entityCtxCls = Class.forName("net.minecraft.world.phys.shapes.EntityCollisionContext", true, loader);
        Object emptyCtx = entityCtxCls.getField("EMPTY").get(null);
        Object customNonEntityCtx = Class.forName("test.CustomCollisionContext", true, loader)
                .getConstructor().newInstance();

        Class<?> entityCls = Class.forName("net.minecraft.world.entity.Entity", true, loader);
        Object mobEntity = entityCls.getConstructor().newInstance();

        Class<?> itemCls = Class.forName("net.minecraft.world.item.Item", true, loader);
        Object stickItem = itemCls.getConstructor().newInstance();
        Object slashBladeItem = Class.forName("mods.flammpfeil.slashblade.item.ItemSlashBlade", true, loader)
                .getConstructor().newInstance();

        Class<?> itemStackCls = Class.forName("net.minecraft.world.item.ItemStack", true, loader);
        Constructor<?> stackCtor = itemStackCls.getConstructor(itemCls);
        Object stickStack = stackCtor.newInstance(stickItem);
        Object bladeStack = stackCtor.newInstance(slashBladeItem);

        Class<?> playerCls = Class.forName("net.minecraft.world.entity.player.Player", true, loader);
        Constructor<?> playerCtor = playerCls.getConstructor(itemStackCls);
        Object playerWithBlade = playerCtor.newInstance(bladeStack);
        Object playerWithStick = playerCtor.newInstance(stickStack);

        Constructor<?> entityCtxCtor = entityCtxCls.getConstructor(entityCls, boolean.class);
        Object mobCtx = entityCtxCtor.newInstance(mobEntity, false);
        Object playerBladeStandingCtx = entityCtxCtor.newInstance(playerWithBlade, false);
        Object playerBladeSneakingCtx = entityCtxCtor.newInstance(playerWithBlade, true);
        Object playerStickStandingCtx = entityCtxCtor.newInstance(playerWithStick, false);

        Class<?> blocksCls = Class.forName("net.minecraft.world.level.block.Blocks", true, loader);
        Object defaultCollisionShape = blockStateCls.getField("DEFAULT_COLLISION_SHAPE").get(null);
        Object defaultVisualShape = blockStateCls.getField("DEFAULT_VISUAL_SHAPE").get(null);
        Object airCollisionShape = blocksCls.getField("AIR_COLLISION_SHAPE").get(null);
        Object airVisualShape = blocksCls.getField("AIR_VISUAL_SHAPE").get(null);

        Class<?> blockGetterCls = Class.forName("net.minecraft.world.level.BlockGetter", true, loader);
        Class<?> blockPosCls = Class.forName("net.minecraft.core.BlockPos", true, loader);
        Method getCollisionShape = blockStateCls.getMethod("m_60742_", blockGetterCls, blockPosCls, collisionCtxCls);
        Method getVisualShape = blockStateCls.getMethod("m_60771_", blockGetterCls, blockPosCls, collisionCtxCls);

        AtomicInteger descendingQueries = new AtomicInteger();
        Object observingContext = Proxy.newProxyInstance(loader, new Class<?>[]{collisionCtxCls}, (proxy, method, args) -> {
            descendingQueries.incrementAndGet();
            return false;
        });
        checkSame(getCollisionShape.invoke(stoneState, null, null, observingContext), defaultCollisionShape,
                "stone should return before consulting the context");
        checkInt(descendingQueries.get(), 0, "Stone must not query isDescending");
        checkSame(getCollisionShape.invoke(leavesState, null, null, observingContext), defaultCollisionShape,
                "leaves with a custom context must follow the original checks");
        checkInt(descendingQueries.get(), 1, "SlashBlade queries isDescending before checking the context type");

        // 1) CollisionContext.empty() (EntityCollisionContext subclass with null entity) -> 0 CIR allocations!
        allocCounter.set(0);
        for (int i = 0; i < 100; i++) {
            checkSame(getCollisionShape.invoke(leavesState, null, null, emptyCtx), defaultCollisionShape,
                    "empty context on leaves");
            checkSame(getCollisionShape.invoke(stoneState, null, null, emptyCtx), defaultCollisionShape,
                    "empty context on stone");
            checkSame(getCollisionShape.invoke(leavesState, null, null, customNonEntityCtx), defaultCollisionShape,
                    "non-entity context on leaves");
        }
        checkInt(allocCounter.get(), 0, "Expected 0 CIR allocations for empty/non-entity CollisionContext");

        // 2) Non-player mob EntityCollisionContext -> 0 CIR allocations even on LEAVES!
        allocCounter.set(0);
        for (int i = 0; i < 100; i++) {
            checkSame(getCollisionShape.invoke(leavesState, null, null, mobCtx), defaultCollisionShape,
                    "mob context on leaves");
            checkSame(getCollisionShape.invoke(stoneState, null, null, mobCtx), defaultCollisionShape,
                    "mob context on stone");
        }
        checkInt(allocCounter.get(), 0, "Expected 0 CIR allocations for non-Player entity");

        // 3) Player holding ItemSlashBlade on NON-leaves -> 0 CIR allocations!
        allocCounter.set(0);
        for (int i = 0; i < 100; i++) {
            checkSame(getCollisionShape.invoke(stoneState, null, null, playerBladeStandingCtx), defaultCollisionShape,
                    "player with blade on stone");
        }
        checkInt(allocCounter.get(), 0, "Expected 0 CIR allocations for Player on non-LEAVES");

        // 4) Player + ItemSlashBlade + LEAVES (not descending) -> cancels and returns air collision shape!
        allocCounter.set(0);
        checkSame(getCollisionShape.invoke(leavesState, null, null, playerBladeStandingCtx), airCollisionShape,
                "player with blade standing on leaves must cancel");
        checkInt(allocCounter.get(), 0, "The direct result on leaves should not allocate a CIR");

        // 5) Player + ItemSlashBlade + LEAVES (descending/sneaking) -> handler runs, does NOT cancel!
        allocCounter.set(0);
        checkSame(getCollisionShape.invoke(leavesState, null, null, playerBladeSneakingCtx), defaultCollisionShape,
                "sneaking player with blade on leaves must not cancel");
        checkInt(allocCounter.get(), 0, "The sneaking path should not allocate a CIR");

        // 6) Player holding non-SlashBlade item on LEAVES -> handler runs, does NOT cancel!
        allocCounter.set(0);
        checkSame(getCollisionShape.invoke(leavesState, null, null, playerStickStandingCtx), defaultCollisionShape,
                "player with stick on leaves must not cancel");
        checkInt(allocCounter.get(), 0, "A non-blade item should not cause a CIR allocation");

        // 7) getVisualShape: 0 CIR allocations on non-LEAVES, exact cancellation on LEAVES!
        allocCounter.set(0);
        for (int i = 0; i < 100; i++) {
            checkSame(getVisualShape.invoke(stoneState, null, null, emptyCtx), defaultVisualShape,
                    "visual shape on stone");
        }
        checkInt(allocCounter.get(), 0, "Expected 0 CIR allocations for getVisualShape on non-LEAVES");

        checkSame(getVisualShape.invoke(leavesState, null, null, emptyCtx), airVisualShape,
                "visual shape on leaves must cancel");
        checkInt(allocCounter.get(), 0, "The direct visual shape on leaves should not allocate a CIR");
    }

    private static void testSlashBladePatcherMultiHandlerIsolatedAndSharedCirSafety() throws Exception {
        // Case A: Multi-handler with ISOLATED cir locals (slot 4 for another mod like freecam, slot 5 for SlashBlade)
        Map<String, byte[]> classes = buildSyntheticSlashBladeEnvironment();
        ClassNode isolatedMultiNode = buildSyntheticBlockStateBaseNode(true, false);
        if (!SlashBladeCollisionBytecodePatcher.patch(isolatedMultiNode)) {
            throw new AssertionError("Expected patch() to succeed when preceding @Inject HEAD handler has its own cir slot");
        }
        classes.put(STATE_BASE_INTERNAL, writeWithComputeFrames(isolatedMultiNode, classes));

        IsolatedMapClassLoader loader = new IsolatedMapClassLoader(classes);
        AtomicInteger allocCounter = (AtomicInteger) Class.forName(CIR_NAME, true, loader)
                .getField("ALLOC_COUNT").get(null);
        Class<?> blockStateCls = Class.forName("net.minecraft.world.level.block.state.BlockState", true, loader);
        Object leavesState = blockStateCls.getConstructor(boolean.class).newInstance(true);
        Class<?> collisionCtxCls = Class.forName("net.minecraft.world.phys.shapes.CollisionContext", true, loader);
        Class<?> entityCtxCls = Class.forName("net.minecraft.world.phys.shapes.EntityCollisionContext", true, loader);
        Object emptyCtx = entityCtxCls.getField("EMPTY").get(null);
        Field otherModCancelFlag = blockStateCls.getField("OTHER_MOD_CANCEL");
        Object otherModShape = blockStateCls.getField("OTHER_MOD_SHAPE").get(null);
        Object defaultCollisionShape = blockStateCls.getField("DEFAULT_COLLISION_SHAPE").get(null);
        Class<?> blockGetterCls = Class.forName("net.minecraft.world.level.BlockGetter", true, loader);
        Class<?> blockPosCls = Class.forName("net.minecraft.core.BlockPos", true, loader);
        Method getCollisionShape = blockStateCls.getMethod("m_60742_", blockGetterCls, blockPosCls, collisionCtxCls);

        // Other mod not cancelling + emptyCtx on leaves -> other mod allocates 1 cir (slot 4), SlashBlade allocates 0 (slot 5)!
        otherModCancelFlag.setBoolean(null, false);
        allocCounter.set(0);
        checkSame(getCollisionShape.invoke(leavesState, null, null, emptyCtx), defaultCollisionShape,
                "isolated multi-handler default fallthrough");
        checkInt(allocCounter.get(), 1, "Expected only other mod's CIR (1), not SlashBlade's CIR (2)");

        // Other mod cancelling -> returns OTHER_MOD_SHAPE cleanly!
        otherModCancelFlag.setBoolean(null, true);
        allocCounter.set(0);
        checkSame(getCollisionShape.invoke(leavesState, null, null, emptyCtx), otherModShape,
                "isolated multi-handler other mod cancel");
        checkInt(allocCounter.get(), 1, "Expected 1 CIR when other mod cancels");

        // Case B: Multi-handler SHARING the same cir local (slot 4) before isCancelled() -> MUST NOT patch m_60742_!
        ClassNode sharedCirNode = buildSyntheticBlockStateBaseNode(true, true);
        MethodNode m60742 = null;
        for (MethodNode m : sharedCirNode.methods) {
            if ("m_60742_".equals(m.name)) {
                m60742 = m;
                break;
            }
        }
        int insnCountBefore = m60742.instructions.size();
        // Remove m_60771_ so patch() solely tests m_60742_ safety rejection.
        sharedCirNode.methods.removeIf(m -> "m_60771_".equals(m.name));
        if (SlashBladeCollisionBytecodePatcher.patch(sharedCirNode)) {
            throw new AssertionError("Safety violation: patch() must return false when another handler shares cir local");
        }
        checkInt(m60742.instructions.size(), insnCountBefore,
                "Rejected shared-cir method must remain completely unmodified");
    }

    private static void testCitadelGetXZFacingAndNodeKeyEquivalence() {
        int[][] origins = {
                {0, 64, 0},
                {-1024, -48, 2048},
                {29_999_980, 319, -29_999_980},
                {Integer.MAX_VALUE - 4, 0, Integer.MIN_VALUE + 4}
        };
        for (int[] origin : origins) {
            BlockPos base = new BlockPos(origin[0], origin[1], origin[2]);
            for (int dx = -8; dx <= 8; dx++) {
                for (int dy = -2; dy <= 2; dy++) {
                    for (int dz = -8; dz <= 8; dz++) {
                        BlockPos neighbor = new BlockPos(origin[0] + dx, origin[1] + dy, origin[2] + dz);
                        Direction expected = referenceCitadelGetXZFacing(base, neighbor);
                        Direction actual = CitadelPathfindingCompat.getXZFacing(base, neighbor);
                        if (expected != actual) {
                            throw new AssertionError("getXZFacing mismatch at base=" + base + ", neighbor=" + neighbor
                                    + ": expected=" + expected + ", actual=" + actual);
                        }
                    }
                }
            }
        }

        SplittableRandom rng = new SplittableRandom(0xC17ADE1_2025L);
        for (int i = 0; i < 10_000; i++) {
            BlockPos pos = new BlockPos(rng.nextInt(), rng.nextInt(-64, 320), rng.nextInt());
            BlockPos neighbor = new BlockPos(rng.nextInt(), rng.nextInt(-64, 320), rng.nextInt());
            Direction expected = referenceCitadelGetXZFacing(pos, neighbor);
            Direction actual = CitadelPathfindingCompat.getXZFacing(pos, neighbor);
            if (expected != actual) {
                throw new AssertionError("Random getXZFacing mismatch at trial " + i + ": "
                        + expected + " vs " + actual);
            }

            int expectedKey = ((pos.m_123341_() & 0xFFF) << 20)
                    | ((pos.m_123342_() & 0xFF) << 12)
                    | (pos.m_123343_() & 0xFFF);
            int actualKey = CitadelPathfindingCompat.computeNodeKey(
                    pos.m_123341_(), pos.m_123342_(), pos.m_123343_());
            if (expectedKey != actualKey) {
                throw new AssertionError("computeNodeKey mismatch: " + expectedKey + " vs " + actualKey);
            }
        }
    }

    private static Direction referenceCitadelGetXZFacing(BlockPos pos, BlockPos neighbor) {
        BlockPos vector = neighbor.m_121996_(pos);
        return Direction.m_122372_((float) vector.m_123341_(), 0.0F, (float) vector.m_123343_());
    }

    private static void testRealJarBytecodeProbeContracts() throws Exception {
        BytecodeProbe emptyProbe = new BytecodeProbe(name -> null);
        if (PotsAndMimicsShapeCache.isCompatible(emptyProbe)
                || SlashBladeCollisionBytecodePatcher.isCompatible(emptyProbe)
                || ShetiphianCollisionBytecodePatcher.isCompatible(emptyProbe)
                || CitadelPathfindingCompat.isCompatible(emptyProbe)) {
            throw new AssertionError("Compatibility predicates must return false when target mods are absent");
        }

        Path forgeClientJar = DEFAULT_MC_DIR.resolve(
                "libraries/net/minecraftforge/forge/1.20.1-47.3.22/forge-1.20.1-47.3.22-client.jar");
        Path srgJar = DEFAULT_MC_DIR.resolve(
                "libraries/net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612-114412-srg.jar".replace("20230612-114412", "20230612.114412"));
        Path forgeUniJar = DEFAULT_MC_DIR.resolve(
                "libraries/net/minecraftforge/forge/1.20.1-47.3.22/forge-1.20.1-47.3.22-universal.jar");
        Path modsDir = TestPaths.mods(DEFAULT_MC_DIR);
        Path potsJar = modsDir.resolve("realmrpg_pots_and_mimics_1.0.2_forge_1.20.1.jar");
        Path slashBladeJar = modsDir.resolve("SlashBladeResharped-1.20.1-1.1.23.jar");
        Path shetiphianJar = modsDir.resolve("shetiphiancore-forge-1.20.1-1.3.jar");
        Path citadel261Jar = modsDir.resolve("citadel-2.6.1-1.20.1.jar");

        if (Files.isRegularFile(forgeClientJar) && Files.isRegularFile(srgJar) && Files.isRegularFile(potsJar)
                && Files.isRegularFile(slashBladeJar) && Files.isRegularFile(shetiphianJar)
                && Files.isRegularFile(citadel261Jar)) {
            try (URLClassLoader loader = new URLClassLoader(new URL[]{
                    forgeClientJar.toUri().toURL(),
                    srgJar.toUri().toURL(),
                    forgeUniJar.toUri().toURL(),
                    potsJar.toUri().toURL(),
                    slashBladeJar.toUri().toURL(),
                    shetiphianJar.toUri().toURL(),
                    citadel261Jar.toUri().toURL()
            }, null)) {
                BytecodeProbe probe = BytecodeProbe.fromClassLoader(loader);
                if (!PotsAndMimicsShapeCache.isCompatible(probe)) {
                    throw new AssertionError("PotsAndMimicsShapeCache.isCompatible failed on real 1.0.2 JAR");
                }
                if (!SlashBladeCollisionBytecodePatcher.isCompatible(probe)) {
                    throw new AssertionError("SlashBladeCollisionBytecodePatcher.isCompatible failed on real 1.1.23 JAR");
                }
                if (!ShetiphianCollisionBytecodePatcher.isCompatible(probe)) {
                    throw new AssertionError("ShetiphianCollisionBytecodePatcher.isCompatible failed on real 1.3 JAR");
                }
                verifyRenamedCollisionContracts(probe);
                if (!CitadelPathfindingCompat.isCompatible(probe)) {
                    throw new AssertionError("CitadelPathfindingCompat.isCompatible failed on real Citadel 2.6.1 JAR");
                }

                // Verify PotsAndMimicsShapeCache rejects structurally mutated m_5940_ methods
                ClassNode mutatedCoord = clonePotBlockNode(loader);
                mutateFirstDoubleInGetShape(mutatedCoord, 15.0D);
                if (PotsAndMimicsShapeCache.hasStandardPotShape(mutatedCoord)) {
                    throw new AssertionError("hasStandardPotShape must reject altered box coordinates");
                }

                ClassNode mutatedStateDep = clonePotBlockNode(loader);
                for (MethodNode m : mutatedStateDep.methods) {
                    if (PotsAndMimicsShapeCache.GET_SHAPE_METHOD.equals(m.name)) {
                        InsnList readParam = new InsnList();
                        readParam.add(new VarInsnNode(Opcodes.ALOAD, 1));
                        readParam.add(new org.objectweb.asm.tree.InsnNode(Opcodes.POP));
                        m.instructions.insert(readParam);
                    }
                }
                if (PotsAndMimicsShapeCache.hasStandardPotShape(mutatedStateDep)) {
                    throw new AssertionError("hasStandardPotShape must reject parameter-dependent m_5940_");
                }

                ClassNode changedAfterProbe = clonePotBlockNode(loader);
                MethodNode changedShape = potShapeMethod(changedAfterProbe);
                MethodInsnNode injectedCall = new MethodInsnNode(Opcodes.INVOKESTATIC,
                        "example/OtherMod", "beforeShapeLookup", "()V", false);
                changedShape.instructions.insert(injectedCall);
                if (PotsAndMimicsShapeCache.patchPostApply(changedAfterProbe)
                        || changedShape.instructions.getFirst() != injectedCall) {
                    throw new AssertionError("Post-apply must preserve a third-party call in the actual method body");
                }

                ClassNode wrongOwner = clonePotBlockNode(loader);
                for (AbstractInsnNode insn : potShapeMethod(wrongOwner).instructions) {
                    if (insn instanceof MethodInsnNode call && "m_49796_".equals(call.name)) {
                        call.owner = "example/OtherBoxFactory";
                    }
                }
                if (PotsAndMimicsShapeCache.hasStandardPotShape(wrongOwner)
                        || PotsAndMimicsShapeCache.patchPostApply(wrongOwner)) {
                    throw new AssertionError("A box factory with the same signature must not match");
                }

                ClassNode supported = clonePotBlockNode(loader);
                if (!PotsAndMimicsShapeCache.patchPostApply(supported)
                        || potShapeMethod(supported).instructions.size() != 2
                        || PotsAndMimicsShapeCache.patchPostApply(supported)) {
                    throw new AssertionError("The exact pot method must be replaced once");
                }

                verifyPatcherAgainstRealClassNodes(loader, modsDir.resolve("freecam-forge-1.2.1+1.20.jar"));
                verifyShetiphianPatcherAgainstRealClassNodes(loader);
            }
        }

        if (Files.isRegularFile(forgeClientJar) && Files.isRegularFile(srgJar) && Files.isRegularFile(DEFAULT_CITADEL_263)) {
            try (URLClassLoader loader263 = new URLClassLoader(new URL[]{
                    forgeClientJar.toUri().toURL(),
                    srgJar.toUri().toURL(),
                    forgeUniJar.toUri().toURL(),
                    DEFAULT_CITADEL_263.toUri().toURL()
            }, null)) {
                BytecodeProbe probe263 = BytecodeProbe.fromClassLoader(loader263);
                if (!CitadelPathfindingCompat.isCompatible(probe263)) {
                    throw new AssertionError("CitadelPathfindingCompat.isCompatible failed on Citadel 2.6.3 JAR");
                }
            }
        }
    }

    private static void verifyRenamedCollisionContracts(BytecodeProbe probe) {
        ClassNode slashBlade = renamedHandlerClass(probe, SlashBladeCollisionBytecodePatcher.SLASHBLADE_MIXIN_CLASS,
                List.of("getCollisionShape", "getVisualShape"));
        ClassNode shetiphian = renamedHandlerClass(probe, ShetiphianCollisionBytecodePatcher.SPC_MIXIN_CLASS,
                List.of(ShetiphianCollisionBytecodePatcher.SPC_HANDLER_SUFFIX));
        BytecodeProbe renamed = new BytecodeProbe(name -> {
            if (SlashBladeCollisionBytecodePatcher.SLASHBLADE_MIXIN_CLASS.equals(name)) {
                return slashBlade;
            }
            if (ShetiphianCollisionBytecodePatcher.SPC_MIXIN_CLASS.equals(name)) {
                return shetiphian;
            }
            return probe.findClass(name);
        });
        if (!SlashBladeCollisionBytecodePatcher.isCompatible(renamed)
                || !ShetiphianCollisionBytecodePatcher.isCompatible(renamed)) {
            throw new AssertionError("Renamed raw upstream callbacks with distinct structures must stay compatible");
        }
    }

    private static ClassNode renamedHandlerClass(BytecodeProbe probe, String owner, List<String> handlerNames) {
        ClassNode renamed = new ClassNode();
        probe.findClass(owner).accept(renamed);
        for (MethodNode method : renamed.methods) {
            if (handlerNames.contains(method.name)) {
                method.name = "renamed$" + method.name;
            }
        }
        return renamed;
    }

    private static MethodNode potShapeMethod(ClassNode node) {
        return node.methods.stream().filter(method -> PotsAndMimicsShapeCache.GET_SHAPE_METHOD.equals(method.name)
                        && PotsAndMimicsShapeCache.GET_SHAPE_DESC.equals(method.desc))
                .findFirst().orElseThrow();
    }

    private static ClassNode clonePotBlockNode(ClassLoader loader) throws Exception {
        String res = PotsAndMimicsShapeCache.TREASURE_POT.replace('.', '/') + ".class";
        try (InputStream in = loader.getResourceAsStream(res)) {
            ClassReader cr = new ClassReader(in);
            ClassNode node = new ClassNode();
            cr.accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    private static void verifyShetiphianPatcherAgainstRealClassNodes(ClassLoader loader) throws Exception {
        String bbInternal = ShetiphianCollisionBytecodePatcher.TARGET_INTERNAL_NAME;
        ClassNode blockBehaviour = readClassNode(loader, bbInternal + ".class");
        ClassNode spcMixin = readClassNode(loader, "shetiphian/core/mixins/SPC_CarpetPassthrough.class");

        MethodNode spcHandler = copyMergedHandler(
                spcMixin,
                ShetiphianCollisionBytecodePatcher.SPC_HANDLER_SUFFIX,
                "handler$zza000$" + ShetiphianCollisionBytecodePatcher.SPC_HANDLER_SUFFIX,
                "shetiphian/core/mixins/SPC_CarpetPassthrough",
                bbInternal);
        blockBehaviour.methods.add(spcHandler);

        MethodNode m5939 = null;
        for (MethodNode m : blockBehaviour.methods) {
            if ("m_5939_".equals(m.name) && ShetiphianCollisionBytecodePatcher.BEHAVIOUR_SHAPE_DESC.equals(m.desc)) {
                m5939 = m;
                break;
            }
        }
        if (m5939 == null) {
            throw new AssertionError("Missing real BlockBehaviour.m_5939_");
        }
        MethodNode tmp = new MethodNode();
        emitCreateCir(tmp, "m_5939_", 5);
        for (int slot = 0; slot <= 4; slot++) {
            tmp.visitVarInsn(Opcodes.ALOAD, slot);
        }
        tmp.visitVarInsn(Opcodes.ALOAD, 5);
        tmp.visitMethodInsn(Opcodes.INVOKESPECIAL, bbInternal, spcHandler.name, spcHandler.desc, false);
        emitCancelCheckReturn(tmp, 5);
        m5939.instructions.insert(tmp.instructions);

        int beforeAllocations = callbackAllocations(m5939);
        if (!ShetiphianCollisionBytecodePatcher.patch(blockBehaviour)) {
            throw new AssertionError("ShetiphianCollisionBytecodePatcher.patch failed on real BlockBehaviour + SPC_CarpetPassthrough");
        }
        checkInt(callbackAllocations(m5939), beforeAllocations - 1,
                "Expected the real carpet callback allocation to be removed");
    }

    private static void testShetiphianPatcherSingleMultiAndBehavioralParity() throws Exception {
        // 1) Single-handler execution + idempotence + full behavioral parity
        Map<String, byte[]> classes = buildSyntheticShetiphianEnvironment();
        ClassNode bbNode = buildSyntheticShetiphianBlockBehaviourNode(false, false);

        if (!ShetiphianCollisionBytecodePatcher.patch(bbNode)) {
            throw new AssertionError("Expected ShetiphianCollisionBytecodePatcher.patch to succeed on single-handler node");
        }
        if (ShetiphianCollisionBytecodePatcher.patch(bbNode)) {
            throw new AssertionError("Expected second Shetiphian patch() call to be idempotent (false)");
        }
        classes.put(ShetiphianCollisionBytecodePatcher.TARGET_INTERNAL_NAME, writeWithComputeFrames(bbNode, classes));

        IsolatedMapClassLoader loader = new IsolatedMapClassLoader(classes);
        AtomicInteger allocCounter = (AtomicInteger) Class.forName(CIR_NAME, true, loader)
                .getField("ALLOC_COUNT").get(null);
        AtomicInteger belowAllocCounter = (AtomicInteger) Class.forName("net.minecraft.core.BlockPos", true, loader)
                .getField("BELOW_CALLS").get(null);

        Class<?> blockCls = Class.forName("net.minecraft.world.level.block.Block", true, loader);
        Object stoneBlock = blockCls.getConstructor().newInstance();
        Object carpetBlock = Class.forName("net.minecraft.world.level.block.CarpetBlock", true, loader)
                .getConstructor().newInstance();
        Object scaffoldingBlock = Class.forName("net.minecraft.world.level.block.ScaffoldingBlock", true, loader)
                .getConstructor().newInstance();

        Class<?> stateCls = Class.forName("net.minecraft.world.level.block.state.BlockState", true, loader);
        Constructor<?> stateCtor = stateCls.getConstructor(blockCls);
        Object stoneState = stateCtor.newInstance(stoneBlock);
        Object carpetState = stateCtor.newInstance(carpetBlock);
        Object scaffoldingState = stateCtor.newInstance(scaffoldingBlock);

        Class<?> worldImplCls = Class.forName("test.BelowBlockGetter", true, loader);
        Object worldOverScaffolding = worldImplCls.getConstructor(stateCls).newInstance(scaffoldingState);
        Object worldOverStone = worldImplCls.getConstructor(stateCls).newInstance(stoneState);

        Class<?> posCls = Class.forName("net.minecraft.core.BlockPos", true, loader);
        Object pos = posCls.getConstructor().newInstance();

        Class<?> collisionCtxCls = Class.forName("net.minecraft.world.phys.shapes.CollisionContext", true, loader);
        Class<?> entityCtxCls = Class.forName("net.minecraft.world.phys.shapes.EntityCollisionContext", true, loader);
        Object emptyCtx = entityCtxCls.getField("EMPTY").get(null);
        Object customNonEntityCtx = Class.forName("test.CustomCollisionContext", true, loader)
                .getConstructor().newInstance();

        Class<?> vec3Cls = Class.forName("net.minecraft.world.phys.Vec3", true, loader);
        Constructor<?> vec3Ctor = vec3Cls.getConstructor(double.class);
        Class<?> entityCls = Class.forName("net.minecraft.world.entity.Entity", true, loader);
        Constructor<?> entCtor = entityCls.getConstructor(vec3Cls);
        Object upwardEntity = entCtor.newInstance(vec3Ctor.newInstance(0.25D));
        Object downwardEntity = entCtor.newInstance(vec3Ctor.newInstance(-0.1D));
        Object stationaryEntity = entCtor.newInstance(vec3Ctor.newInstance(0.0D));

        Constructor<?> entityCtxCtor = entityCtxCls.getConstructor(entityCls, boolean.class);
        Object descendingCtx = entityCtxCtor.newInstance(stationaryEntity, true);
        Object upwardCtx = entityCtxCtor.newInstance(upwardEntity, false);
        Object downwardCtx = entityCtxCtor.newInstance(downwardEntity, false);

        Object defaultShape = Class.forName(ShetiphianCollisionBytecodePatcher.TARGET_CLASS_NAME, true, loader)
                .getField("DEFAULT_COLLISION_SHAPE").get(null);
        Object emptyShape = Class.forName("net.minecraft.world.phys.shapes.Shapes", true, loader)
                .getField("EMPTY_SHAPE").get(null);
        Field configEnabled = Class.forName("net.minecraftforge.common.ForgeConfigSpec$BooleanValue", true, loader)
                .getField("ENABLED");
        configEnabled.setBoolean(null, true);

        Class<?> blockGetterCls = Class.forName("net.minecraft.world.level.BlockGetter", true, loader);
        Method getCollisionShape = blockCls.getMethod("m_5939_", stateCls, blockGetterCls, posCls, collisionCtxCls);

        AtomicInteger descendingQueries = new AtomicInteger();
        Object observingContext = Proxy.newProxyInstance(loader, new Class<?>[]{collisionCtxCls}, (proxy, method, args) -> {
            descendingQueries.incrementAndGet();
            return false;
        });
        checkSame(getCollisionShape.invoke(carpetBlock, carpetState, worldOverStone, pos, observingContext),
                defaultShape, "The block below must be checked before consulting the context");
        configEnabled.setBoolean(null, false);
        checkSame(getCollisionShape.invoke(carpetBlock, carpetState, worldOverScaffolding, pos, observingContext),
                defaultShape, "The configuration must be checked before consulting the context");
        checkInt(descendingQueries.get(), 0, "The context must not be read when config or scaffolding preconditions fail");
        configEnabled.setBoolean(null, true);
        checkSame(getCollisionShape.invoke(carpetBlock, carpetState, worldOverScaffolding, pos, observingContext),
                defaultShape, "Carpet on scaffolding should consult the context");
        checkInt(descendingQueries.get(), 1, "Exactly one descending query for carpet on scaffolding");

        // A) Non-CarpetBlock: 0 CIR allocations and 0 pos.below() allocations across all contexts!
        allocCounter.set(0);
        belowAllocCounter.set(0);
        for (int i = 0; i < 100; i++) {
            checkSame(getCollisionShape.invoke(stoneBlock, stoneState, worldOverScaffolding, pos, emptyCtx),
                    defaultShape, "stone + emptyCtx");
            checkSame(getCollisionShape.invoke(stoneBlock, stoneState, worldOverScaffolding, pos, descendingCtx),
                    defaultShape, "stone + descendingCtx");
            checkSame(getCollisionShape.invoke(stoneBlock, stoneState, worldOverScaffolding, pos, upwardCtx),
                    defaultShape, "stone + upwardCtx");
        }
        checkInt(allocCounter.get(), 0, "Expected 0 CIR allocations on non-CarpetBlock");
        checkInt(belowAllocCounter.get(), 0, "Expected 0 pos.below() calls on non-CarpetBlock");

        // B) The carpet callback must preserve the original block-below query order for any context.
        allocCounter.set(0);
        belowAllocCounter.set(0);
        for (int i = 0; i < 100; i++) {
            checkSame(getCollisionShape.invoke(carpetBlock, carpetState, worldOverScaffolding, pos, emptyCtx),
                    defaultShape, "carpet + emptyCtx over scaffolding");
            checkSame(getCollisionShape.invoke(carpetBlock, carpetState, worldOverScaffolding, pos, customNonEntityCtx),
                    defaultShape, "carpet + non-entity context over scaffolding");
        }
        checkInt(allocCounter.get(), 0, "Expected 0 CIR allocations on CarpetBlock with empty/non-entity context");
        checkInt(belowAllocCounter.get(), 200, "The original block-below query must run once for every enabled carpet query");

        // C) CarpetBlock over ScaffoldingBlock + descending=true -> cancels and returns EMPTY_SHAPE!
        allocCounter.set(0);
        checkSame(getCollisionShape.invoke(carpetBlock, carpetState, worldOverScaffolding, pos, descendingCtx),
                emptyShape, "carpet over scaffolding + descending must passthrough");
        checkInt(allocCounter.get(), 0, "Descending through carpet should not allocate a CIR");

        // D) CarpetBlock over ScaffoldingBlock + entity moving upward (dy > 0) -> cancels and returns EMPTY_SHAPE!
        allocCounter.set(0);
        checkSame(getCollisionShape.invoke(carpetBlock, carpetState, worldOverScaffolding, pos, upwardCtx),
                emptyShape, "carpet over scaffolding + upward entity must passthrough");
        checkInt(allocCounter.get(), 0, "Moving upward through carpet should not allocate a CIR");

        // E) CarpetBlock over ScaffoldingBlock + entity moving downward (dy <= 0, not descending) -> solid DEFAULT_COLLISION_SHAPE!
        checkSame(getCollisionShape.invoke(carpetBlock, carpetState, worldOverScaffolding, pos, downwardCtx),
                defaultShape, "carpet over scaffolding + downward entity must NOT passthrough");

        // F) CarpetBlock over non-scaffolding (stone) -> solid DEFAULT_COLLISION_SHAPE even when descending!
        checkSame(getCollisionShape.invoke(carpetBlock, carpetState, worldOverStone, pos, descendingCtx),
                defaultShape, "carpet over stone must NOT passthrough");

        // G) Config disabled (enableCarpetPassthrough = false) -> solid DEFAULT_COLLISION_SHAPE!
        configEnabled.setBoolean(null, false);
        checkSame(getCollisionShape.invoke(carpetBlock, carpetState, worldOverScaffolding, pos, descendingCtx),
                defaultShape, "carpet passthrough disabled in config must NOT passthrough");
        configEnabled.setBoolean(null, true);

        // 2) Isolated multi-handler (preceding mod slot 5 + ShetiPhian slot 6)
        Map<String, byte[]> multiClasses = buildSyntheticShetiphianEnvironment();
        ClassNode isolatedMulti = buildSyntheticShetiphianBlockBehaviourNode(true, false);
        if (!ShetiphianCollisionBytecodePatcher.patch(isolatedMulti)) {
            throw new AssertionError("Expected Shetiphian patch() to succeed with isolated preceding handler cir slot");
        }
        multiClasses.put(ShetiphianCollisionBytecodePatcher.TARGET_INTERNAL_NAME,
                writeWithComputeFrames(isolatedMulti, multiClasses));
        IsolatedMapClassLoader multiLoader = new IsolatedMapClassLoader(multiClasses);
        AtomicInteger multiAlloc = (AtomicInteger) Class.forName(CIR_NAME, true, multiLoader)
                .getField("ALLOC_COUNT").get(null);
        Class<?> mBlockCls = Class.forName("net.minecraft.world.level.block.Block", true, multiLoader);
        Object mStoneBlock = mBlockCls.getConstructor().newInstance();
        Class<?> mStateCls = Class.forName("net.minecraft.world.level.block.state.BlockState", true, multiLoader);
        Object mStoneState = mStateCls.getConstructor(mBlockCls).newInstance(mStoneBlock);
        Class<?> mEntityCtxCls = Class.forName("net.minecraft.world.phys.shapes.EntityCollisionContext", true, multiLoader);
        Object mEmptyCtx = mEntityCtxCls.getField("EMPTY").get(null);
        Class<?> mBbCls = Class.forName(ShetiphianCollisionBytecodePatcher.TARGET_CLASS_NAME, true, multiLoader);
        Field mOtherCancel = mBbCls.getField("OTHER_MOD_CANCEL");
        Object mOtherShape = mBbCls.getField("OTHER_MOD_SHAPE").get(null);
        Object mDefShape = mBbCls.getField("DEFAULT_COLLISION_SHAPE").get(null);
        Method mCol = mBlockCls.getMethod("m_5939_",
                mStateCls,
                Class.forName("net.minecraft.world.level.BlockGetter", true, multiLoader),
                Class.forName("net.minecraft.core.BlockPos", true, multiLoader),
                Class.forName("net.minecraft.world.phys.shapes.CollisionContext", true, multiLoader));

        mOtherCancel.setBoolean(null, false);
        multiAlloc.set(0);
        checkSame(mCol.invoke(mStoneBlock, mStoneState, null, null, mEmptyCtx), mDefShape,
                "Shetiphian isolated multi-handler fallthrough");
        checkInt(multiAlloc.get(), 1, "Expected only preceding mod's CIR (1), bypassing ShetiPhian's CIR");

        mOtherCancel.setBoolean(null, true);
        multiAlloc.set(0);
        checkSame(mCol.invoke(mStoneBlock, mStoneState, null, null, mEmptyCtx), mOtherShape,
                "Shetiphian isolated multi-handler other cancel");
        checkInt(multiAlloc.get(), 1, "Expected 1 CIR when preceding mod cancels");

        // 3) Shared-cir safety rejection (slot 5 shared across two handlers)
        ClassNode sharedCir = buildSyntheticShetiphianBlockBehaviourNode(true, true);
        MethodNode m5939Shared = sharedCir.methods.stream()
                .filter(m -> "m_5939_".equals(m.name)).findFirst().orElseThrow();
        int sharedBefore = m5939Shared.instructions.size();
        if (ShetiphianCollisionBytecodePatcher.patch(sharedCir)) {
            throw new AssertionError("Safety violation: Shetiphian patch() must reject shared-cir handler");
        }
        checkInt(m5939Shared.instructions.size(), sharedBefore,
                "Rejected shared-cir BlockBehaviour.m_5939_ must remain unmodified");
    }

    private static ClassNode buildSyntheticShetiphianBlockBehaviourNode(
            boolean includeOtherModHandler, boolean shareCirSlot) {
        String bbInternal = ShetiphianCollisionBytecodePatcher.TARGET_INTERNAL_NAME;
        ClassNode cn = new ClassNode();
        cn.version = Opcodes.V17;
        cn.access = Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_SUPER;
        cn.name = bbInternal;
        cn.superName = "java/lang/Object";

        cn.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                "DEFAULT_COLLISION_SHAPE", "Lnet/minecraft/world/phys/shapes/VoxelShape;", null, null).visitEnd();
        cn.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                "OTHER_MOD_SHAPE", "Lnet/minecraft/world/phys/shapes/VoxelShape;", null, null).visitEnd();
        cn.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                "OTHER_MOD_CANCEL", "Z", null, null).visitEnd();

        MethodVisitor clinit = cn.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        clinit.visitCode();
        emitNewVoxelShapeStatic(clinit, bbInternal, "DEFAULT_COLLISION_SHAPE");
        emitNewVoxelShapeStatic(clinit, bbInternal, "OTHER_MOD_SHAPE");
        clinit.visitInsn(Opcodes.RETURN);
        clinit.visitMaxs(2, 0);
        clinit.visitEnd();

        emitDefaultCtorOnNode(cn, "java/lang/Object");

        String handlerDesc = "(Lnet/minecraft/world/level/block/state/BlockState;"
                + "Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;"
                + "Lnet/minecraft/world/phys/shapes/CollisionContext;L" + CIR_INTERNAL + ";)V";
        String spcHandlerName = "handler$zzb000$" + ShetiphianCollisionBytecodePatcher.SPC_HANDLER_SUFFIX;

        MethodVisitor mCol = cn.visitMethod(Opcodes.ACC_PUBLIC, "m_5939_",
                ShetiphianCollisionBytecodePatcher.BEHAVIOUR_SHAPE_DESC, null, null);
        mCol.visitCode();
        if (includeOtherModHandler && shareCirSlot) {
            emitCreateCir(mCol, "m_5939_", 5);
            emitCall4ArgHandler(mCol, bbInternal, "handler$zza000$other$onCollision", handlerDesc, 5);
            emitCall4ArgHandler(mCol, bbInternal, spcHandlerName, handlerDesc, 5);
            emitCancelCheckReturn(mCol, 5);
        } else {
            int nextSlot = 5;
            if (includeOtherModHandler) {
                emitCreateCir(mCol, "m_5939_", nextSlot);
                emitCall4ArgHandler(mCol, bbInternal, "handler$zza000$other$onCollision", handlerDesc, nextSlot);
                emitCancelCheckReturn(mCol, nextSlot);
                nextSlot++;
            }
            emitCreateCir(mCol, "m_5939_", nextSlot);
            emitCall4ArgHandler(mCol, bbInternal, spcHandlerName, handlerDesc, nextSlot);
            emitCancelCheckReturn(mCol, nextSlot);
        }
        mCol.visitFieldInsn(Opcodes.GETSTATIC, bbInternal,
                "DEFAULT_COLLISION_SHAPE", "Lnet/minecraft/world/phys/shapes/VoxelShape;");
        mCol.visitInsn(Opcodes.ARETURN);
        mCol.visitMaxs(6, 7);
        mCol.visitEnd();

        if (includeOtherModHandler) {
            MethodVisitor hOther = cn.visitMethod(Opcodes.ACC_PRIVATE,
                    "handler$zza000$other$onCollision", handlerDesc, null, null);
            hOther.visitCode();
            Label ret = new Label();
            hOther.visitFieldInsn(Opcodes.GETSTATIC, bbInternal, "OTHER_MOD_CANCEL", "Z");
            hOther.visitJumpInsn(Opcodes.IFEQ, ret);
            hOther.visitVarInsn(Opcodes.ALOAD, 5);
            hOther.visitFieldInsn(Opcodes.GETSTATIC, bbInternal,
                    "OTHER_MOD_SHAPE", "Lnet/minecraft/world/phys/shapes/VoxelShape;");
            hOther.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CIR_INTERNAL,
                    "setReturnValue", "(Ljava/lang/Object;)V", false);
            hOther.visitLabel(ret);
            hOther.visitInsn(Opcodes.RETURN);
            hOther.visitMaxs(2, 6);
            hOther.visitEnd();
        }

        // Exact SPC_CarpetPassthrough#shetiphiancore_getCollisionShape_CarpetPassthrough bytecode from 1.20.1-1.3
        MethodVisitor hSpc = cn.visitMethod(Opcodes.ACC_PRIVATE, spcHandlerName, handlerDesc, null, null);
        hSpc.visitCode();
        Label returnLabel = new Label();
        Label afterDescendLabel = new Label();

        hSpc.visitVarInsn(Opcodes.ALOAD, 1);
        hSpc.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/world/level/block/state/BlockState",
                "m_60734_", "()Lnet/minecraft/world/level/block/Block;", false);
        hSpc.visitTypeInsn(Opcodes.INSTANCEOF, "net/minecraft/world/level/block/CarpetBlock");
        hSpc.visitJumpInsn(Opcodes.IFEQ, returnLabel);

        hSpc.visitFieldInsn(Opcodes.GETSTATIC, "shetiphian/core/Configuration",
                "CORE_EDITS", "Lshetiphian/core/Configuration$CoreEdits;");
        hSpc.visitFieldInsn(Opcodes.GETFIELD, "shetiphian/core/Configuration$CoreEdits",
                "enableCarpetPassthrough", "Lnet/minecraftforge/common/ForgeConfigSpec$BooleanValue;");
        hSpc.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraftforge/common/ForgeConfigSpec$BooleanValue",
                "get", "()Ljava/lang/Object;", false);
        hSpc.visitTypeInsn(Opcodes.CHECKCAST, "java/lang/Boolean");
        hSpc.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/Boolean", "booleanValue", "()Z", false);
        hSpc.visitJumpInsn(Opcodes.IFEQ, returnLabel);

        hSpc.visitVarInsn(Opcodes.ALOAD, 2);
        hSpc.visitVarInsn(Opcodes.ALOAD, 3);
        hSpc.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/core/BlockPos",
                "m_7495_", "()Lnet/minecraft/core/BlockPos;", false);
        hSpc.visitMethodInsn(Opcodes.INVOKEINTERFACE, "net/minecraft/world/level/BlockGetter",
                "m_8055_", "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;", true);
        hSpc.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/world/level/block/state/BlockState",
                "m_60734_", "()Lnet/minecraft/world/level/block/Block;", false);
        hSpc.visitTypeInsn(Opcodes.INSTANCEOF, "net/minecraft/world/level/block/ScaffoldingBlock");
        hSpc.visitJumpInsn(Opcodes.IFEQ, returnLabel);

        hSpc.visitVarInsn(Opcodes.ALOAD, 4);
        hSpc.visitMethodInsn(Opcodes.INVOKEINTERFACE, "net/minecraft/world/phys/shapes/CollisionContext",
                "m_6226_", "()Z", true);
        hSpc.visitJumpInsn(Opcodes.IFEQ, afterDescendLabel);
        hSpc.visitVarInsn(Opcodes.ALOAD, 5);
        hSpc.visitMethodInsn(Opcodes.INVOKESTATIC, "net/minecraft/world/phys/shapes/Shapes",
                "m_83040_", "()Lnet/minecraft/world/phys/shapes/VoxelShape;", false);
        hSpc.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CIR_INTERNAL,
                "setReturnValue", "(Ljava/lang/Object;)V", false);
        hSpc.visitVarInsn(Opcodes.ALOAD, 5);
        hSpc.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CIR_INTERNAL, "cancel", "()V", false);

        hSpc.visitLabel(afterDescendLabel);
        hSpc.visitVarInsn(Opcodes.ALOAD, 4);
        hSpc.visitTypeInsn(Opcodes.INSTANCEOF, "net/minecraft/world/phys/shapes/EntityCollisionContext");
        hSpc.visitJumpInsn(Opcodes.IFEQ, returnLabel);

        hSpc.visitVarInsn(Opcodes.ALOAD, 4);
        hSpc.visitTypeInsn(Opcodes.CHECKCAST, "net/minecraft/world/phys/shapes/EntityCollisionContext");
        hSpc.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/world/phys/shapes/EntityCollisionContext",
                "m_193113_", "()Lnet/minecraft/world/entity/Entity;", false);
        hSpc.visitVarInsn(Opcodes.ASTORE, 6);
        hSpc.visitVarInsn(Opcodes.ALOAD, 6);
        hSpc.visitJumpInsn(Opcodes.IFNULL, returnLabel);

        hSpc.visitVarInsn(Opcodes.ALOAD, 6);
        hSpc.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/world/entity/Entity",
                "m_20184_", "()Lnet/minecraft/world/phys/Vec3;", false);
        hSpc.visitFieldInsn(Opcodes.GETFIELD, "net/minecraft/world/phys/Vec3", "f_82480_", "D");
        hSpc.visitInsn(Opcodes.DCONST_0);
        hSpc.visitInsn(Opcodes.DCMPL);
        hSpc.visitJumpInsn(Opcodes.IFLE, returnLabel);

        hSpc.visitVarInsn(Opcodes.ALOAD, 5);
        hSpc.visitMethodInsn(Opcodes.INVOKESTATIC, "net/minecraft/world/phys/shapes/Shapes",
                "m_83040_", "()Lnet/minecraft/world/phys/shapes/VoxelShape;", false);
        hSpc.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CIR_INTERNAL,
                "setReturnValue", "(Ljava/lang/Object;)V", false);
        hSpc.visitVarInsn(Opcodes.ALOAD, 5);
        hSpc.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CIR_INTERNAL, "cancel", "()V", false);

        hSpc.visitLabel(returnLabel);
        hSpc.visitInsn(Opcodes.RETURN);
        hSpc.visitMaxs(4, 7);
        hSpc.visitEnd();

        return cn;
    }

    private static void emitDefaultCtorOnNode(ClassNode cn, String superName) {
        MethodVisitor init = cn.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, superName, "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(1, 1);
        init.visitEnd();
    }

    private static void emitCall4ArgHandler(
            MethodVisitor mv, String owner, String name, String desc, int cirSlot) {
        for (int slot = 0; slot <= 4; slot++) {
            mv.visitVarInsn(Opcodes.ALOAD, slot);
        }
        mv.visitVarInsn(Opcodes.ALOAD, cirSlot);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, owner, name, desc, false);
    }

    private static Map<String, byte[]> buildSyntheticShetiphianEnvironment() {
        Map<String, byte[]> map = buildSyntheticSlashBladeEnvironment();

        map.put("net/minecraft/core/BlockPos", buildSimpleClass(
                "net/minecraft/core/BlockPos", "java/lang/Object", Opcodes.ACC_PUBLIC, cw -> {
                    cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                            "BELOW_CALLS", "Ljava/util/concurrent/atomic/AtomicInteger;", null, null).visitEnd();
                    MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
                    clinit.visitCode();
                    clinit.visitTypeInsn(Opcodes.NEW, "java/util/concurrent/atomic/AtomicInteger");
                    clinit.visitInsn(Opcodes.DUP);
                    clinit.visitMethodInsn(Opcodes.INVOKESPECIAL,
                            "java/util/concurrent/atomic/AtomicInteger", "<init>", "()V", false);
                    clinit.visitFieldInsn(Opcodes.PUTSTATIC, "net/minecraft/core/BlockPos",
                            "BELOW_CALLS", "Ljava/util/concurrent/atomic/AtomicInteger;");
                    clinit.visitInsn(Opcodes.RETURN);
                    clinit.visitMaxs(2, 0);
                    clinit.visitEnd();

                    emitDefaultCtor(cw, "java/lang/Object");
                    MethodVisitor below = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_7495_",
                            "()Lnet/minecraft/core/BlockPos;", null, null);
                    below.visitCode();
                    below.visitFieldInsn(Opcodes.GETSTATIC, "net/minecraft/core/BlockPos",
                            "BELOW_CALLS", "Ljava/util/concurrent/atomic/AtomicInteger;");
                    below.visitMethodInsn(Opcodes.INVOKEVIRTUAL,
                            "java/util/concurrent/atomic/AtomicInteger", "incrementAndGet", "()I", false);
                    below.visitInsn(Opcodes.POP);
                    below.visitTypeInsn(Opcodes.NEW, "net/minecraft/core/BlockPos");
                    below.visitInsn(Opcodes.DUP);
                    below.visitMethodInsn(Opcodes.INVOKESPECIAL,
                            "net/minecraft/core/BlockPos", "<init>", "()V", false);
                    below.visitInsn(Opcodes.ARETURN);
                    below.visitMaxs(2, 1);
                    below.visitEnd();
                }));

        map.put("net/minecraft/world/level/BlockGetter", buildSimpleClass(
                "net/minecraft/world/level/BlockGetter", "java/lang/Object",
                Opcodes.ACC_PUBLIC | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT, cw -> {
                    cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "m_8055_",
                            "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;",
                            null, null).visitEnd();
                }));

        map.put("test/BelowBlockGetter", buildSimpleClassWithInterfaces(
                "test/BelowBlockGetter", "java/lang/Object",
                new String[]{"net/minecraft/world/level/BlockGetter"}, cw -> {
                    cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "belowState",
                            "Lnet/minecraft/world/level/block/state/BlockState;", null, null).visitEnd();
                    MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>",
                            "(Lnet/minecraft/world/level/block/state/BlockState;)V", null, null);
                    init.visitCode();
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitVarInsn(Opcodes.ALOAD, 1);
                    init.visitFieldInsn(Opcodes.PUTFIELD, "test/BelowBlockGetter",
                            "belowState", "Lnet/minecraft/world/level/block/state/BlockState;");
                    init.visitInsn(Opcodes.RETURN);
                    init.visitMaxs(2, 2);
                    init.visitEnd();

                    MethodVisitor getState = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_8055_",
                            "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;",
                            null, null);
                    getState.visitCode();
                    getState.visitVarInsn(Opcodes.ALOAD, 0);
                    getState.visitFieldInsn(Opcodes.GETFIELD, "test/BelowBlockGetter",
                            "belowState", "Lnet/minecraft/world/level/block/state/BlockState;");
                    getState.visitInsn(Opcodes.ARETURN);
                    getState.visitMaxs(1, 2);
                    getState.visitEnd();
                }));

        map.put("net/minecraft/world/level/block/Block",
                buildEmptyConcrete("net/minecraft/world/level/block/Block",
                        ShetiphianCollisionBytecodePatcher.TARGET_INTERNAL_NAME));
        map.put("net/minecraft/world/level/block/CarpetBlock",
                buildEmptyConcrete("net/minecraft/world/level/block/CarpetBlock",
                        "net/minecraft/world/level/block/Block"));
        map.put("net/minecraft/world/level/block/ScaffoldingBlock",
                buildEmptyConcrete("net/minecraft/world/level/block/ScaffoldingBlock",
                        "net/minecraft/world/level/block/Block"));

        map.put("net/minecraft/world/level/block/state/BlockState", buildSimpleClass(
                "net/minecraft/world/level/block/state/BlockState", "java/lang/Object", Opcodes.ACC_PUBLIC, cw -> {
                    cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "block",
                            "Lnet/minecraft/world/level/block/Block;", null, null).visitEnd();
                    MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>",
                            "(Lnet/minecraft/world/level/block/Block;)V", null, null);
                    init.visitCode();
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitVarInsn(Opcodes.ALOAD, 1);
                    init.visitFieldInsn(Opcodes.PUTFIELD, "net/minecraft/world/level/block/state/BlockState",
                            "block", "Lnet/minecraft/world/level/block/Block;");
                    init.visitInsn(Opcodes.RETURN);
                    init.visitMaxs(2, 2);
                    init.visitEnd();

                    MethodVisitor getBlock = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_60734_",
                            "()Lnet/minecraft/world/level/block/Block;", null, null);
                    getBlock.visitCode();
                    getBlock.visitVarInsn(Opcodes.ALOAD, 0);
                    getBlock.visitFieldInsn(Opcodes.GETFIELD, "net/minecraft/world/level/block/state/BlockState",
                            "block", "Lnet/minecraft/world/level/block/Block;");
                    getBlock.visitInsn(Opcodes.ARETURN);
                    getBlock.visitMaxs(1, 1);
                    getBlock.visitEnd();
                }));

        map.put("net/minecraft/world/phys/shapes/Shapes", buildSimpleClass(
                "net/minecraft/world/phys/shapes/Shapes", "java/lang/Object", Opcodes.ACC_PUBLIC, cw -> {
                    cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                            "EMPTY_SHAPE", "Lnet/minecraft/world/phys/shapes/VoxelShape;", null, null).visitEnd();
                    MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
                    clinit.visitCode();
                    emitNewVoxelShapeStatic(clinit, "net/minecraft/world/phys/shapes/Shapes", "EMPTY_SHAPE");
                    clinit.visitInsn(Opcodes.RETURN);
                    clinit.visitMaxs(2, 0);
                    clinit.visitEnd();

                    MethodVisitor empty = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "m_83040_",
                            "()Lnet/minecraft/world/phys/shapes/VoxelShape;", null, null);
                    empty.visitCode();
                    empty.visitFieldInsn(Opcodes.GETSTATIC, "net/minecraft/world/phys/shapes/Shapes",
                            "EMPTY_SHAPE", "Lnet/minecraft/world/phys/shapes/VoxelShape;");
                    empty.visitInsn(Opcodes.ARETURN);
                    empty.visitMaxs(1, 0);
                    empty.visitEnd();
                }));

        map.put("net/minecraft/world/phys/Vec3", buildSimpleClass(
                "net/minecraft/world/phys/Vec3", "java/lang/Object", Opcodes.ACC_PUBLIC, cw -> {
                    cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL, "f_82480_", "D", null, null).visitEnd();
                    MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "(D)V", null, null);
                    init.visitCode();
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitVarInsn(Opcodes.DLOAD, 1);
                    init.visitFieldInsn(Opcodes.PUTFIELD, "net/minecraft/world/phys/Vec3", "f_82480_", "D");
                    init.visitInsn(Opcodes.RETURN);
                    init.visitMaxs(3, 3);
                    init.visitEnd();
                }));

        map.put("net/minecraft/world/entity/Entity", buildSimpleClass(
                "net/minecraft/world/entity/Entity", "java/lang/Object", Opcodes.ACC_PUBLIC, cw -> {
                    cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "delta",
                            "Lnet/minecraft/world/phys/Vec3;", null, null).visitEnd();
                    MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>",
                            "(Lnet/minecraft/world/phys/Vec3;)V", null, null);
                    init.visitCode();
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitVarInsn(Opcodes.ALOAD, 1);
                    init.visitFieldInsn(Opcodes.PUTFIELD, "net/minecraft/world/entity/Entity",
                            "delta", "Lnet/minecraft/world/phys/Vec3;");
                    init.visitInsn(Opcodes.RETURN);
                    init.visitMaxs(2, 2);
                    init.visitEnd();

                    MethodVisitor getDelta = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_20184_",
                            "()Lnet/minecraft/world/phys/Vec3;", null, null);
                    getDelta.visitCode();
                    getDelta.visitVarInsn(Opcodes.ALOAD, 0);
                    getDelta.visitFieldInsn(Opcodes.GETFIELD, "net/minecraft/world/entity/Entity",
                            "delta", "Lnet/minecraft/world/phys/Vec3;");
                    getDelta.visitInsn(Opcodes.ARETURN);
                    getDelta.visitMaxs(1, 1);
                    getDelta.visitEnd();
                }));

        map.put("net/minecraftforge/common/ForgeConfigSpec$BooleanValue", buildSimpleClass(
                "net/minecraftforge/common/ForgeConfigSpec$BooleanValue", "java/lang/Object",
                Opcodes.ACC_PUBLIC, cw -> {
                    cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "ENABLED", "Z", null, null).visitEnd();
                    emitDefaultCtor(cw, "java/lang/Object");
                    MethodVisitor get = cw.visitMethod(Opcodes.ACC_PUBLIC, "get", "()Ljava/lang/Object;", null, null);
                    get.visitCode();
                    get.visitFieldInsn(Opcodes.GETSTATIC,
                            "net/minecraftforge/common/ForgeConfigSpec$BooleanValue", "ENABLED", "Z");
                    get.visitMethodInsn(Opcodes.INVOKESTATIC,
                            "java/lang/Boolean", "valueOf", "(Z)Ljava/lang/Boolean;", false);
                    get.visitInsn(Opcodes.ARETURN);
                    get.visitMaxs(1, 1);
                    get.visitEnd();
                }));

        map.put("shetiphian/core/Configuration$CoreEdits", buildSimpleClass(
                "shetiphian/core/Configuration$CoreEdits", "java/lang/Object", Opcodes.ACC_PUBLIC, cw -> {
                    cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL, "enableCarpetPassthrough",
                            "Lnet/minecraftforge/common/ForgeConfigSpec$BooleanValue;", null, null).visitEnd();
                    MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
                    init.visitCode();
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitTypeInsn(Opcodes.NEW, "net/minecraftforge/common/ForgeConfigSpec$BooleanValue");
                    init.visitInsn(Opcodes.DUP);
                    init.visitMethodInsn(Opcodes.INVOKESPECIAL,
                            "net/minecraftforge/common/ForgeConfigSpec$BooleanValue", "<init>", "()V", false);
                    init.visitFieldInsn(Opcodes.PUTFIELD, "shetiphian/core/Configuration$CoreEdits",
                            "enableCarpetPassthrough", "Lnet/minecraftforge/common/ForgeConfigSpec$BooleanValue;");
                    init.visitInsn(Opcodes.RETURN);
                    init.visitMaxs(3, 1);
                    init.visitEnd();
                }));

        map.put("shetiphian/core/Configuration", buildSimpleClass(
                "shetiphian/core/Configuration", "java/lang/Object", Opcodes.ACC_PUBLIC, cw -> {
                    cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                            "CORE_EDITS", "Lshetiphian/core/Configuration$CoreEdits;", null, null).visitEnd();
                    MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
                    clinit.visitCode();
                    clinit.visitTypeInsn(Opcodes.NEW, "shetiphian/core/Configuration$CoreEdits");
                    clinit.visitInsn(Opcodes.DUP);
                    clinit.visitMethodInsn(Opcodes.INVOKESPECIAL,
                            "shetiphian/core/Configuration$CoreEdits", "<init>", "()V", false);
                    clinit.visitFieldInsn(Opcodes.PUTSTATIC, "shetiphian/core/Configuration",
                            "CORE_EDITS", "Lshetiphian/core/Configuration$CoreEdits;");
                    clinit.visitInsn(Opcodes.RETURN);
                    clinit.visitMaxs(2, 0);
                    clinit.visitEnd();
                }));

        return map;
    }

    private static void verifyPatcherAgainstRealClassNodes(ClassLoader loader, Path freecamJar) throws Exception {
        ClassNode stateBase = readClassNode(loader, STATE_BASE_INTERNAL + ".class");
        ClassNode slashMixin = readClassNode(loader, "mods/flammpfeil/slashblade/mixin/MixinBlockBehaviour.class");

        MethodNode realColHandler = copyMergedHandler(
                slashMixin, "getCollisionShape", "handler$zzb000$getCollisionShape",
                "mods/flammpfeil/slashblade/mixin/MixinBlockBehaviour", STATE_BASE_INTERNAL);
        MethodNode realVisHandler = copyMergedHandler(
                slashMixin, "getVisualShape", "handler$zzb000$getVisualShape",
                "mods/flammpfeil/slashblade/mixin/MixinBlockBehaviour", STATE_BASE_INTERNAL);
        stateBase.methods.add(realColHandler);
        stateBase.methods.add(realVisHandler);

        int colSlot = 4;
        if (Files.isRegularFile(freecamJar)) {
            try (URLClassLoader fcLoader = new URLClassLoader(new URL[]{freecamJar.toUri().toURL()}, null)) {
                ClassNode fcMixin = readClassNode(fcLoader, "net/xolt/freecam/mixin/BlockStateBaseMixin.class");
                MethodNode fcHandler = copyMergedHandler(
                        fcMixin, "onGetCollisionShape", "handler$zza000$onGetCollisionShape",
                        "net/xolt/freecam/mixin/BlockStateBaseMixin", STATE_BASE_INTERNAL);
                stateBase.methods.add(fcHandler);
                prependHeadCirPreamble(findMethod(stateBase, "m_60742_"), "m_60742_", fcHandler.name, fcHandler.desc, 4, true);
                colSlot = 5;
            }
        }
        // Prepend in reverse order if colSlot == 5? Mixin inserts sequential @At("HEAD") blocks one after another:
        // append after existing HEAD preamble when freecam is at slot 4.
        MethodNode m60742 = findMethod(stateBase, "m_60742_");
        MethodNode m60771 = findMethod(stateBase, "m_60771_");
        appendHeadCirPreambleAtEndOfHeads(m60742, "m_60742_", realColHandler.name, realColHandler.desc, colSlot, false);
        prependHeadCirPreamble(m60771, "m_60771_", realVisHandler.name, realVisHandler.desc, 4, false);

        int m60742Before = callbackAllocations(m60742);
        int m60771Before = callbackAllocations(m60771);
        if (!SlashBladeCollisionBytecodePatcher.patch(stateBase)) {
            throw new AssertionError("patch() failed on real BlockBehaviour$BlockStateBase + MixinBlockBehaviour");
        }
        checkInt(callbackAllocations(m60742), m60742Before - 1, "Expected real SlashBlade collision allocation to be removed");
        checkInt(callbackAllocations(m60771), m60771Before - 1, "Expected real SlashBlade visual allocation to be removed");
    }

    private static int callbackAllocations(MethodNode method) {
        int count = 0;
        for (AbstractInsnNode instruction : method.instructions) {
            if (instruction instanceof TypeInsnNode type && instruction.getOpcode() == Opcodes.NEW && CIR_INTERNAL.equals(type.desc)) {
                count++;
            }
        }
        return count;
    }

    private static ClassNode readClassNode(ClassLoader loader, String resource) throws Exception {
        try (InputStream in = loader.getResourceAsStream(resource)) {
            if (in == null) {
                throw new AssertionError("Missing class resource: " + resource);
            }
            ClassReader cr = new ClassReader(in);
            ClassNode node = new ClassNode();
            cr.accept(node, 0);
            return node;
        }
    }

    private static MethodNode copyMergedHandler(
            ClassNode mixinNode, String srcName, String dstName, String oldOwner, String newOwner) {
        for (MethodNode m : mixinNode.methods) {
            if (srcName.equals(m.name)) {
                MethodNode copy = new MethodNode(Opcodes.ASM9, m.access, dstName, m.desc, m.signature,
                        m.exceptions == null ? null : m.exceptions.toArray(String[]::new));
                m.accept(copy);
                for (var insn = copy.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode call && oldOwner.equals(call.owner)) {
                        call.owner = newOwner;
                    }
                }
                return copy;
            }
        }
        throw new AssertionError("Handler method not found: " + srcName);
    }

    private static MethodNode findMethod(ClassNode cn, String name) {
        for (MethodNode m : cn.methods) {
            if (name.equals(m.name) && SHAPE_DESC.equals(m.desc)) {
                return m;
            }
        }
        throw new AssertionError("Target method not found: " + name);
    }

    private static void prependHeadCirPreamble(
            MethodNode target, String id, String handlerName, String handlerDesc, int slot, boolean special) {
        target.instructions.insert(buildHeadCirPreambleList(id, handlerName, handlerDesc, slot, special));
    }

    private static void appendHeadCirPreambleAtEndOfHeads(
            MethodNode target, String id, String handlerName, String handlerDesc, int slot, boolean special) {
        InsnList preamble = buildHeadCirPreambleList(id, handlerName, handlerDesc, slot, special);
        if (slot == 4) {
            target.instructions.insert(preamble);
            return;
        }
        // Insert right after the first handler preamble's trailing LabelNode
        for (var insn = target.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn.getOpcode() == Opcodes.ARETURN && insn.getNext() instanceof org.objectweb.asm.tree.LabelNode lbl) {
                target.instructions.insert(lbl, preamble);
                return;
            }
        }
        throw new AssertionError("Could not locate end of preceding HEAD preamble");
    }

    private static InsnList buildHeadCirPreambleList(
            String id, String handlerName, String handlerDesc, int slot, boolean special) {
        MethodNode tmp = new MethodNode();
        emitCreateCir(tmp, id, slot);
        tmp.visitVarInsn(Opcodes.ALOAD, 0);
        tmp.visitVarInsn(Opcodes.ALOAD, 1);
        tmp.visitVarInsn(Opcodes.ALOAD, 2);
        tmp.visitVarInsn(Opcodes.ALOAD, 3);
        tmp.visitVarInsn(Opcodes.ALOAD, slot);
        tmp.visitMethodInsn(special ? Opcodes.INVOKESPECIAL : Opcodes.INVOKEVIRTUAL,
                STATE_BASE_INTERNAL, handlerName, handlerDesc, false);
        emitCancelCheckReturn(tmp, slot);
        return tmp.instructions;
    }

    private static void mutateFirstDoubleInGetShape(ClassNode node, double newVal) {
        for (MethodNode m : node.methods) {
            if (PotsAndMimicsShapeCache.GET_SHAPE_METHOD.equals(m.name)) {
                for (var insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof Double) {
                        ldc.cst = newVal;
                        return;
                    }
                }
            }
        }
    }

    private static byte[] writeWithComputeFrames(ClassNode node, Map<String, byte[]> envClasses) {
        Map<String, String> superMap = new HashMap<>();
        Map<String, Boolean> ifaceMap = new HashMap<>();
        for (Map.Entry<String, byte[]> entry : envClasses.entrySet()) {
            ClassReader cr = new ClassReader(entry.getValue());
            superMap.put(entry.getKey(), cr.getSuperName());
            ifaceMap.put(entry.getKey(), (cr.getAccess() & Opcodes.ACC_INTERFACE) != 0);
        }
        superMap.put(node.name, node.superName);
        ifaceMap.put(node.name, (node.access & Opcodes.ACC_INTERFACE) != 0);

        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
            @Override
            protected String getCommonSuperClass(String type1, String type2) {
                if (type1.equals(type2)) {
                    return type1;
                }
                if (Boolean.TRUE.equals(ifaceMap.get(type1)) || Boolean.TRUE.equals(ifaceMap.get(type2))) {
                    return "java/lang/Object";
                }
                List<String> chain1 = ancestors(type1, superMap);
                List<String> chain2 = ancestors(type2, superMap);
                for (String anc : chain1) {
                    if (chain2.contains(anc)) {
                        return anc;
                    }
                }
                return "java/lang/Object";
            }
        };
        node.accept(cw);
        return cw.toByteArray();
    }

    private static List<String> ancestors(String type, Map<String, String> superMap) {
        List<String> out = new ArrayList<>();
        String cur = type;
        while (cur != null) {
            out.add(cur);
            cur = superMap.get(cur);
        }
        if (!out.contains("java/lang/Object")) {
            out.add("java/lang/Object");
        }
        return out;
    }

    /**
     * Builds a synthetic ClassNode for {@code BlockBehaviour$BlockStateBase} mirroring Mixin 0.8.5's
     * post-apply output for {@code MixinBlockBehaviour} (and optionally a preceding mod handler).
     */
    private static ClassNode buildSyntheticBlockStateBaseNode(boolean includeOtherModHandler, boolean shareCirSlot) {
        ClassNode cn = new ClassNode();
        cn.version = Opcodes.V17;
        cn.access = Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_SUPER;
        cn.name = STATE_BASE_INTERNAL;
        cn.superName = "java/lang/Object";

        // <init>()V
        MethodVisitor init = cn.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(1, 1);
        init.visitEnd();

        // protected abstract BlockState m_7160_()
        cn.visitMethod(Opcodes.ACC_PROTECTED | Opcodes.ACC_ABSTRACT, "m_7160_",
                "()Lnet/minecraft/world/level/block/state/BlockState;", null, null).visitEnd();

        String handlerDesc = "(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;"
                + "Lnet/minecraft/world/phys/shapes/CollisionContext;L" + CIR_INTERNAL + ";)V";

        // m_60742_ (getCollisionShape)
        MethodVisitor mCol = cn.visitMethod(Opcodes.ACC_PUBLIC, "m_60742_", SHAPE_DESC, null, null);
        mCol.visitCode();
        if (includeOtherModHandler && shareCirSlot) {
            // Shared cir slot 4 across two handlers before a single isCancelled() check
            emitCreateCir(mCol, "m_60742_", 4);
            emitCallHandler(mCol, STATE_BASE_INTERNAL, "handler$zza000$other$onGetCollisionShape", handlerDesc, 4);
            emitCallHandler(mCol, STATE_BASE_INTERNAL, "handler$zzb000$slashblade$getCollisionShape", handlerDesc, 4);
            emitCancelCheckReturn(mCol, 4);
        } else {
            int nextSlot = 4;
            if (includeOtherModHandler) {
                emitCreateCir(mCol, "m_60742_", nextSlot);
                emitCallHandler(mCol, STATE_BASE_INTERNAL, "handler$zza000$other$onGetCollisionShape", handlerDesc, nextSlot);
                emitCancelCheckReturn(mCol, nextSlot);
                nextSlot++;
            }
            emitCreateCir(mCol, "m_60742_", nextSlot);
            emitCallHandler(mCol, STATE_BASE_INTERNAL, "handler$zzb000$slashblade$getCollisionShape", handlerDesc, nextSlot);
            emitCancelCheckReturn(mCol, nextSlot);
        }
        mCol.visitFieldInsn(Opcodes.GETSTATIC, "net/minecraft/world/level/block/state/BlockState",
                "DEFAULT_COLLISION_SHAPE", "Lnet/minecraft/world/phys/shapes/VoxelShape;");
        mCol.visitInsn(Opcodes.ARETURN);
        mCol.visitMaxs(6, 6);
        mCol.visitEnd();

        // m_60771_ (getVisualShape)
        MethodVisitor mVis = cn.visitMethod(Opcodes.ACC_PUBLIC, "m_60771_", SHAPE_DESC, null, null);
        mVis.visitCode();
        emitCreateCir(mVis, "m_60771_", 4);
        emitCallHandler(mVis, STATE_BASE_INTERNAL, "handler$zzb000$slashblade$getVisualShape", handlerDesc, 4);
        emitCancelCheckReturn(mVis, 4);
        mVis.visitFieldInsn(Opcodes.GETSTATIC, "net/minecraft/world/level/block/state/BlockState",
                "DEFAULT_VISUAL_SHAPE", "Lnet/minecraft/world/phys/shapes/VoxelShape;");
        mVis.visitInsn(Opcodes.ARETURN);
        mVis.visitMaxs(6, 5);
        mVis.visitEnd();

        if (includeOtherModHandler) {
            MethodVisitor hOther = cn.visitMethod(Opcodes.ACC_PRIVATE,
                    "handler$zza000$other$onGetCollisionShape", handlerDesc, null, null);
            hOther.visitCode();
            Label ret = new Label();
            hOther.visitFieldInsn(Opcodes.GETSTATIC, "net/minecraft/world/level/block/state/BlockState",
                    "OTHER_MOD_CANCEL", "Z");
            hOther.visitJumpInsn(Opcodes.IFEQ, ret);
            hOther.visitVarInsn(Opcodes.ALOAD, 4);
            hOther.visitFieldInsn(Opcodes.GETSTATIC, "net/minecraft/world/level/block/state/BlockState",
                    "OTHER_MOD_SHAPE", "Lnet/minecraft/world/phys/shapes/VoxelShape;");
            hOther.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CIR_INTERNAL,
                    "setReturnValue", "(Ljava/lang/Object;)V", false);
            hOther.visitLabel(ret);
            hOther.visitInsn(Opcodes.RETURN);
            hOther.visitMaxs(2, 5);
            hOther.visitEnd();
        }

        // Exact MixinBlockBehaviour#getCollisionShape bytecode from SlashBladeResharped 1.1.23
        MethodVisitor hCol = cn.visitMethod(Opcodes.ACC_PUBLIC,
                "handler$zzb000$slashblade$getCollisionShape", handlerDesc, null, null);
        hCol.visitCode();
        Label c1 = new Label();
        hCol.visitVarInsn(Opcodes.ALOAD, 0);
        hCol.visitMethodInsn(Opcodes.INVOKEVIRTUAL, STATE_BASE_INTERNAL,
                "m_7160_", "()Lnet/minecraft/world/level/block/state/BlockState;", false);
        hCol.visitFieldInsn(Opcodes.GETSTATIC, "net/minecraft/tags/BlockTags",
                "f_13035_", "Lnet/minecraft/tags/TagKey;");
        hCol.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/world/level/block/state/BlockState",
                "m_204336_", "(Lnet/minecraft/tags/TagKey;)Z", false);
        hCol.visitJumpInsn(Opcodes.IFNE, c1);
        hCol.visitInsn(Opcodes.RETURN);

        hCol.visitLabel(c1);
        Label c2 = new Label();
        hCol.visitVarInsn(Opcodes.ALOAD, 3);
        hCol.visitMethodInsn(Opcodes.INVOKEINTERFACE, "net/minecraft/world/phys/shapes/CollisionContext",
                "m_6226_", "()Z", true);
        hCol.visitJumpInsn(Opcodes.IFEQ, c2);
        hCol.visitInsn(Opcodes.RETURN);

        hCol.visitLabel(c2);
        Label c3 = new Label();
        hCol.visitVarInsn(Opcodes.ALOAD, 3);
        hCol.visitTypeInsn(Opcodes.INSTANCEOF, "net/minecraft/world/phys/shapes/EntityCollisionContext");
        hCol.visitJumpInsn(Opcodes.IFNE, c3);
        hCol.visitInsn(Opcodes.RETURN);

        hCol.visitLabel(c3);
        Label c4 = new Label();
        hCol.visitVarInsn(Opcodes.ALOAD, 3);
        hCol.visitTypeInsn(Opcodes.CHECKCAST, "net/minecraft/world/phys/shapes/EntityCollisionContext");
        hCol.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/world/phys/shapes/EntityCollisionContext",
                "m_193113_", "()Lnet/minecraft/world/entity/Entity;", false);
        hCol.visitTypeInsn(Opcodes.INSTANCEOF, "net/minecraft/world/entity/player/Player");
        hCol.visitJumpInsn(Opcodes.IFNE, c4);
        hCol.visitInsn(Opcodes.RETURN);

        hCol.visitLabel(c4);
        Label c5 = new Label();
        hCol.visitVarInsn(Opcodes.ALOAD, 3);
        hCol.visitTypeInsn(Opcodes.CHECKCAST, "net/minecraft/world/phys/shapes/EntityCollisionContext");
        hCol.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/world/phys/shapes/EntityCollisionContext",
                "m_193113_", "()Lnet/minecraft/world/entity/Entity;", false);
        hCol.visitTypeInsn(Opcodes.CHECKCAST, "net/minecraft/world/entity/player/Player");
        hCol.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/world/entity/player/Player",
                "m_21205_", "()Lnet/minecraft/world/item/ItemStack;", false);
        hCol.visitVarInsn(Opcodes.ASTORE, 5);
        hCol.visitVarInsn(Opcodes.ALOAD, 5);
        hCol.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/world/item/ItemStack",
                "m_41720_", "()Lnet/minecraft/world/item/Item;", false);
        hCol.visitTypeInsn(Opcodes.INSTANCEOF, "mods/flammpfeil/slashblade/item/ItemSlashBlade");
        hCol.visitJumpInsn(Opcodes.IFNE, c5);
        hCol.visitInsn(Opcodes.RETURN);

        hCol.visitLabel(c5);
        hCol.visitVarInsn(Opcodes.ALOAD, 4);
        hCol.visitFieldInsn(Opcodes.GETSTATIC, "net/minecraft/world/level/block/Blocks",
                "f_50616_", "Lnet/minecraft/world/level/block/Block;");
        hCol.visitFieldInsn(Opcodes.GETSTATIC, "net/minecraft/world/level/block/Blocks",
                "f_50616_", "Lnet/minecraft/world/level/block/Block;");
        hCol.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/world/level/block/Block",
                "m_49966_", "()Lnet/minecraft/world/level/block/state/BlockState;", false);
        hCol.visitVarInsn(Opcodes.ALOAD, 1);
        hCol.visitVarInsn(Opcodes.ALOAD, 2);
        hCol.visitVarInsn(Opcodes.ALOAD, 3);
        hCol.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/world/level/block/Block",
                "m_5939_", SlashBladeCollisionBytecodePatcher.BEHAVIOUR_SHAPE_DESC, false);
        hCol.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CIR_INTERNAL,
                "setReturnValue", "(Ljava/lang/Object;)V", false);
        hCol.visitVarInsn(Opcodes.ALOAD, 4);
        hCol.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CIR_INTERNAL, "cancel", "()V", false);
        hCol.visitInsn(Opcodes.RETURN);
        hCol.visitMaxs(6, 6);
        hCol.visitEnd();

        // Exact MixinBlockBehaviour#getVisualShape bytecode from SlashBladeResharped 1.1.23
        MethodVisitor hVis = cn.visitMethod(Opcodes.ACC_PUBLIC,
                "handler$zzb000$slashblade$getVisualShape", handlerDesc, null, null);
        hVis.visitCode();
        Label v1 = new Label();
        hVis.visitVarInsn(Opcodes.ALOAD, 0);
        hVis.visitMethodInsn(Opcodes.INVOKEVIRTUAL, STATE_BASE_INTERNAL,
                "m_7160_", "()Lnet/minecraft/world/level/block/state/BlockState;", false);
        hVis.visitFieldInsn(Opcodes.GETSTATIC, "net/minecraft/tags/BlockTags",
                "f_13035_", "Lnet/minecraft/tags/TagKey;");
        hVis.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/world/level/block/state/BlockState",
                "m_204336_", "(Lnet/minecraft/tags/TagKey;)Z", false);
        hVis.visitJumpInsn(Opcodes.IFNE, v1);
        hVis.visitInsn(Opcodes.RETURN);

        hVis.visitLabel(v1);
        hVis.visitVarInsn(Opcodes.ALOAD, 4);
        hVis.visitFieldInsn(Opcodes.GETSTATIC, "net/minecraft/world/level/block/Blocks",
                "f_50616_", "Lnet/minecraft/world/level/block/Block;");
        hVis.visitFieldInsn(Opcodes.GETSTATIC, "net/minecraft/world/level/block/Blocks",
                "f_50616_", "Lnet/minecraft/world/level/block/Block;");
        hVis.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/world/level/block/Block",
                "m_49966_", "()Lnet/minecraft/world/level/block/state/BlockState;", false);
        hVis.visitVarInsn(Opcodes.ALOAD, 1);
        hVis.visitVarInsn(Opcodes.ALOAD, 2);
        hVis.visitVarInsn(Opcodes.ALOAD, 3);
        hVis.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/world/level/block/Block",
                "m_5909_", SlashBladeCollisionBytecodePatcher.BEHAVIOUR_SHAPE_DESC, false);
        hVis.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CIR_INTERNAL,
                "setReturnValue", "(Ljava/lang/Object;)V", false);
        hVis.visitVarInsn(Opcodes.ALOAD, 4);
        hVis.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CIR_INTERNAL, "cancel", "()V", false);
        hVis.visitInsn(Opcodes.RETURN);
        hVis.visitMaxs(6, 5);
        hVis.visitEnd();

        return cn;
    }

    private static void emitCreateCir(MethodVisitor mv, String id, int slot) {
        mv.visitTypeInsn(Opcodes.NEW, CIR_INTERNAL);
        mv.visitInsn(Opcodes.DUP);
        mv.visitLdcInsn(id);
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, CIR_INTERNAL, "<init>", "(Ljava/lang/String;Z)V", false);
        mv.visitVarInsn(Opcodes.ASTORE, slot);
    }

    private static void emitCallHandler(MethodVisitor mv, String owner, String name, String desc, int slot) {
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        mv.visitVarInsn(Opcodes.ALOAD, 2);
        mv.visitVarInsn(Opcodes.ALOAD, 3);
        mv.visitVarInsn(Opcodes.ALOAD, slot);
        mv.visitMethodInsn(name.contains("$other$") ? Opcodes.INVOKESPECIAL : Opcodes.INVOKEVIRTUAL,
                owner, name, desc, false);
    }

    private static void emitCancelCheckReturn(MethodVisitor mv, int slot) {
        Label after = new Label();
        mv.visitVarInsn(Opcodes.ALOAD, slot);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CIR_INTERNAL, "isCancelled", "()Z", false);
        mv.visitJumpInsn(Opcodes.IFEQ, after);
        mv.visitVarInsn(Opcodes.ALOAD, slot);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CIR_INTERNAL, "getReturnValue", "()Ljava/lang/Object;", false);
        mv.visitTypeInsn(Opcodes.CHECKCAST, "net/minecraft/world/phys/shapes/VoxelShape");
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitLabel(after);
    }

    private static Map<String, byte[]> buildSyntheticSlashBladeEnvironment() {
        Map<String, byte[]> map = new HashMap<>();

        // CallbackInfo + instrumented CallbackInfoReturnable with ALLOC_COUNT
        map.put(CI_INTERNAL, buildSimpleClass(CI_INTERNAL, "java/lang/Object", Opcodes.ACC_PUBLIC, cw -> {
            cw.visitField(Opcodes.ACC_PRIVATE, "cancelled", "Z", null, null).visitEnd();
            MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "(Ljava/lang/String;Z)V", null, null);
            init.visitCode();
            init.visitVarInsn(Opcodes.ALOAD, 0);
            init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
            init.visitInsn(Opcodes.RETURN);
            init.visitMaxs(1, 3);
            init.visitEnd();

            MethodVisitor cancel = cw.visitMethod(Opcodes.ACC_PUBLIC, "cancel", "()V", null, null);
            cancel.visitCode();
            cancel.visitVarInsn(Opcodes.ALOAD, 0);
            cancel.visitInsn(Opcodes.ICONST_1);
            cancel.visitFieldInsn(Opcodes.PUTFIELD, CI_INTERNAL, "cancelled", "Z");
            cancel.visitInsn(Opcodes.RETURN);
            cancel.visitMaxs(2, 1);
            cancel.visitEnd();

            MethodVisitor isCancelled = cw.visitMethod(Opcodes.ACC_PUBLIC, "isCancelled", "()Z", null, null);
            isCancelled.visitCode();
            isCancelled.visitVarInsn(Opcodes.ALOAD, 0);
            isCancelled.visitFieldInsn(Opcodes.GETFIELD, CI_INTERNAL, "cancelled", "Z");
            isCancelled.visitInsn(Opcodes.IRETURN);
            isCancelled.visitMaxs(1, 1);
            isCancelled.visitEnd();
        }));

        map.put(CIR_INTERNAL, buildSimpleClass(CIR_INTERNAL, CI_INTERNAL, Opcodes.ACC_PUBLIC, cw -> {
            cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                    "ALLOC_COUNT", "Ljava/util/concurrent/atomic/AtomicInteger;", null, null).visitEnd();
            cw.visitField(Opcodes.ACC_PRIVATE, "returnValue", "Ljava/lang/Object;", null, null).visitEnd();

            MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
            clinit.visitCode();
            clinit.visitTypeInsn(Opcodes.NEW, "java/util/concurrent/atomic/AtomicInteger");
            clinit.visitInsn(Opcodes.DUP);
            clinit.visitMethodInsn(Opcodes.INVOKESPECIAL,
                    "java/util/concurrent/atomic/AtomicInteger", "<init>", "()V", false);
            clinit.visitFieldInsn(Opcodes.PUTSTATIC, CIR_INTERNAL,
                    "ALLOC_COUNT", "Ljava/util/concurrent/atomic/AtomicInteger;");
            clinit.visitInsn(Opcodes.RETURN);
            clinit.visitMaxs(2, 0);
            clinit.visitEnd();

            MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "(Ljava/lang/String;Z)V", null, null);
            init.visitCode();
            init.visitVarInsn(Opcodes.ALOAD, 0);
            init.visitVarInsn(Opcodes.ALOAD, 1);
            init.visitVarInsn(Opcodes.ILOAD, 2);
            init.visitMethodInsn(Opcodes.INVOKESPECIAL, CI_INTERNAL, "<init>", "(Ljava/lang/String;Z)V", false);
            init.visitFieldInsn(Opcodes.GETSTATIC, CIR_INTERNAL,
                    "ALLOC_COUNT", "Ljava/util/concurrent/atomic/AtomicInteger;");
            init.visitMethodInsn(Opcodes.INVOKEVIRTUAL,
                    "java/util/concurrent/atomic/AtomicInteger", "incrementAndGet", "()I", false);
            init.visitInsn(Opcodes.POP);
            init.visitInsn(Opcodes.RETURN);
            init.visitMaxs(3, 3);
            init.visitEnd();

            MethodVisitor setRet = cw.visitMethod(Opcodes.ACC_PUBLIC, "setReturnValue", "(Ljava/lang/Object;)V", null, null);
            setRet.visitCode();
            setRet.visitVarInsn(Opcodes.ALOAD, 0);
            setRet.visitVarInsn(Opcodes.ALOAD, 1);
            setRet.visitFieldInsn(Opcodes.PUTFIELD, CIR_INTERNAL, "returnValue", "Ljava/lang/Object;");
            setRet.visitVarInsn(Opcodes.ALOAD, 0);
            setRet.visitMethodInsn(Opcodes.INVOKEVIRTUAL, CIR_INTERNAL, "cancel", "()V", false);
            setRet.visitInsn(Opcodes.RETURN);
            setRet.visitMaxs(2, 2);
            setRet.visitEnd();

            MethodVisitor getRet = cw.visitMethod(Opcodes.ACC_PUBLIC, "getReturnValue", "()Ljava/lang/Object;", null, null);
            getRet.visitCode();
            getRet.visitVarInsn(Opcodes.ALOAD, 0);
            getRet.visitFieldInsn(Opcodes.GETFIELD, CIR_INTERNAL, "returnValue", "Ljava/lang/Object;");
            getRet.visitInsn(Opcodes.ARETURN);
            getRet.visitMaxs(1, 1);
            getRet.visitEnd();
        }));

        map.put("net/minecraft/world/level/BlockGetter",
                buildInterface("net/minecraft/world/level/BlockGetter"));
        map.put("net/minecraft/core/BlockPos",
                buildEmptyConcrete("net/minecraft/core/BlockPos", "java/lang/Object"));
        map.put("net/minecraft/world/phys/shapes/VoxelShape",
                buildEmptyConcrete("net/minecraft/world/phys/shapes/VoxelShape", "java/lang/Object"));
        map.put("net/minecraft/tags/TagKey",
                buildEmptyConcrete("net/minecraft/tags/TagKey", "java/lang/Object"));

        map.put("net/minecraft/tags/BlockTags", buildSimpleClass(
                "net/minecraft/tags/BlockTags", "java/lang/Object", Opcodes.ACC_PUBLIC, cw -> {
                    cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                            "f_13035_", "Lnet/minecraft/tags/TagKey;", null, null).visitEnd();
                    MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
                    clinit.visitCode();
                    clinit.visitTypeInsn(Opcodes.NEW, "net/minecraft/tags/TagKey");
                    clinit.visitInsn(Opcodes.DUP);
                    clinit.visitMethodInsn(Opcodes.INVOKESPECIAL, "net/minecraft/tags/TagKey", "<init>", "()V", false);
                    clinit.visitFieldInsn(Opcodes.PUTSTATIC, "net/minecraft/tags/BlockTags",
                            "f_13035_", "Lnet/minecraft/tags/TagKey;");
                    clinit.visitInsn(Opcodes.RETURN);
                    clinit.visitMaxs(2, 0);
                    clinit.visitEnd();
                }));

        // CollisionContext interface + EntityCollisionContext + EntityCollisionContext$Empty + CustomCollisionContext
        map.put("net/minecraft/world/phys/shapes/CollisionContext", buildSimpleClass(
                "net/minecraft/world/phys/shapes/CollisionContext", "java/lang/Object",
                Opcodes.ACC_PUBLIC | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT, cw -> {
                    cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "m_6226_", "()Z", null, null).visitEnd();
                }));

        map.put("test/CustomCollisionContext", buildSimpleClassWithInterfaces(
                "test/CustomCollisionContext", "java/lang/Object",
                new String[]{"net/minecraft/world/phys/shapes/CollisionContext"}, cw -> {
                    emitDefaultCtor(cw, "java/lang/Object");
                    MethodVisitor desc = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_6226_", "()Z", null, null);
                    desc.visitCode();
                    desc.visitInsn(Opcodes.ICONST_0);
                    desc.visitInsn(Opcodes.IRETURN);
                    desc.visitMaxs(1, 1);
                    desc.visitEnd();
                }));

        map.put("net/minecraft/world/entity/Entity",
                buildEmptyConcrete("net/minecraft/world/entity/Entity", "java/lang/Object"));
        map.put("net/minecraft/world/item/Item",
                buildEmptyConcrete("net/minecraft/world/item/Item", "java/lang/Object"));
        map.put("mods/flammpfeil/slashblade/item/ItemSlashBlade",
                buildEmptyConcrete("mods/flammpfeil/slashblade/item/ItemSlashBlade", "net/minecraft/world/item/Item"));

        map.put("net/minecraft/world/item/ItemStack", buildSimpleClass(
                "net/minecraft/world/item/ItemStack", "java/lang/Object", Opcodes.ACC_PUBLIC, cw -> {
                    cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "item",
                            "Lnet/minecraft/world/item/Item;", null, null).visitEnd();
                    MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>",
                            "(Lnet/minecraft/world/item/Item;)V", null, null);
                    init.visitCode();
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitVarInsn(Opcodes.ALOAD, 1);
                    init.visitFieldInsn(Opcodes.PUTFIELD, "net/minecraft/world/item/ItemStack",
                            "item", "Lnet/minecraft/world/item/Item;");
                    init.visitInsn(Opcodes.RETURN);
                    init.visitMaxs(2, 2);
                    init.visitEnd();

                    MethodVisitor getItem = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_41720_",
                            "()Lnet/minecraft/world/item/Item;", null, null);
                    getItem.visitCode();
                    getItem.visitVarInsn(Opcodes.ALOAD, 0);
                    getItem.visitFieldInsn(Opcodes.GETFIELD, "net/minecraft/world/item/ItemStack",
                            "item", "Lnet/minecraft/world/item/Item;");
                    getItem.visitInsn(Opcodes.ARETURN);
                    getItem.visitMaxs(1, 1);
                    getItem.visitEnd();
                }));

        map.put("net/minecraft/world/entity/player/Player", buildSimpleClass(
                "net/minecraft/world/entity/player/Player", "net/minecraft/world/entity/Entity",
                Opcodes.ACC_PUBLIC, cw -> {
                    cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "mainHand",
                            "Lnet/minecraft/world/item/ItemStack;", null, null).visitEnd();
                    MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>",
                            "(Lnet/minecraft/world/item/ItemStack;)V", null, null);
                    init.visitCode();
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitMethodInsn(Opcodes.INVOKESPECIAL, "net/minecraft/world/entity/Entity",
                            "<init>", "()V", false);
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitVarInsn(Opcodes.ALOAD, 1);
                    init.visitFieldInsn(Opcodes.PUTFIELD, "net/minecraft/world/entity/player/Player",
                            "mainHand", "Lnet/minecraft/world/item/ItemStack;");
                    init.visitInsn(Opcodes.RETURN);
                    init.visitMaxs(2, 2);
                    init.visitEnd();

                    MethodVisitor getHand = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_21205_",
                            "()Lnet/minecraft/world/item/ItemStack;", null, null);
                    getHand.visitCode();
                    getHand.visitVarInsn(Opcodes.ALOAD, 0);
                    getHand.visitFieldInsn(Opcodes.GETFIELD, "net/minecraft/world/entity/player/Player",
                            "mainHand", "Lnet/minecraft/world/item/ItemStack;");
                    getHand.visitInsn(Opcodes.ARETURN);
                    getHand.visitMaxs(1, 1);
                    getHand.visitEnd();
                }));

        map.put("net/minecraft/world/phys/shapes/EntityCollisionContext$1", buildSimpleClass(
                "net/minecraft/world/phys/shapes/EntityCollisionContext$1",
                "net/minecraft/world/phys/shapes/EntityCollisionContext",
                Opcodes.ACC_PUBLIC, cw -> {
                    MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
                    init.visitCode();
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitInsn(Opcodes.ACONST_NULL);
                    init.visitInsn(Opcodes.ICONST_0);
                    init.visitMethodInsn(Opcodes.INVOKESPECIAL,
                            "net/minecraft/world/phys/shapes/EntityCollisionContext",
                            "<init>", "(Lnet/minecraft/world/entity/Entity;Z)V", false);
                    init.visitInsn(Opcodes.RETURN);
                    init.visitMaxs(3, 1);
                    init.visitEnd();
                }));

        map.put("net/minecraft/world/phys/shapes/EntityCollisionContext", buildSimpleClassWithInterfaces(
                "net/minecraft/world/phys/shapes/EntityCollisionContext", "java/lang/Object",
                new String[]{"net/minecraft/world/phys/shapes/CollisionContext"}, cw -> {
                    cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                            "EMPTY", "Lnet/minecraft/world/phys/shapes/CollisionContext;", null, null).visitEnd();
                    cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL,
                            "entity", "Lnet/minecraft/world/entity/Entity;", null, null).visitEnd();
                    cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL,
                            "descending", "Z", null, null).visitEnd();

                    MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
                    clinit.visitCode();
                    clinit.visitTypeInsn(Opcodes.NEW, "net/minecraft/world/phys/shapes/EntityCollisionContext$1");
                    clinit.visitInsn(Opcodes.DUP);
                    clinit.visitMethodInsn(Opcodes.INVOKESPECIAL,
                            "net/minecraft/world/phys/shapes/EntityCollisionContext$1", "<init>", "()V", false);
                    clinit.visitFieldInsn(Opcodes.PUTSTATIC,
                            "net/minecraft/world/phys/shapes/EntityCollisionContext",
                            "EMPTY", "Lnet/minecraft/world/phys/shapes/CollisionContext;");
                    clinit.visitInsn(Opcodes.RETURN);
                    clinit.visitMaxs(2, 0);
                    clinit.visitEnd();

                    MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>",
                            "(Lnet/minecraft/world/entity/Entity;Z)V", null, null);
                    init.visitCode();
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitVarInsn(Opcodes.ALOAD, 1);
                    init.visitFieldInsn(Opcodes.PUTFIELD,
                            "net/minecraft/world/phys/shapes/EntityCollisionContext",
                            "entity", "Lnet/minecraft/world/entity/Entity;");
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitVarInsn(Opcodes.ILOAD, 2);
                    init.visitFieldInsn(Opcodes.PUTFIELD,
                            "net/minecraft/world/phys/shapes/EntityCollisionContext", "descending", "Z");
                    init.visitInsn(Opcodes.RETURN);
                    init.visitMaxs(2, 3);
                    init.visitEnd();

                    MethodVisitor getEnt = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_193113_",
                            "()Lnet/minecraft/world/entity/Entity;", null, null);
                    getEnt.visitCode();
                    getEnt.visitVarInsn(Opcodes.ALOAD, 0);
                    getEnt.visitFieldInsn(Opcodes.GETFIELD,
                            "net/minecraft/world/phys/shapes/EntityCollisionContext",
                            "entity", "Lnet/minecraft/world/entity/Entity;");
                    getEnt.visitInsn(Opcodes.ARETURN);
                    getEnt.visitMaxs(1, 1);
                    getEnt.visitEnd();

                    MethodVisitor isDesc = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_6226_", "()Z", null, null);
                    isDesc.visitCode();
                    isDesc.visitVarInsn(Opcodes.ALOAD, 0);
                    isDesc.visitFieldInsn(Opcodes.GETFIELD,
                            "net/minecraft/world/phys/shapes/EntityCollisionContext", "descending", "Z");
                    isDesc.visitInsn(Opcodes.IRETURN);
                    isDesc.visitMaxs(1, 1);
                    isDesc.visitEnd();
                }));

        map.put("net/minecraft/world/level/block/Block", buildSimpleClass(
                "net/minecraft/world/level/block/Block", "java/lang/Object", Opcodes.ACC_PUBLIC, cw -> {
                    emitDefaultCtor(cw, "java/lang/Object");
                    MethodVisitor defState = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_49966_",
                            "()Lnet/minecraft/world/level/block/state/BlockState;", null, null);
                    defState.visitCode();
                    defState.visitInsn(Opcodes.ACONST_NULL);
                    defState.visitInsn(Opcodes.ARETURN);
                    defState.visitMaxs(1, 1);
                    defState.visitEnd();

                    MethodVisitor col = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_5939_",
                            SlashBladeCollisionBytecodePatcher.BEHAVIOUR_SHAPE_DESC, null, null);
                    col.visitCode();
                    col.visitFieldInsn(Opcodes.GETSTATIC, "net/minecraft/world/level/block/Blocks",
                            "AIR_COLLISION_SHAPE", "Lnet/minecraft/world/phys/shapes/VoxelShape;");
                    col.visitInsn(Opcodes.ARETURN);
                    col.visitMaxs(1, 5);
                    col.visitEnd();

                    MethodVisitor vis = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_5909_",
                            SlashBladeCollisionBytecodePatcher.BEHAVIOUR_SHAPE_DESC, null, null);
                    vis.visitCode();
                    vis.visitFieldInsn(Opcodes.GETSTATIC, "net/minecraft/world/level/block/Blocks",
                            "AIR_VISUAL_SHAPE", "Lnet/minecraft/world/phys/shapes/VoxelShape;");
                    vis.visitInsn(Opcodes.ARETURN);
                    vis.visitMaxs(1, 5);
                    vis.visitEnd();
                }));

        map.put("net/minecraft/world/level/block/Blocks", buildSimpleClass(
                "net/minecraft/world/level/block/Blocks", "java/lang/Object", Opcodes.ACC_PUBLIC, cw -> {
                    cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                            "f_50616_", "Lnet/minecraft/world/level/block/Block;", null, null).visitEnd();
                    cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                            "AIR_COLLISION_SHAPE", "Lnet/minecraft/world/phys/shapes/VoxelShape;", null, null).visitEnd();
                    cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                            "AIR_VISUAL_SHAPE", "Lnet/minecraft/world/phys/shapes/VoxelShape;", null, null).visitEnd();
                    MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
                    clinit.visitCode();
                    clinit.visitTypeInsn(Opcodes.NEW, "net/minecraft/world/level/block/Block");
                    clinit.visitInsn(Opcodes.DUP);
                    clinit.visitMethodInsn(Opcodes.INVOKESPECIAL,
                            "net/minecraft/world/level/block/Block", "<init>", "()V", false);
                    clinit.visitFieldInsn(Opcodes.PUTSTATIC, "net/minecraft/world/level/block/Blocks",
                            "f_50616_", "Lnet/minecraft/world/level/block/Block;");
                    emitNewVoxelShapeStatic(clinit, "net/minecraft/world/level/block/Blocks", "AIR_COLLISION_SHAPE");
                    emitNewVoxelShapeStatic(clinit, "net/minecraft/world/level/block/Blocks", "AIR_VISUAL_SHAPE");
                    clinit.visitInsn(Opcodes.RETURN);
                    clinit.visitMaxs(2, 0);
                    clinit.visitEnd();
                }));

        map.put("net/minecraft/world/level/block/state/BlockState", buildSimpleClass(
                "net/minecraft/world/level/block/state/BlockState", STATE_BASE_INTERNAL,
                Opcodes.ACC_PUBLIC, cw -> {
                    cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                            "DEFAULT_COLLISION_SHAPE", "Lnet/minecraft/world/phys/shapes/VoxelShape;", null, null).visitEnd();
                    cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                            "DEFAULT_VISUAL_SHAPE", "Lnet/minecraft/world/phys/shapes/VoxelShape;", null, null).visitEnd();
                    cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                            "OTHER_MOD_SHAPE", "Lnet/minecraft/world/phys/shapes/VoxelShape;", null, null).visitEnd();
                    cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                            "OTHER_MOD_CANCEL", "Z", null, null).visitEnd();
                    cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "leaves", "Z", null, null).visitEnd();

                    MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
                    clinit.visitCode();
                    emitNewVoxelShapeStatic(clinit, "net/minecraft/world/level/block/state/BlockState",
                            "DEFAULT_COLLISION_SHAPE");
                    emitNewVoxelShapeStatic(clinit, "net/minecraft/world/level/block/state/BlockState",
                            "DEFAULT_VISUAL_SHAPE");
                    emitNewVoxelShapeStatic(clinit, "net/minecraft/world/level/block/state/BlockState",
                            "OTHER_MOD_SHAPE");
                    clinit.visitInsn(Opcodes.RETURN);
                    clinit.visitMaxs(2, 0);
                    clinit.visitEnd();

                    MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "(Z)V", null, null);
                    init.visitCode();
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitMethodInsn(Opcodes.INVOKESPECIAL, STATE_BASE_INTERNAL, "<init>", "()V", false);
                    init.visitVarInsn(Opcodes.ALOAD, 0);
                    init.visitVarInsn(Opcodes.ILOAD, 1);
                    init.visitFieldInsn(Opcodes.PUTFIELD, "net/minecraft/world/level/block/state/BlockState",
                            "leaves", "Z");
                    init.visitInsn(Opcodes.RETURN);
                    init.visitMaxs(2, 2);
                    init.visitEnd();

                    MethodVisitor asState = cw.visitMethod(Opcodes.ACC_PROTECTED, "m_7160_",
                            "()Lnet/minecraft/world/level/block/state/BlockState;", null, null);
                    asState.visitCode();
                    asState.visitVarInsn(Opcodes.ALOAD, 0);
                    asState.visitInsn(Opcodes.ARETURN);
                    asState.visitMaxs(1, 1);
                    asState.visitEnd();

                    MethodVisitor isTag = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_204336_",
                            "(Lnet/minecraft/tags/TagKey;)Z", null, null);
                    isTag.visitCode();
                    Label falseLbl = new Label();
                    isTag.visitVarInsn(Opcodes.ALOAD, 1);
                    isTag.visitFieldInsn(Opcodes.GETSTATIC, "net/minecraft/tags/BlockTags",
                            "f_13035_", "Lnet/minecraft/tags/TagKey;");
                    isTag.visitJumpInsn(Opcodes.IF_ACMPNE, falseLbl);
                    isTag.visitVarInsn(Opcodes.ALOAD, 0);
                    isTag.visitFieldInsn(Opcodes.GETFIELD, "net/minecraft/world/level/block/state/BlockState",
                            "leaves", "Z");
                    isTag.visitInsn(Opcodes.IRETURN);
                    isTag.visitLabel(falseLbl);
                    isTag.visitInsn(Opcodes.ICONST_0);
                    isTag.visitInsn(Opcodes.IRETURN);
                    isTag.visitMaxs(2, 2);
                    isTag.visitEnd();
                }));

        return map;
    }

    private static void emitNewVoxelShapeStatic(MethodVisitor mv, String owner, String field) {
        mv.visitTypeInsn(Opcodes.NEW, "net/minecraft/world/phys/shapes/VoxelShape");
        mv.visitInsn(Opcodes.DUP);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "net/minecraft/world/phys/shapes/VoxelShape", "<init>", "()V", false);
        mv.visitFieldInsn(Opcodes.PUTSTATIC, owner, field, "Lnet/minecraft/world/phys/shapes/VoxelShape;");
    }

    @FunctionalInterface
    private interface ClassBodyWriter {
        void accept(ClassWriter cw);
    }

    private static byte[] buildSimpleClass(String internalName, String superName, int access, ClassBodyWriter body) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V17, access | ((access & Opcodes.ACC_INTERFACE) == 0 ? Opcodes.ACC_SUPER : 0),
                internalName, null, superName, null);
        body.accept(cw);
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildSimpleClassWithInterfaces(
            String internalName, String superName, String[] interfaces, ClassBodyWriter body) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, internalName, null, superName, interfaces);
        body.accept(cw);
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildInterface(String internalName) {
        return buildSimpleClass(internalName, "java/lang/Object",
                Opcodes.ACC_PUBLIC | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT, cw -> {});
    }

    private static byte[] buildEmptyConcrete(String internalName, String superName) {
        return buildSimpleClass(internalName, superName, Opcodes.ACC_PUBLIC, cw -> emitDefaultCtor(cw, superName));
    }

    private static void emitDefaultCtor(ClassWriter cw, String superName) {
        MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, superName, "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(1, 1);
        init.visitEnd();
    }

    private static final class IsolatedMapClassLoader extends ClassLoader {
        private final Map<String, byte[]> defs;

        IsolatedMapClassLoader(Map<String, byte[]> defs) {
            super(PotsSlashBladeCitadelSmokeTest.class.getClassLoader());
            this.defs = defs;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null) {
                    byte[] custom = defs.get(name.replace('.', '/'));
                    if (custom != null) {
                        loaded = defineClass(name, custom, 0, custom.length);
                    } else {
                        loaded = super.loadClass(name, false);
                    }
                }
                if (resolve) {
                    resolveClass(loaded);
                }
                return loaded;
            }
        }
    }

    private static void checkSame(Object actual, Object expected, String label) {
        if (actual != expected) {
            throw new AssertionError(label + ": expected " + expected + ", got " + actual);
        }
    }

    private static void checkInt(int actual, int expected, String label) {
        if (actual != expected) {
            throw new AssertionError(label + ": expected " + expected + ", got " + actual);
        }
    }
}
