package io.github.stannummc.stannum.mixin.maid;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Anchor mixin for {@link io.github.stannummc.stannum.engine.MaidBedrockArenaPatcher}.
 * Actual zero-CallbackInfo bytecode injection into
 * {@code com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart#compile}
 * is performed by {@code StannumMixinEngine.postApply}.
 */
@Pseudo
@Mixin(targets = "com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart",
        priority = 1500, remap = false)
abstract class MaidBedrockPartArenaMixin {
}
