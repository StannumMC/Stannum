package io.github.stannummc.stannum.mixin.vanilla;

import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PoseStack.Pose.class)
public interface PoseNormalsAccess {
    @Accessor("trustedNormals") boolean stannum$trustedNormals();
    @Accessor("trustedNormals") void stannum$trustedNormals(boolean trusted);
}
