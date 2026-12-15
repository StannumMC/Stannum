package com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.baked;

import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneDefinition;

public abstract class BakedBoneDefinition implements BoneDefinition {
    public abstract boolean hasQuadsInTree();
    public abstract boolean hasVerticesInTree();
}
