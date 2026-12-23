package io.github.stannummc.stannum.mixin.vanilla;

import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Deque;

@Mixin(value = PoseStack.class, remap = false)
public interface TacZPoseStackAccess {
    @Accessor("f_85834_")
    Deque<PoseStack.Pose> stannum$poses();
}
