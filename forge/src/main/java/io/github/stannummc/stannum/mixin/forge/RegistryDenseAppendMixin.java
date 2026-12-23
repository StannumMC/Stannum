package io.github.stannummc.stannum.mixin.forge;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Startup profiling inspired by QuickBoot. This redirect uses FastUtil's own append behavior. */
@Mixin(targets = "net.minecraftforge.registries.NamespacedWrapper", remap = false)
abstract class RegistryDenseAppendMixin {
    @Redirect(method = "onAdded(Lnet/minecraftforge/registries/RegistryManager;I"
            + "Lnet/minecraft/resources/ResourceKey;Ljava/lang/Object;Ljava/lang/Object;)Lnet/minecraft/core/Holder$Reference;",
            at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/objects/ObjectList;size(I)V"))
    private void stannum$appendDenseHolder(ObjectList<?> holders, int size) {
        if (holders.getClass() == ObjectArrayList.class && size == holders.size() + 1) {
            // onAdded fills this slot immediately after growing the list.
            holders.add(null);
        } else {
            holders.size(size);
        }
    }
}
