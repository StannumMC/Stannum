package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.alexscaves.AlexsCavesCollisionLists;
import io.github.stannummc.stannum.engine.terrain.LightSnapshotPatcher;
import io.github.stannummc.stannum.worldgen.SectionLightMaps;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class LightAndCollisionSmokeTest {
    private record Snapshot(Long2ObjectOpenHashMap<DataLayer> expectedLayers, SectionLightMaps.Layers layers,
                            Long2IntOpenHashMap expectedHeights, SectionLightMaps.Heights heights) {}

    public static void main(String[] args) throws Exception {
        checkMapParity();
        checkConstructors();
        checkCollisionLists();
        System.out.println("PASS: light snapshots preserve contents and old generations. Collision shape lists preserve order.");
    }

    private static void checkMapParity() {
        var layers = new SectionLightMaps.Layers();
        var heights = new SectionLightMaps.Heights();
        var baselineLayers = new Long2ObjectOpenHashMap<DataLayer>();
        var baselineHeights = new Long2IntOpenHashMap();
        var snapshots = new ArrayList<Snapshot>();
        var random = new Random(15);
        var values = new DataLayer[16];
        for (int i = 0; i < values.length; i++) values[i] = new DataLayer(i);

        for (int i = 0; i < 40_000; i++) {
            long key = SectionPos.m_123209_(random.nextInt(33) - 16, random.nextInt(8) - 4, random.nextInt(33) - 16);
            if (i % 10 == 0) {
                check(layers.remove(key) == baselineLayers.remove(key), "Removing a layer returned a different value");
                check(heights.remove(key) == baselineHeights.remove(key), "Removing a height returned a different value");
            } else if (i % 3 != 0) {
                DataLayer layer = i % 87 == 0 ? null : values[i & 15];
                int height = random.nextInt(120) - 60;
                check(layers.put(key, layer) == baselineLayers.put(key, layer), "Replacing a layer returned a different value");
                check(heights.put(key, height) == baselineHeights.put(key, height), "Replacing a height returned a different value");
            }
            check(layers.size() == baselineLayers.size() && heights.size() == baselineHeights.size(), "Map size differs");
            check(layers.get(key) == baselineLayers.get(key) && heights.get(key) == baselineHeights.get(key), "Live lookup differs");
            check(layers.containsKey(key) == baselineLayers.containsKey(key), "Layer presence differs");
            if (i % 1000 == 0) {
                int fallback = i % 2000 == 0 ? Integer.MAX_VALUE : Integer.MIN_VALUE;
                heights.defaultReturnValue(fallback);
                baselineHeights.defaultReturnValue(fallback);
                snapshots.add(new Snapshot(baselineLayers.clone(), layers.clone(), baselineHeights.clone(), heights.clone()));
            }
        }

        for (var snapshot : snapshots) {
            for (int x = -16; x <= 16; x++) {
                for (int z = -16; z <= 16; z++) {
                    for (int y = -4; y < 4; y++) {
                        long key = SectionPos.m_123209_(x, y, z);
                        check(snapshot.layers().get(key) == snapshot.expectedLayers().get(key), "A later update changed an old layer");
                        check(snapshot.heights().get(key) == snapshot.expectedHeights().get(key), "A later update changed an old height");
                    }
                }
            }
        }

        long section = 0L;
        DataLayer live = new DataLayer(4);
        layers.put(section, live);
        var visible = layers.clone();
        DataLayer updating = live.m_62569_();
        layers.put(section, updating);
        updating.m_62564_(0, 0, 0, 12);
        check(visible.get(section).m_62560_(0, 0, 0) == 4 && layers.get(section).m_62560_(0, 0, 0) == 12,
                "Vanilla's copy-on-write data layer must remain isolated");
    }

    private static void checkConstructors() throws Exception {
        for (String type : List.of("BlockLightSectionStorage", "SkyLightSectionStorage")) {
            ClassNode node = new ClassNode();
            try (var stream = LightAndCollisionSmokeTest.class.getResourceAsStream(
                    "/net/minecraft/world/level/lighting/" + type + ".class")) {
                new ClassReader(stream).accept(node, 0);
            }
            check(LightSnapshotPatcher.patch(node) && !LightSnapshotPatcher.patch(node), "Unexpected constructor match for " + type);
            long replacements = node.methods.stream()
                    .flatMap(m -> java.util.Arrays.stream(m.instructions.toArray()))
                    .filter(n -> n instanceof TypeInsnNode t && t.desc.startsWith("io/github/stannummc/stannum/worldgen/SectionLightMaps$"))
                    .count();
            check(replacements == (type.startsWith("Sky") ? 2 : 1), "Incorrect number of light table replacements");
        }
    }

    private static void checkCollisionLists() {
        List<VoxelShape> stationary = List.of(Shapes.m_83144_());
        List<VoxelShape> moving = List.of(Shapes.m_83048_(0, 0, 0, 1, 0.5, 1));
        check(AlexsCavesCollisionLists.combine(stationary, List.of()) == stationary, "Empty moving list should reuse entity shapes");
        check(AlexsCavesCollisionLists.combine(List.of(), moving) == moving, "Empty entity list should reuse moving shapes");
        check(AlexsCavesCollisionLists.combine(stationary, moving).equals(List.of(stationary.get(0), moving.get(0))),
                "Moving and entity shapes must keep their original order");
    }

    private static void check(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }
}
