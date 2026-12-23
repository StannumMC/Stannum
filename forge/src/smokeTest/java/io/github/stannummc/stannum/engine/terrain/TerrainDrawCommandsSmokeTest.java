package io.github.stannummc.stannum.engine.terrain;

import io.github.stannummc.stannum.compat.embeddium.TerrainDrawCommands;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import me.jellysquid.mods.sodium.client.gl.device.MultiDrawBatch;
import me.jellysquid.mods.sodium.client.render.chunk.DefaultChunkRenderer;
import me.jellysquid.mods.sodium.client.render.chunk.data.SectionRenderDataUnsafe;
import org.lwjgl.system.MemoryUtil;
import org.objectweb.asm.tree.MethodInsnNode;

public final class TerrainDrawCommandsSmokeTest {
    public static void main(String[] args) throws Exception {
        var normal = new net.minecraft.resources.ResourceLocation("minecraft", "farmer");
        var modded = new net.minecraft.resources.ResourceLocation("example", "farmer");
        String baseKey = "entity.minecraft.villager";
        require(io.github.stannummc.stannum.compat.VillagerNameKeys.resolve(baseKey, normal).equals(baseKey + ".farmer"));
        String translated = io.github.stannummc.stannum.compat.VillagerNameKeys.resolve(baseKey, modded);
        require(translated.equals(baseKey + ".example.farmer"));
        require(io.github.stannummc.stannum.compat.VillagerNameKeys.resolve(baseKey, modded) == translated);
        require(io.github.stannummc.stannum.compat.VillagerNameKeys.resolve("other", modded).equals("other.example.farmer"));
        var probe = BytecodeProbe.fromClassLoader(TerrainDrawCommandsSmokeTest.class.getClassLoader());
        require(TerrainDrawCommandsPatcher.matches(probe));
        require(!TerrainDrawCommandsPatcher.matches(new BytecodeProbe(name -> null)));
        var changed = probe.findClass(TerrainDrawCommandsPatcher.TARGET);
        for (var m : changed.methods) if (m.name.equals("addDrawCommands")) {
            for (var n : m.instructions) if (n instanceof MethodInsnNode call && call.name.equals("getVertexOffset"))
                call.name = "unknown";
        }
        require(!TerrainDrawCommandsPatcher.patch(changed));
        var reference = DefaultChunkRenderer.class.getDeclaredMethod("addDrawCommands", MultiDrawBatch.class,
                long.class, int.class, int.class);
        reference.setAccessible(true);
        var original = new MultiDrawBatch(32);
        var actual = new MultiDrawBatch(32);
        long section = SectionRenderDataUnsafe.allocateHeap(1);
        try {
            int base = 1000;
            for (int face = 0; face < 7; face++) {
                int quads = face + 1;
                SectionRenderDataUnsafe.setVertexOffset(section, face, base);
                SectionRenderDataUnsafe.setElementCount(section, face, quads * 6);
                SectionRenderDataUnsafe.setIndexOffset(section, face, face * 24);
                base += quads * 4;
            }
            for (int mask = 0; mask < 128; mask++) for (int indexMask : new int[]{0, -1}) {
                original.clear();
                actual.clear();
                // Two consecutive sections exercise appending after an existing prefix.
                for (int faces : new int[]{1, mask}) {
                    reference.invoke(null, original, section, faces, indexMask);
                    TerrainDrawCommands.append(actual, section, faces, indexMask);
                }
                require(original.size == actual.size);
                for (int i = 0; i < actual.size; i++) {
                    long word = (long) i * 4;
                    require(MemoryUtil.memGetInt(original.pBaseVertex + word) == MemoryUtil.memGetInt(actual.pBaseVertex + word));
                    require(MemoryUtil.memGetInt(original.pElementCount + word) == MemoryUtil.memGetInt(actual.pElementCount + word));
                    require(MemoryUtil.memGetAddress(original.pElementPointer + 2 * word)
                            == MemoryUtil.memGetAddress(actual.pElementPointer + 2 * word));
                }
                require(original.getIndexBufferSize() == actual.getIndexBufferSize());
            }
        } finally {
            SectionRenderDataUnsafe.freeHeap(section);
            original.delete();
            actual.delete();
        }
        System.out.println("PASS: 128 visibility masks, both index modes and unchanged draw order");
    }

    private static void require(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
