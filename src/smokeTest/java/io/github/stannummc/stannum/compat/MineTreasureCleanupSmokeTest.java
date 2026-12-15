package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.TestPaths;
import com.google.common.collect.ImmutableList;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import io.github.stannummc.stannum.engine.ModDetector;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import sun.misc.Unsafe;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Offline verification for Mine Treasure ghost chest skin cleanup, orphan self-healing,
 * Lootr barrel-conversion race safety, BytecodeProbe inline lowcodefml TOML parsing,
 * chunk-load safety, leak hygiene, circuit-breaker fallback, and kill-switch behavior.
 */
public final class MineTreasureCleanupSmokeTest {
    private static final String ON_REMOVE_DESC =
            "(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;"
                    + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)V";

    private static final Unsafe UNSAFE = resolveUnsafe();
    private static final Field FIELD_ENTITY_LEVEL = findField(Entity.class, "f_19853_");
    private static final Field FIELD_ENTITY_POS = findField(Entity.class, "f_19825_");
    private static final Field FIELD_ENTITY_TAGS = findField(Entity.class, "f_19841_");
    private static final Field FIELD_ENTITY_PASSENGERS = findField(Entity.class, "f_19823_");
    private static final Field FIELD_ENTITY_REMOVAL = findField(Entity.class, "f_146795_");
    private static final Field FIELD_LEVEL_CLIENT = findField(Level.class, "f_46443_");
    private static final Field FIELD_STATE_OWNER = findField(StateHolder.class, "f_61112_");

    public static void main(String[] args) throws Exception {
        markBootstrapped();
        if (args.length == 1 && "--check-disabled-flag".equals(args[0])) {
            testKillSwitchDisabled();
            System.out.println("PASS: -Dstannum.mineTreasureCleanup=false disables all hooks cleanly.");
            return;
        }
        testBytecodeProbeRealJarsAndTomlVariants();
        testDedicatedServerAndLootrIsolation();
        testLootrConversionRacePreservesSkin();
        testBarrelAndLootrBarrelBreakCleanupIncludingStackedAndNegative();
        testOrphanSelfHealingGracePeriodAndReentrancy();
        testOrphanSweepRotatesAcrossDimensions();
        testUnloadedChunkAndBuildHeightNeverForceLoad();
        testNonMineTreasureEntitiesUntouched();
        testQueueCapDrainBoundAndLifecycleLeakHygiene();
        testFaultInjectionCircuitBreakerAndOptimizationWarnings();
        System.out.println("PASS: MineTreasureCleanup verified (real mine-treasure/lootr BytecodeProbe contracts, "
                + "Lootr conversion race preservation, vanilla & Lootr barrel break cleanup incl. stacked/negative coords, "
                + "orphan self-healing + grace period + EventLeave re-entrancy, unloaded-chunk/build-height safety, "
                + "non-MT entity isolation, queue cap/unload/stop hygiene, and fault-injection circuit breaker).");
    }

    private static void testBytecodeProbeRealJarsAndTomlVariants() throws Exception {
        Path modsDir = locateModsDir();
        Path mtJar = modsDir.resolve("mine-treasure-1.3.2.jar");
        Path lootrJar = modsDir.resolve("lootr-forge-1.20-0.7.34.89.jar");
        require(Files.isRegularFile(mtJar), "Expected mine-treasure-1.3.2.jar at " + mtJar);
        require(Files.isRegularFile(lootrJar), "Expected lootr-forge-1.20-0.7.34.89.jar at " + lootrJar);

        try (URLClassLoader loader = new URLClassLoader(
                new URL[]{mtJar.toUri().toURL(), lootrJar.toUri().toURL()},
                MineTreasureCleanupSmokeTest.class.getClassLoader())) {
            BytecodeProbe probe = BytecodeProbe.fromClassLoader(loader);

            ModDetector.ModMetadata mtMeta = probe.findMod("mr_mine_treasure");
            require(mtMeta != null, "BytecodeProbe must detect mr_mine_treasure from lowcodefml inline mods.toml");
            require("mr_mine_treasure".equals(mtMeta.modId()), "Unexpected modId: " + mtMeta.modId());
            require("1.3.2".equals(mtMeta.version()), "Expected version 1.3.2, got: " + mtMeta.version());
            require(mtMeta.source() == ModDetector.Source.MODS_TOML, "Expected MODS_TOML source");

            ModDetector.ModMetadata lootrMeta = probe.findMod("lootr");
            require(lootrMeta != null, "BytecodeProbe must still detect standard [[mods]] lootr");
            require("lootr".equals(lootrMeta.modId()), "Unexpected lootr modId: " + lootrMeta.modId());

            String barrelClass = "net.minecraft.world.level.block.BarrelBlock";
            String lootrBarrelClass = MineTreasureCleanup.LOOTR_BARREL_CLASS_NAME;
            require(probe.hasMethod(barrelClass, "m_6810_", ON_REMOVE_DESC),
                    "Vanilla BarrelBlock must declare m_6810_");
            require(probe.hasMethod(lootrBarrelClass, "m_6810_", ON_REMOVE_DESC),
                    "LootrBarrelBlock must declare m_6810_");
            ClassNode lootrNode = probe.findClass(lootrBarrelClass);
            require(lootrNode != null && "net/minecraft/world/level/block/BarrelBlock".equals(lootrNode.superName),
                    "LootrBarrelBlock must extend BarrelBlock, got: " + (lootrNode == null ? "null" : lootrNode.superName));
            require(!probe.methodCalls(lootrBarrelClass, "m_6810_", ON_REMOVE_DESC,
                            "net/minecraft/world/level/block/BarrelBlock", "m_6810_", ON_REMOVE_DESC),
                    "LootrBarrelBlock.m_6810_ overrides without calling super.m_6810_");

            // Also verify dungeons-and-taverns inline mods.toml if present
            Path dtJar = modsDir.resolve("dungeons-and-taverns-pillager-outpost-rework-1.1 [Forge].jar");
            if (Files.isRegularFile(dtJar)) {
                try (URLClassLoader dtLoader = new URLClassLoader(new URL[]{dtJar.toUri().toURL()}, null)) {
                    ModDetector.ModMetadata dtMeta = BytecodeProbe.fromClassLoader(dtLoader)
                            .findMod("mr_dungeons_andtavernspillageroutpostrework");
                    require(dtMeta != null && "1.1".equals(dtMeta.version()),
                            "Expected dungeons-and-taverns inline mods.toml to parse cleanly");
                }
            }

            // Verify real LootrBarrelBlock instance matches MineTreasureCleanup.isBarrelBlock
            Class<?> loadedLootrBarrel = Class.forName(lootrBarrelClass, false, loader);
            Block lootrBarrelInstance = (Block) UNSAFE.allocateInstance(loadedLootrBarrel);
            require(MineTreasureCleanup.isBarrelBlock(lootrBarrelInstance),
                    "isBarrelBlock must return true for real LootrBarrelBlock");
        }

        // Verify synthetic TOML edge cases: single-quoted [[mods]], double-quoted inline mods,
        // commented mods=[...], triple-quoted description containing fake mods=[...], trailing comments
        String edgeToml = """
                # mods = [ { modId = 'commented_out', version = '9.9' } ]
                [[mods]]
                modId = 'single_quoted_block'
                version = '2.3.4'
                description = '''
                mods = [
                  { modId = 'fake_in_desc', version = '0.0' }
                ]
                '''
                [[dependencies.single_quoted_block]]
                modId = "forge"
                version = "47"
                mods = [
                    { description = "contains , { } [ ] and version = 'fake'", modId = "inline_double", version = "5.6.7" }, # trailing comment
                    { modId = 'inline_single', version = '8.9.0' # inline comment
                    }
                ]
                """;
        BytecodeProbe syntheticProbe = BytecodeProbe.fromClassLoader(syntheticTomlClassLoader(edgeToml));
        ModDetector.ModMetadata singleBlock = syntheticProbe.findMod("single_quoted_block");
        require(singleBlock != null && "2.3.4".equals(singleBlock.version()),
                "Single-quoted [[mods]] failed: " + singleBlock);
        ModDetector.ModMetadata inlineDouble = syntheticProbe.findMod("inline_double");
        require(inlineDouble != null && "5.6.7".equals(inlineDouble.version()),
                "Double-quoted inline mods failed: " + inlineDouble);
        ModDetector.ModMetadata inlineSingle = syntheticProbe.findMod("inline_single");
        require(inlineSingle != null && "8.9.0".equals(inlineSingle.version()),
                "Single-quoted inline mods failed: " + inlineSingle);
        require(syntheticProbe.findMod("commented_out") == null, "Commented mods array must be ignored");
        require(syntheticProbe.findMod("fake_in_desc") == null, "Fake mods inside triple-quoted string must be ignored");
        require(syntheticProbe.findMod("forge") == null, "Dependency modId must not be registered as mod");
    }

    private static void testDedicatedServerAndLootrIsolation() throws Exception {
        BytecodeProbe selfProbe = BytecodeProbe.fromClassLoader(MineTreasureCleanup.class.getClassLoader());
        String[] serverClasses = new String[]{
                "io.github.stannummc.stannum.compat.MineTreasureCleanup",
                "io.github.stannummc.stannum.compat.OptimizationWarnings",
                "io.github.stannummc.stannum.mixin.minetreasure.MineTreasureBarrelRemoveMixin",
                "io.github.stannummc.stannum.mixin.minetreasure.MineTreasureLootrBarrelRemoveMixin"
        };
        for (String cls : serverClasses) {
            ClassNode node = selfProbe.findClass(cls);
            require(node != null, "Expected compiled class on classpath: " + cls);
            String raw = readRawClassString(cls);
            require(!raw.contains("net/minecraft/client/") && !raw.contains("net/minecraftforge/client/"),
                    cls + " must be 100% dedicated-server safe (no client-only class references)");
            if (cls.endsWith("MineTreasureLootrBarrelRemoveMixin")) {
                require(!raw.contains("Lnoobanidus/mods/lootr/"),
                        "MineTreasureLootrBarrelRemoveMixin must not reference Lootr types directly");
            }
        }
    }

    private static String readRawClassString(String dotClassName) throws Exception {
        String resource = dotClassName.replace('.', '/') + ".class";
        try (InputStream in = MineTreasureCleanup.class.getClassLoader().getResourceAsStream(resource)) {
            require(in != null, "Missing class resource: " + resource);
            return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }

    private static final String TEST_INTERNAL =
            "io/github/stannummc/stannum/compat/MineTreasureCleanupSmokeTest";
    private static final Map<ServerLevel, LevelState> LEVEL_STATES = new IdentityHashMap<>();
    private static final Map<ServerChunkCache, LevelState> CHUNK_CACHE_STATES = new IdentityHashMap<>();
    private static final Map<Entity, EntityState> ENTITY_STATES = new IdentityHashMap<>();
    private static final DynamicFixtures FIXTURES = new DynamicFixtures();

    private static final class LevelState {
        final ServerLevel level;
        final ServerChunkCache chunkCache;
        final LevelChunk dummyChunk;
        long gameTime;
        final Map<BlockPos, Block> blocks = new HashMap<>();
        final List<Entity> entities = new ArrayList<>();
        final Set<Long> unloadedChunks = new HashSet<>();
        final Set<BlockPos> outsideBuildHeightPositions = new HashSet<>();
        int unsafeGetBlockStateCalls;
        boolean throwOnGetBlockState;

        LevelState(ServerLevel level, ServerChunkCache chunkCache, LevelChunk dummyChunk, long gameTime) {
            this.level = level;
            this.chunkCache = chunkCache;
            this.dummyChunk = dummyChunk;
            this.gameTime = gameTime;
        }

        void setBlock(BlockPos pos, Block block) {
            blocks.put(pos.m_7949_(), block);
        }
    }

    private static final class EntityState {
        int discardCalls;
        boolean fireLeaveEventOnDiscard;
    }

    private static void testLootrConversionRacePreservesSkin() throws Exception {
        MineTreasureCleanup.resetForTest();
        LevelState state = newFakeLevel(100L);
        ServerLevel level = state.level;
        BlockPos pos = new BlockPos(10, 64, -20);
        Block vanillaBarrel = allocateBarrel();
        Block lootrBarrel = allocateLootrBarrelSubclass();
        Block air = allocatePlainBlock();

        state.setBlock(pos, vanillaBarrel);
        Display.TextDisplay label = spawnLegendaryLabel(state, pos);
        Display.ItemDisplay skin = spawnMtSkin(state, pos, 1.025D, label);
        AreaEffectCloud cloud = spawnMtCloud(state, pos, "mt.leg");

        // Tick 100: Lootr TileTicker calls removeBlock(pos, false) -> onRemove fires with AIR
        state.setBlock(pos, air);
        MineTreasureCleanup.onBarrelRemoved(stateOf(vanillaBarrel), level, pos, stateOf(air));
        // Next instruction same tick: Lootr places LootrBarrelBlock at pos!
        state.setBlock(pos, lootrBarrel);

        // Same-tick ServerTickEvent(END) must NOT discard (readyGameTime == 101)
        MineTreasureCleanup.onServerTick(new TickEvent.ServerTickEvent(TickEvent.Phase.END, () -> true, null));
        require(!skin.m_213877_() && !label.m_213877_() && !cloud.m_213877_(),
                "Same-tick event must preserve entities during Lootr conversion");
        require(MineTreasureCleanup.pendingCountForTest(level) == 1,
                "Pending entry should still wait for gameTime + 1");

        // Next tick (101): LootrBarrelBlock is present -> entities MUST be preserved!
        state.gameTime = 101L;
        MineTreasureCleanup.onServerTick(new TickEvent.ServerTickEvent(TickEvent.Phase.END, () -> true, null));
        require(!skin.m_213877_() && !label.m_213877_() && !cloud.m_213877_(),
                "Lootr conversion succeeded: skin, label, and cloud MUST stay alive!");
        require(MineTreasureCleanup.pendingCountForTest(level) == 0,
                "Pending queue should drain cleanly after checking converted Lootr barrel");
    }

    private static void testBarrelAndLootrBarrelBreakCleanupIncludingStackedAndNegative() throws Exception {
        MineTreasureCleanup.resetForTest();
        LevelState state = newFakeLevel(200L);
        ServerLevel level = state.level;
        Block vanillaBarrel = allocateBarrel();
        Block lootrBarrel = allocateLootrBarrelSubclass();
        Block air = allocatePlainBlock();

        // 1) Vanilla barrel break at negative coordinates with east/west Y offset (+1.075)
        BlockPos negPos = new BlockPos(-15, -32, -8);
        state.setBlock(negPos, vanillaBarrel);
        Display.TextDisplay negLabel = spawnLegendaryLabel(state, negPos);
        Display.ItemDisplay negSkin = spawnMtSkin(state, negPos, 1.075D, negLabel);
        AreaEffectCloud negCloud = spawnMtCloud(state, negPos, "mt.epic");

        // Same-block property change (e.g. OPEN false->true) must NOT enqueue
        MineTreasureCleanup.onBarrelRemoved(stateOf(vanillaBarrel), level, negPos, stateOf(vanillaBarrel));
        require(MineTreasureCleanup.pendingCountForTest(level) == 0,
                "Same-block state update must not enqueue removal");

        // Actual break to air
        state.setBlock(negPos, air);
        MineTreasureCleanup.onBarrelRemoved(stateOf(vanillaBarrel), level, negPos, stateOf(air));
        state.gameTime = 201L;
        MineTreasureCleanup.onServerTick(new TickEvent.ServerTickEvent(TickEvent.Phase.END, () -> true, null));
        require(negSkin.m_213877_() && entityState(negSkin).discardCalls == 1, "Vanilla break must discard skin");
        require(negLabel.m_213877_() && entityState(negLabel).discardCalls == 1,
                "Vanilla break must discard legendary label");
        require(negCloud.m_213877_() && entityState(negCloud).discardCalls == 1,
                "Vanilla break must discard marker cloud");

        // 2) Stacked vertical Lootr barrels at y=63, y=64, y=65: breaking y=64 must ONLY clean y=64!
        BlockPos below = new BlockPos(5, 63, 5);
        BlockPos middle = new BlockPos(5, 64, 5);
        BlockPos above = new BlockPos(5, 65, 5);
        state.setBlock(below, lootrBarrel);
        state.setBlock(middle, lootrBarrel);
        state.setBlock(above, lootrBarrel);

        Display.ItemDisplay belowSkin = spawnMtSkin(state, below, 1.075D, null);
        AreaEffectCloud belowCloud = spawnMtCloud(state, below, "mt.com");
        Display.TextDisplay midLabel = spawnLegendaryLabel(state, middle);
        Display.ItemDisplay midSkin = spawnMtSkin(state, middle, 1.045D, midLabel);
        AreaEffectCloud midCloud = spawnMtCloud(state, middle, "mt.rare");
        Display.ItemDisplay aboveSkin = spawnMtSkin(state, above, 1.025D, null);
        AreaEffectCloud aboveCloud = spawnMtCloud(state, above, "mt.com");

        state.setBlock(middle, air);
        MineTreasureCleanup.onBarrelRemoved(stateOf(lootrBarrel), level, middle, stateOf(air));
        state.gameTime = 202L;
        MineTreasureCleanup.onServerTick(new TickEvent.ServerTickEvent(TickEvent.Phase.END, () -> true, null));

        require(midSkin.m_213877_() && midLabel.m_213877_() && midCloud.m_213877_(),
                "LootrBarrelBlock break must discard middle skin, label, and cloud");
        require(!belowSkin.m_213877_() && !belowCloud.m_213877_(),
                "Stacked barrel below MUST remain completely untouched");
        require(!aboveSkin.m_213877_() && !aboveCloud.m_213877_(),
                "Stacked barrel above MUST remain completely untouched");
    }

    private static void testOrphanSelfHealingGracePeriodAndReentrancy() throws Exception {
        MineTreasureCleanup.resetForTest();
        LevelState state = newFakeLevel(300L);
        ServerLevel level = state.level;
        Block lootrBarrel = allocateLootrBarrelSubclass();
        Block air = allocatePlainBlock();

        // Orphaned ghost skin over air (with re-entrant EntityLeaveLevelEvent firing during discard!)
        BlockPos orphanPos = new BlockPos(30, 70, 40);
        state.setBlock(orphanPos, air);
        Display.TextDisplay orphanLabel = spawnLegendaryLabel(state, orphanPos);
        Display.ItemDisplay orphanSkin = spawnMtSkin(state, orphanPos, 1.025D, orphanLabel);
        entityState(orphanSkin).fireLeaveEventOnDiscard = true;
        orphanSkin.f_19797_ = 0;
        AreaEffectCloud orphanCloud = spawnMtCloud(state, orphanPos, "mt.leg");

        // Intact chest skin over LootrBarrelBlock (must NEVER be removed!)
        BlockPos intactPos = new BlockPos(35, 70, 40);
        state.setBlock(intactPos, lootrBarrel);
        Display.ItemDisplay intactSkin = spawnMtSkin(state, intactPos, 1.075D, null);
        intactSkin.f_19797_ = 50;
        AreaEffectCloud intactCloud = spawnMtCloud(state, intactPos, "mt.com");

        MineTreasureCleanup.onEntityJoin(new EntityJoinLevelEvent(orphanSkin, level, true));
        MineTreasureCleanup.onEntityJoin(new EntityJoinLevelEvent(intactSkin, level, false));
        require(MineTreasureCleanup.trackedCountForTest(level) == 2, "Both MT skins should be tracked");

        // Sweep while orphanSkin.tickCount == 9 (< 10 grace period): MUST stay alive!
        orphanSkin.f_19797_ = 9;
        tickServer(state, MineTreasureCleanup.ORPHAN_SWEEP_INTERVAL_TICKS);
        require(!orphanSkin.m_213877_() && !orphanLabel.m_213877_() && !orphanCloud.m_213877_(),
                "Grace period tickCount < 10 must protect freshly spawned/loaded skin");
        require(!intactSkin.m_213877_() && !intactCloud.m_213877_(),
                "Intact Lootr barrel skin must stay alive");

        // Advance tickCount to 10 and trigger next 20-tick sweep: orphan heals cleanly with zero CME!
        orphanSkin.f_19797_ = 10;
        tickServer(state, MineTreasureCleanup.ORPHAN_SWEEP_INTERVAL_TICKS);
        require(orphanSkin.m_213877_() && entityState(orphanSkin).discardCalls == 1,
                "Orphaned skin must be self-healed once tickCount >= 10");
        require(orphanLabel.m_213877_() && orphanCloud.m_213877_(),
                "Orphaned legendary label and marker cloud must be cleaned together");
        require(!intactSkin.m_213877_() && !intactCloud.m_213877_(),
                "Intact Lootr barrel skin and marker cloud must remain alive");
        require(MineTreasureCleanup.trackedCountForTest(level) == 1,
                "Discarded orphan must be untracked cleanly");
        require(!MineTreasureCleanup.isDisabledForTest(),
                "Re-entrant EntityLeaveLevelEvent during orphan sweep must NOT trip circuit breaker");
    }

    private static void testOrphanSweepRotatesAcrossDimensions() throws Exception {
        MineTreasureCleanup.resetForTest();
        LevelState first = newFakeLevel(300L);
        LevelState second = newFakeLevel(300L);
        Block air = allocatePlainBlock();
        Block barrel = allocateBarrel();
        List<Display.ItemDisplay> orphans = new ArrayList<>();
        for (LevelState dimension : List.of(first, second)) {
            BlockPos orphanPos = new BlockPos(0, 64, 1);
            dimension.setBlock(orphanPos, air);
            Display.ItemDisplay orphan = spawnMtSkin(dimension, orphanPos, 1.025D, null);
            orphan.f_19797_ = 50;
            MineTreasureCleanup.onEntityJoin(new EntityJoinLevelEvent(orphan, dimension.level, true));
            orphans.add(orphan);
            for (int x = 1; x <= MineTreasureCleanup.MAX_ORPHAN_CHECKS_PER_TICK; x++) {
                BlockPos pos = new BlockPos(x, 64, 1);
                dimension.setBlock(pos, barrel);
                Display.ItemDisplay skin = spawnMtSkin(dimension, pos, 1.025D, null);
                skin.f_19797_ = 50;
                MineTreasureCleanup.onEntityJoin(new EntityJoinLevelEvent(skin, dimension.level, false));
            }
        }

        tickServer(first, MineTreasureCleanup.ORPHAN_SWEEP_INTERVAL_TICKS);
        require(orphans.stream().filter(Display.ItemDisplay::m_213877_).count() == 1,
                "One sweep must keep the global check budget");
        tickServer(first, MineTreasureCleanup.ORPHAN_SWEEP_INTERVAL_TICKS);
        require(orphans.stream().allMatch(Display.ItemDisplay::m_213877_),
                "A full first dimension must not starve the other dimension");
    }

    private static void testUnloadedChunkAndBuildHeightNeverForceLoad() throws Exception {
        MineTreasureCleanup.resetForTest();
        LevelState state = newFakeLevel(400L);
        ServerLevel level = state.level;
        Block vanillaBarrel = allocateBarrel();
        Block air = allocatePlainBlock();

        BlockPos unloadedPos = new BlockPos(500, 64, 500);
        state.unloadedChunks.add(chunkKey(unloadedPos));
        Display.ItemDisplay unloadedSkin = spawnMtSkin(state, unloadedPos, 1.025D, null);
        unloadedSkin.f_19797_ = 40;

        BlockPos outOfHeightPos = new BlockPos(10, -100, 10);
        state.outsideBuildHeightPositions.add(outOfHeightPos);
        Display.ItemDisplay oobSkin = spawnMtSkin(state, outOfHeightPos, 1.025D, null);
        oobSkin.f_19797_ = 40;

        // Hook 1: deferred removals on unloaded chunk & outside build height
        MineTreasureCleanup.onBarrelRemoved(stateOf(vanillaBarrel), level, unloadedPos, stateOf(air));
        MineTreasureCleanup.onBarrelRemoved(stateOf(vanillaBarrel), level, outOfHeightPos, stateOf(air));
        // Hook 2: tracked skins on unloaded chunk & outside build height
        MineTreasureCleanup.onEntityJoin(new EntityJoinLevelEvent(unloadedSkin, level, true));
        MineTreasureCleanup.onEntityJoin(new EntityJoinLevelEvent(oobSkin, level, true));

        tickServer(state, MineTreasureCleanup.ORPHAN_SWEEP_INTERVAL_TICKS);
        require(state.unsafeGetBlockStateCalls == 0,
                "getBlockState must NEVER be called on unloaded chunks or outside build height, got: "
                        + state.unsafeGetBlockStateCalls);
        require(!unloadedSkin.m_213877_() && !oobSkin.m_213877_(),
                "Entities in unloaded/OOB areas must not be touched");
        require(!MineTreasureCleanup.isDisabledForTest(), "Unloaded chunk checks must not trip circuit breaker");
    }

    private static void testNonMineTreasureEntitiesUntouched() throws Exception {
        MineTreasureCleanup.resetForTest();
        LevelState state = newFakeLevel(500L);
        ServerLevel level = state.level;
        Block vanillaBarrel = allocateBarrel();
        Block air = allocatePlainBlock();
        BlockPos pos = new BlockPos(8, 64, 8);
        state.setBlock(pos, vanillaBarrel);

        // Non-MT entities sitting right at pos
        Display.ItemDisplay plainDisplay = spawnCustomDisplay(state, pos, 1.025D, Set.of());
        Display.ItemDisplay partialDisplay = spawnCustomDisplay(state, pos, 1.025D, Set.of("mt.skin", "mt.marker"));
        Display.TextDisplay foreignPassenger = spawnCustomTextDisplay(state, pos, Set.of("other.mod.label"));
        Display.ItemDisplay mtSkinWithForeignPassenger = spawnMtSkin(state, pos, 1.025D, foreignPassenger);
        AreaEffectCloud untaggedCloud = spawnCustomCloud(state, pos, Set.of());
        AreaEffectCloud noTierCloud = spawnCustomCloud(state, pos, Set.of("mt.marker", "mt.entity"));

        // Register non-MT displays with EntityJoinLevelEvent -> must be ignored immediately
        MineTreasureCleanup.onEntityJoin(new EntityJoinLevelEvent(plainDisplay, level, false));
        MineTreasureCleanup.onEntityJoin(new EntityJoinLevelEvent(partialDisplay, level, false));
        require(MineTreasureCleanup.trackedCountForTest(level) == 0,
                "Non-MT ItemDisplay entities must never be tracked");

        // Break barrel -> ONLY mtSkinWithForeignPassenger is discarded; EVERY non-MT entity stays alive!
        state.setBlock(pos, air);
        MineTreasureCleanup.onBarrelRemoved(stateOf(vanillaBarrel), level, pos, stateOf(air));
        state.gameTime = 501L;
        MineTreasureCleanup.onServerTick(new TickEvent.ServerTickEvent(TickEvent.Phase.END, () -> true, null));

        require(mtSkinWithForeignPassenger.m_213877_(), "Verified MT skin should be discarded");
        require(!plainDisplay.m_213877_(), "Untagged ItemDisplay must remain untouched");
        require(!partialDisplay.m_213877_(), "Partial-tag ItemDisplay (missing mt.entity) must remain untouched");
        require(!foreignPassenger.m_213877_(), "Non-MT TextDisplay passenger must remain untouched");
        require(!untaggedCloud.m_213877_(), "Untagged AreaEffectCloud must remain untouched");
        require(!noTierCloud.m_213877_(), "AreaEffectCloud without MT tier tag must remain untouched");
    }

    private static void testQueueCapDrainBoundAndLifecycleLeakHygiene() throws Exception {
        MineTreasureCleanup.resetForTest();
        LevelState stateA = newFakeLevel(600L);
        LevelState stateB = newFakeLevel(600L);
        ServerLevel levelA = stateA.level;
        ServerLevel levelB = stateB.level;
        Block vanillaBarrel = allocateBarrel();
        Block air = allocatePlainBlock();

        // Enqueue 3000 distinct positions -> hard capped at MAX_PENDING_PER_LEVEL (2048)
        for (int i = 0; i < 3000; i++) {
            MineTreasureCleanup.onBarrelRemoved(stateOf(vanillaBarrel), levelA, new BlockPos(i, 64, 0), stateOf(air));
        }
        require(MineTreasureCleanup.pendingCountForTest(levelA) == MineTreasureCleanup.MAX_PENDING_PER_LEVEL,
                "Pending queue must cap at " + MineTreasureCleanup.MAX_PENDING_PER_LEVEL
                        + ", got: " + MineTreasureCleanup.pendingCountForTest(levelA));

        // Single tick drains at most MAX_DRAIN_PER_TICK (128)
        stateA.gameTime = 601L;
        MineTreasureCleanup.onServerTick(new TickEvent.ServerTickEvent(TickEvent.Phase.END, () -> true, null));
        require(MineTreasureCleanup.pendingCountForTest(levelA)
                        == MineTreasureCleanup.MAX_PENDING_PER_LEVEL - MineTreasureCleanup.MAX_DRAIN_PER_TICK,
                "Drain must be bounded by MAX_DRAIN_PER_TICK");

        // Track skins on both levels, then unload levelA -> levelA cleared, levelB intact
        Display.ItemDisplay skinA = spawnMtSkin(stateA, new BlockPos(1, 64, 1), 1.025D, null);
        Display.ItemDisplay skinB = spawnMtSkin(stateB, new BlockPos(2, 64, 2), 1.025D, null);
        MineTreasureCleanup.onEntityJoin(new EntityJoinLevelEvent(skinA, levelA, false));
        MineTreasureCleanup.onEntityJoin(new EntityJoinLevelEvent(skinB, levelB, false));
        MineTreasureCleanup.onBarrelRemoved(stateOf(vanillaBarrel), levelB, new BlockPos(2, 64, 2), stateOf(air));

        MineTreasureCleanup.onLevelUnload(new LevelEvent.Unload(levelA));
        require(MineTreasureCleanup.pendingCountForTest(levelA) == 0
                        && MineTreasureCleanup.trackedCountForTest(levelA) == 0,
                "LevelEvent.Unload must purge unloaded level state");
        require(MineTreasureCleanup.pendingCountForTest(levelB) == 1
                        && MineTreasureCleanup.trackedCountForTest(levelB) == 1,
                "Unloading levelA must not affect levelB");

        // ServerStoppedEvent clears everything
        MineTreasureCleanup.onServerStopped(new ServerStoppedEvent(null));
        require(MineTreasureCleanup.totalTrackedLevelsForTest() == 0,
                "ServerStoppedEvent must clear all maps completely");
    }

    private static void testFaultInjectionCircuitBreakerAndOptimizationWarnings() throws Exception {
        MineTreasureCleanup.resetForTest();
        LevelState brokenState = newFakeLevel(700L);
        ServerLevel brokenLevel = brokenState.level;
        brokenState.throwOnGetBlockState = true;
        Block vanillaBarrel = allocateBarrel();
        Block air = allocatePlainBlock();
        BlockPos pos = new BlockPos(4, 64, 4);

        Display.ItemDisplay skin = spawnMtSkin(brokenState, pos, 1.025D, null);
        MineTreasureCleanup.onEntityJoin(new EntityJoinLevelEvent(skin, brokenLevel, false));
        MineTreasureCleanup.onBarrelRemoved(stateOf(vanillaBarrel), brokenLevel, pos, stateOf(air));

        brokenState.gameTime = 701L;
        MineTreasureCleanup.onServerTick(new TickEvent.ServerTickEvent(TickEvent.Phase.END, () -> true, null));

        require(MineTreasureCleanup.isDisabledForTest(), "Unexpected Throwable must trip circuit breaker");
        require(!MineTreasureCleanup.isEnabled(), "isEnabled() must become false after trip");
        require(MineTreasureCleanup.totalTrackedLevelsForTest() == 0,
                "Circuit breaker must clear all internal queues/sets on trip");
        require(!skin.m_213877_(), "Skin must remain untouched when fault trips breaker");
        boolean reported = OptimizationWarnings.snapshot().stream()
                .anyMatch(n -> MineTreasureCleanup.OPTIMIZATION.equals(n.optimization())
                        && "IllegalStateException".equals(n.errorType()));
        require(reported, "OptimizationWarnings must record mineTreasureCleanup fallback notice");

        // Post-trip lockout: healthy level must be completely ignored after breaker trips
        LevelState healthyState = newFakeLevel(800L);
        ServerLevel healthyLevel = healthyState.level;
        healthyState.setBlock(pos, air);
        Display.ItemDisplay skinAfterTrip = spawnMtSkin(healthyState, pos, 1.025D, null);
        MineTreasureCleanup.onBarrelRemoved(stateOf(vanillaBarrel), healthyLevel, pos, stateOf(air));
        MineTreasureCleanup.onEntityJoin(new EntityJoinLevelEvent(skinAfterTrip, healthyLevel, false));
        require(MineTreasureCleanup.totalTrackedLevelsForTest() == 0,
                "Post-trip calls must not enqueue or track anything");
        healthyState.gameTime = 801L;
        MineTreasureCleanup.onServerTick(new TickEvent.ServerTickEvent(TickEvent.Phase.END, () -> true, null));
        require(!skinAfterTrip.m_213877_(), "Post-trip ticks must never touch entities");
    }

    private static void testKillSwitchDisabled() throws Exception {
        require(!MineTreasureCleanup.isEnabled(),
                "-Dstannum.mineTreasureCleanup=false must report isEnabled() == false");
        LevelState state = newFakeLevel(900L);
        ServerLevel level = state.level;
        Block vanillaBarrel = allocateBarrel();
        Block air = allocatePlainBlock();
        BlockPos pos = new BlockPos(1, 64, 1);
        state.setBlock(pos, air);
        Display.ItemDisplay skin = spawnMtSkin(state, pos, 1.025D, null);
        skin.f_19797_ = 50;

        MineTreasureCleanup.onBarrelRemoved(stateOf(vanillaBarrel), level, pos, stateOf(air));
        MineTreasureCleanup.onEntityJoin(new EntityJoinLevelEvent(skin, level, false));
        require(MineTreasureCleanup.totalTrackedLevelsForTest() == 0,
                "Disabled kill-switch must not enqueue or track anything");
        tickServer(state, MineTreasureCleanup.ORPHAN_SWEEP_INTERVAL_TICKS);
        require(!skin.m_213877_(), "Disabled kill-switch must never discard any entity");
    }

    private static void tickServer(LevelState state, int ticks) {
        for (int i = 0; i < ticks; i++) {
            state.gameTime++;
            MineTreasureCleanup.onServerTick(new TickEvent.ServerTickEvent(TickEvent.Phase.END, () -> true, null));
        }
    }

    private static LevelState newFakeLevel(long initialGameTime) throws Exception {
        ServerLevel level = (ServerLevel) UNSAFE.allocateInstance(FIXTURES.fakeServerLevelClass);
        FIELD_LEVEL_CLIENT.setBoolean(level, false);
        ServerChunkCache chunkCache = (ServerChunkCache) UNSAFE.allocateInstance(FIXTURES.fakeChunkCacheClass);
        LevelChunk dummyChunk = (LevelChunk) UNSAFE.allocateInstance(LevelChunk.class);
        LevelState state = new LevelState(level, chunkCache, dummyChunk, initialGameTime);
        LEVEL_STATES.put(level, state);
        CHUNK_CACHE_STATES.put(chunkCache, state);
        return state;
    }

    private static Block allocateBarrel() throws Exception {
        return (Block) UNSAFE.allocateInstance(BarrelBlock.class);
    }

    private static Block allocateLootrBarrelSubclass() throws Exception {
        return (Block) UNSAFE.allocateInstance(FIXTURES.fakeLootrBarrelClass);
    }

    private static Block allocatePlainBlock() throws Exception {
        return (Block) UNSAFE.allocateInstance(Block.class);
    }

    private static BlockState stateOf(Block block) throws Exception {
        BlockState state = (BlockState) UNSAFE.allocateInstance(BlockState.class);
        FIELD_STATE_OWNER.set(state, block);
        return state;
    }

    private static EntityState entityState(Entity entity) {
        return ENTITY_STATES.computeIfAbsent(entity, ignored -> new EntityState());
    }

    private static Display.ItemDisplay spawnMtSkin(LevelState state, BlockPos hostPos, double yOffset,
                                                   Entity passenger) throws Exception {
        Set<String> tags = new LinkedHashSet<>(List.of(
                "mt.entity", "mt.marker", "mt.l_skin", "mt.skin", "mt.legendary", "smithed.entity", "smithed.strict"));
        Display.ItemDisplay skin = spawnCustomDisplay(state, hostPos, yOffset, tags);
        if (passenger != null) {
            FIELD_ENTITY_PASSENGERS.set(skin, ImmutableList.of(passenger));
        }
        return skin;
    }

    private static Display.ItemDisplay spawnCustomDisplay(LevelState state, BlockPos hostPos, double yOffset,
                                                          Set<String> tags) throws Exception {
        Display.ItemDisplay display = (Display.ItemDisplay) UNSAFE.allocateInstance(FIXTURES.testItemDisplayClass);
        initEntity(display, state, hostPos.m_123341_() + 0.5D, hostPos.m_123342_() + yOffset,
                hostPos.m_123343_() + 0.5D, tags);
        state.entities.add(display);
        return display;
    }

    private static Display.TextDisplay spawnLegendaryLabel(LevelState state, BlockPos hostPos) throws Exception {
        return spawnCustomTextDisplay(state, hostPos,
                Set.of("mt.entity", "mt.marker", "mt.legendary", "smithed.entity", "smithed.strict"));
    }

    private static Display.TextDisplay spawnCustomTextDisplay(LevelState state, BlockPos hostPos,
                                                              Set<String> tags) throws Exception {
        Display.TextDisplay text = (Display.TextDisplay) UNSAFE.allocateInstance(FIXTURES.testTextDisplayClass);
        initEntity(text, state, hostPos.m_123341_() + 0.5D, hostPos.m_123342_() + 1.25D,
                hostPos.m_123343_() + 0.5D, tags);
        state.entities.add(text);
        return text;
    }

    private static AreaEffectCloud spawnMtCloud(LevelState state, BlockPos hostPos,
                                                String tierTag) throws Exception {
        return spawnCustomCloud(state, hostPos,
                Set.of(tierTag, "mt.north", "mt.taiga", "mt.marker", "mt.entity", "smithed.entity", "smithed.strict"));
    }

    private static AreaEffectCloud spawnCustomCloud(LevelState state, BlockPos hostPos,
                                                    Set<String> tags) throws Exception {
        AreaEffectCloud cloud = (AreaEffectCloud) UNSAFE.allocateInstance(FIXTURES.testCloudClass);
        initEntity(cloud, state, hostPos.m_123341_() + 0.5D, hostPos.m_123342_() + 0.5D,
                hostPos.m_123343_() + 0.5D, tags);
        state.entities.add(cloud);
        return cloud;
    }

    private static void initEntity(Entity entity, LevelState state, double x, double y, double z,
                                   Set<String> tags) throws Exception {
        FIELD_ENTITY_LEVEL.set(entity, state.level);
        FIELD_ENTITY_POS.set(entity, new Vec3(x, y, z));
        FIELD_ENTITY_TAGS.set(entity, new LinkedHashSet<>(tags));
        FIELD_ENTITY_PASSENGERS.set(entity, ImmutableList.of());
        FIELD_ENTITY_REMOVAL.set(entity, null);
        entity.f_19797_ = 0;
        ENTITY_STATES.put(entity, new EntityState());
    }

    // Static hooks invoked by ASM-generated mock subclasses (zero jsr305 compile dependency)
    public static long hookGetGameTime(ServerLevel level) {
        return LEVEL_STATES.get(level).gameTime;
    }

    public static ServerChunkCache hookGetChunkSource(ServerLevel level) {
        return LEVEL_STATES.get(level).chunkCache;
    }

    public static boolean hookIsOutsideBuildHeight(ServerLevel level, BlockPos pos) {
        return LEVEL_STATES.get(level).outsideBuildHeightPositions.contains(pos);
    }

    public static BlockState hookGetBlockState(ServerLevel level, BlockPos pos) {
        LevelState state = LEVEL_STATES.get(level);
        if (state.throwOnGetBlockState) {
            throw new IllegalStateException("simulated server chunk failure");
        }
        if (state.unloadedChunks.contains(chunkKey(pos)) || state.outsideBuildHeightPositions.contains(pos)) {
            state.unsafeGetBlockStateCalls++;
            throw new AssertionError("getBlockState called on unloaded/OOB pos: " + pos);
        }
        Block block = state.blocks.get(pos);
        try {
            return stateOf(block != null ? block : allocatePlainBlock());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public static <T extends Entity> List<T> hookGetEntitiesOfClass(
            ServerLevel level, Class<T> clazz, AABB box, Predicate<? super T> filter) {
        LevelState state = LEVEL_STATES.get(level);
        List<T> result = new ArrayList<>();
        for (Entity entity : state.entities) {
            if (entity.m_213877_() || !clazz.isInstance(entity)) {
                continue;
            }
            double ex = entity.m_20185_();
            double ey = entity.m_20186_();
            double ez = entity.m_20189_();
            if (ex >= box.f_82288_ && ex <= box.f_82291_
                    && ey >= box.f_82289_ && ey <= box.f_82292_
                    && ez >= box.f_82290_ && ez <= box.f_82293_) {
                T typed = clazz.cast(entity);
                if (filter == null || filter.test(typed)) {
                    result.add(typed);
                }
            }
        }
        return result;
    }

    public static LevelChunk hookGetChunkNow(ServerChunkCache cache, int chunkX, int chunkZ) {
        LevelState state = CHUNK_CACHE_STATES.get(cache);
        long key = (((long) chunkX) << 32) | (chunkZ & 0xFFFFFFFFL);
        return state.unloadedChunks.contains(key) ? null : state.dummyChunk;
    }

    public static void hookKillForbidden() {
        throw new AssertionError("kill() must NEVER be called on Mine Treasure entities!");
    }

    public static void hookRemove(Entity entity, Entity.RemovalReason reason) {
        require(reason == Entity.RemovalReason.DISCARDED, "Expected DISCARDED removal reason, got: " + reason);
        EntityState es = entityState(entity);
        es.discardCalls++;
        try {
            FIELD_ENTITY_REMOVAL.set(entity, reason);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        if (es.fireLeaveEventOnDiscard) {
            MineTreasureCleanup.onEntityLeave(new EntityLeaveLevelEvent(entity, entity.m_9236_()));
        }
    }

    private static final class DynamicFixtures extends ClassLoader {
        final Class<?> fakeLootrBarrelClass;
        final Class<?> fakeChunkCacheClass;
        final Class<?> fakeServerLevelClass;
        final Class<?> testItemDisplayClass;
        final Class<?> testTextDisplayClass;
        final Class<?> testCloudClass;

        DynamicFixtures() {
            super(MineTreasureCleanupSmokeTest.class.getClassLoader());
            this.fakeLootrBarrelClass = defineSimpleSubclass(
                    "io/github/stannummc/stannum/compat/MtTest$FakeLootrBarrel",
                    "net/minecraft/world/level/block/BarrelBlock");
            this.fakeChunkCacheClass = defineChunkCacheClass();
            this.fakeServerLevelClass = defineServerLevelClass();
            this.testItemDisplayClass = defineEntityClass(
                    "io/github/stannummc/stannum/compat/MtTest$ItemDisplay",
                    "net/minecraft/world/entity/Display$ItemDisplay");
            this.testTextDisplayClass = defineEntityClass(
                    "io/github/stannummc/stannum/compat/MtTest$TextDisplay",
                    "net/minecraft/world/entity/Display$TextDisplay");
            this.testCloudClass = defineEntityClass(
                    "io/github/stannummc/stannum/compat/MtTest$Cloud",
                    "net/minecraft/world/entity/AreaEffectCloud");
        }

        private Class<?> defineSimpleSubclass(String internalName, String superInternal) {
            ClassWriter cw = new ClassWriter(0);
            cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internalName, null, superInternal, null);
            cw.visitEnd();
            byte[] bytes = cw.toByteArray();
            return defineClass(internalName.replace('/', '.'), bytes, 0, bytes.length);
        }

        private Class<?> defineChunkCacheClass() {
            String name = "io/github/stannummc/stannum/compat/MtTest$ChunkCache";
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, name, null,
                    "net/minecraft/server/level/ServerChunkCache", null);
            MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_7131_",
                    "(II)Lnet/minecraft/world/level/chunk/LevelChunk;", null, null);
            mv.visitCode();
            mv.visitVarInsn(Opcodes.ALOAD, 0);
            mv.visitVarInsn(Opcodes.ILOAD, 1);
            mv.visitVarInsn(Opcodes.ILOAD, 2);
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, TEST_INTERNAL, "hookGetChunkNow",
                    "(Lnet/minecraft/server/level/ServerChunkCache;II)Lnet/minecraft/world/level/chunk/LevelChunk;",
                    false);
            mv.visitInsn(Opcodes.ARETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();
            cw.visitEnd();
            byte[] bytes = cw.toByteArray();
            return defineClass(name.replace('/', '.'), bytes, 0, bytes.length);
        }

        private Class<?> defineServerLevelClass() {
            String name = "io/github/stannummc/stannum/compat/MtTest$ServerLevel";
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, name, null,
                    "net/minecraft/server/level/ServerLevel", null);

            // m_46467_()J -> gameTime
            MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_46467_", "()J", null, null);
            mv.visitCode();
            mv.visitVarInsn(Opcodes.ALOAD, 0);
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, TEST_INTERNAL, "hookGetGameTime",
                    "(Lnet/minecraft/server/level/ServerLevel;)J", false);
            mv.visitInsn(Opcodes.LRETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();

            // m_7654_()MinecraftServer -> null
            mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_7654_", "()Lnet/minecraft/server/MinecraftServer;", null, null);
            mv.visitCode();
            mv.visitInsn(Opcodes.ACONST_NULL);
            mv.visitInsn(Opcodes.ARETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();

            // m_7726_()ServerChunkCache
            mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_7726_",
                    "()Lnet/minecraft/server/level/ServerChunkCache;", null, null);
            mv.visitCode();
            mv.visitVarInsn(Opcodes.ALOAD, 0);
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, TEST_INTERNAL, "hookGetChunkSource",
                    "(Lnet/minecraft/server/level/ServerLevel;)Lnet/minecraft/server/level/ServerChunkCache;", false);
            mv.visitInsn(Opcodes.ARETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();

            // m_151570_(BlockPos)Z
            mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_151570_", "(Lnet/minecraft/core/BlockPos;)Z", null, null);
            mv.visitCode();
            mv.visitVarInsn(Opcodes.ALOAD, 0);
            mv.visitVarInsn(Opcodes.ALOAD, 1);
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, TEST_INTERNAL, "hookIsOutsideBuildHeight",
                    "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;)Z", false);
            mv.visitInsn(Opcodes.IRETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();

            // m_8055_(BlockPos)BlockState
            mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_8055_",
                    "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;", null, null);
            mv.visitCode();
            mv.visitVarInsn(Opcodes.ALOAD, 0);
            mv.visitVarInsn(Opcodes.ALOAD, 1);
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, TEST_INTERNAL, "hookGetBlockState",
                    "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;)"
                            + "Lnet/minecraft/world/level/block/state/BlockState;",
                    false);
            mv.visitInsn(Opcodes.ARETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();

            // m_6443_(Class, AABB, Predicate)List
            mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_6443_",
                    "(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;",
                    null, null);
            mv.visitCode();
            mv.visitVarInsn(Opcodes.ALOAD, 0);
            mv.visitVarInsn(Opcodes.ALOAD, 1);
            mv.visitVarInsn(Opcodes.ALOAD, 2);
            mv.visitVarInsn(Opcodes.ALOAD, 3);
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, TEST_INTERNAL, "hookGetEntitiesOfClass",
                    "(Lnet/minecraft/server/level/ServerLevel;Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;"
                            + "Ljava/util/function/Predicate;)Ljava/util/List;",
                    false);
            mv.visitInsn(Opcodes.ARETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();

            cw.visitEnd();
            byte[] bytes = cw.toByteArray();
            return defineClass(name.replace('/', '.'), bytes, 0, bytes.length);
        }

        private Class<?> defineEntityClass(String name, String superInternal) {
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, name, null, superInternal, null);

            MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_6074_", "()V", null, null);
            mv.visitCode();
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, TEST_INTERNAL, "hookKillForbidden", "()V", false);
            mv.visitInsn(Opcodes.RETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();

            mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_142687_",
                    "(Lnet/minecraft/world/entity/Entity$RemovalReason;)V", null, null);
            mv.visitCode();
            mv.visitVarInsn(Opcodes.ALOAD, 0);
            mv.visitVarInsn(Opcodes.ALOAD, 1);
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, TEST_INTERNAL, "hookRemove",
                    "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity$RemovalReason;)V", false);
            mv.visitInsn(Opcodes.RETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();

            cw.visitEnd();
            byte[] bytes = cw.toByteArray();
            return defineClass(name.replace('/', '.'), bytes, 0, bytes.length);
        }
    }

    private static long chunkKey(BlockPos pos) {
        return (((long) (pos.m_123341_() >> 4)) << 32) | ((pos.m_123343_() >> 4) & 0xFFFFFFFFL);
    }

    private static Path locateModsDir() {
        Path mods = TestPaths.mods();
        if (!Files.isDirectory(mods)) throw new AssertionError("Missing mods directory: " + mods);
        return mods;
    }

    private static ClassLoader syntheticTomlClassLoader(String toml) {
        byte[] bytes = toml.getBytes(StandardCharsets.UTF_8);
        return new ClassLoader(null) {
            @Override
            public Enumeration<URL> getResources(String name) {
                if (!"META-INF/mods.toml".equals(name)) {
                    return Collections.emptyEnumeration();
                }
                try {
                    URL url = new URL("memory", "", 0, "/META-INF/mods.toml", new URLStreamHandler() {
                        @Override
                        protected URLConnection openConnection(URL u) {
                            return new URLConnection(u) {
                                @Override
                                public void connect() {}

                                @Override
                                public InputStream getInputStream() {
                                    return new ByteArrayInputStream(bytes);
                                }
                            };
                        }
                    });
                    return Collections.enumeration(List.of(url));
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
        };
    }

    private static void markBootstrapped() throws Exception {
        net.minecraft.SharedConstants.m_142977_();
        Class<?> bootstrap = Class.forName("net.minecraft.server.Bootstrap");
        Field flag = bootstrap.getDeclaredField("f_135867_");
        flag.setAccessible(true);
        flag.setBoolean(null, true);
        Class.forName("net.minecraft.core.registries.BuiltInRegistries");
    }

    private static Unsafe resolveUnsafe() {
        try {
            Field f = Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            return (Unsafe) f.get(null);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static Field findField(Class<?> owner, String name) {
        Class<?> cursor = owner;
        while (cursor != null) {
            try {
                Field f = cursor.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                cursor = cursor.getSuperclass();
            }
        }
        throw new AssertionError("Missing field " + owner.getName() + "." + name);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
