package io.github.stannummc.stannum.compat;

import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;

/** Marks a PoseStack with unchanged position transforms. The isolated hat point never consumes normals. */
public interface StandardHatPose {
    static void transform(ModelPart part, Vector4f point) {
        var matrix = new Matrix4f().translate(part.f_104200_, part.f_104201_, part.f_104202_);
        if (part.f_104203_ != 0 || part.f_104204_ != 0 || part.f_104205_ != 0) {
            matrix.rotate(new Quaternionf().rotationZYX(part.f_104205_, part.f_104204_, part.f_104203_));
        }
        if (part.f_233553_ != 1 || part.f_233554_ != 1 || part.f_233555_ != 1) {
            matrix.scale(part.f_233553_, part.f_233554_, part.f_233555_);
        }
        matrix.transform(point);
    }
}
