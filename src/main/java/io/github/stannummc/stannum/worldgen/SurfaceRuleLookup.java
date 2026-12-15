package io.github.stannummc.stannum.worldgen;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SurfaceRules;

import java.util.List;
import java.util.RandomAccess;

public final class SurfaceRuleLookup extends SurfaceRules {
    private SurfaceRuleLookup() {}

    public static BlockState firstMatch(List<?> rules, int x, int y, int z) {
        // Subclassing gives access to Minecraft's protected SurfaceRule interface.
        if (rules instanceof RandomAccess) {
            for (int index = 0, size = rules.size(); index < size; index++) {
                BlockState state = ((SurfaceRule) rules.get(index)).m_183550_(x, y, z);
                if (state != null) {
                    return state;
                }
            }
        } else {
            for (Object rule : rules) {
                BlockState state = ((SurfaceRule) rule).m_183550_(x, y, z);
                if (state != null) {
                    return state;
                }
            }
        }
        return null;
    }
}
