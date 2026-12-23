package io.github.stannummc.stannum.mixin.tacz;

import com.tacz.guns.client.model.bedrock.BedrockCubeBox;
import com.tacz.guns.client.model.bedrock.BedrockCubePerFace;
import com.tacz.guns.client.model.bedrock.BedrockPolygon;
import io.github.stannummc.stannum.compat.tacz.CubeGeometry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(value = {BedrockCubeBox.class, BedrockCubePerFace.class}, remap = false)
interface TacZCubeGeometryMixin extends CubeGeometry {
    @Override
    @Accessor("polygons") BedrockPolygon[] stannum$polygons();
}
