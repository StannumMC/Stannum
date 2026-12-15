package io.github.stannummc.stannum.mixin.tacz;

import com.tacz.guns.client.resource.GunDisplayInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Pseudo
@Mixin(value = GunDisplayInstance.class, remap = false)
public interface TacZDisplayAccess {
    @Accessor("sounds")
    Map<String, ?> stannum$sounds();
}
