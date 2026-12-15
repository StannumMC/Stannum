package io.github.stannummc.stannum.mixin.superbwarfare;

import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Late-priority (2000) anchor Mixin applied after Superb Warfare's {@code LevelMixin} and
 * {@code ProjectileUtilMixin} (priority 1000) so {@code StannumMixinEngine#postApply} can
 * redirect their full-world OBB scans to {@code SuperbWarfareEntityIndex}.
 */
@Mixin(value = {Level.class, ProjectileUtil.class}, priority = 2000)
public abstract class SuperbWarfareObbWorldQueryMixin {
}
