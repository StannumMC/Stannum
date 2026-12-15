package io.github.stannummc.stannum.engine.worldgen;

import io.github.stannummc.stannum.engine.BytecodeProbe;
import io.github.stannummc.stannum.worldgen.HeightmapTypeCursor;
import java.util.*;
import net.minecraft.world.level.levelgen.Heightmap;
import org.objectweb.asm.tree.MethodInsnNode;

public final class ProtoChunkHeightmapSmokeTest {
    public static void main(String[] args) {
        var probe = BytecodeProbe.fromClassLoader(ProtoChunkHeightmapSmokeTest.class.getClassLoader());
        if (!ProtoChunkHeightmapPatcher.matches(probe) || ProtoChunkHeightmapPatcher.matches(new BytecodeProbe(n -> null)))
            throw new AssertionError("Unexpected iterator shape");
        var owner = probe.findClass(ProtoChunkHeightmapPatcher.TARGET);
        var m = owner.methods.stream().filter(x -> x.name.equals("m_6978_")).findFirst().orElseThrow();
        MethodInsnNode second = null;
        for (var n : m.instructions) if (n instanceof MethodInsnNode c && c.owner.equals("java/util/EnumSet")
                && c.name.equals("iterator")) second = c;
        second.name = "unknown";
        if (ProtoChunkHeightmapPatcher.patch(owner)) throw new AssertionError("Partial loop replacement");
        second.name = "iterator";
        if (!ProtoChunkHeightmapPatcher.patch(owner)) throw new AssertionError("Unpatched stock method");
        var values = Heightmap.Types.values();
        var set = EnumSet.noneOf(Heightmap.Types.class);
        for (int mask = 0; mask < 1 << values.length; mask++) {
            set.clear();
            for (int i = 0; i < values.length; i++) if ((mask & 1 << i) != 0) set.add(values[i]);
            var expected = new ArrayList<>(set);
            var head = HeightmapTypeCursor.snapshot(set);
            if(head != HeightmapTypeCursor.snapshot(set.clone())) throw new AssertionError("Identical snapshot");
            set.clear();
            HeightmapTypeCursor.snapshot(set);
            var actual = new ArrayList<Heightmap.Types>();
            for (var node=head; node!=null; node=node.next) actual.add(node.value);
            if (!expected.equals(actual)) throw new AssertionError("EnumSet order or nested traversal");
        }
        System.out.println("PASS live membership, independent nested loops, absence and partial matching");
    }
}
