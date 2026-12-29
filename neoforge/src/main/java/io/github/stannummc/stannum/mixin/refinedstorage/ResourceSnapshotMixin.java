package io.github.stannummc.stannum.mixin.refinedstorage;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.refinedmods.refinedstorage.api.network.impl.node.storagetransfer.StorageTransferNetworkNode", remap = false)
abstract class ResourceSnapshotMixin {}
