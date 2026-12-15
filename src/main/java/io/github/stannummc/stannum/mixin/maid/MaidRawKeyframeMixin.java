package io.github.stannummc.stannum.mixin.maid;

import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.keyframe.bone.RawBoneKeyFrame;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.molang.value.DoubleValue;
import io.github.stannummc.stannum.resources.MaidAnimationConstants;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(value = RawBoneKeyFrame.class, remap = false)
abstract class MaidRawKeyframeMixin {
    @Redirect(method = "getValue", at = @At(value = "NEW",
            target = "(D)Lcom/github/tartaricacid/touhoulittlemaid/geckolib3/core/molang/value/DoubleValue;"),
            require = 0)
    private DoubleValue stannum$reuseKeyframeConstant(double value) {
        return MaidAnimationConstants.get(value);
    }
}
