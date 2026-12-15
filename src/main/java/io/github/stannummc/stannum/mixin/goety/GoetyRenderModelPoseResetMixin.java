package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.client.render.model.ArmoredIllagerModel;
import com.Polarice3.Goety.client.render.model.BeastHeadModel;
import com.Polarice3.Goety.client.render.model.BlackBeastModel;
import com.Polarice3.Goety.client.render.model.BlackguardModel;
import com.Polarice3.Goety.client.render.model.BlastlingModel;
import com.Polarice3.Goety.client.render.model.BoundIllagerAnimatedModel;
import com.Polarice3.Goety.client.render.model.CarrionMaggotModel;
import com.Polarice3.Goety.client.render.model.CrusherModel;
import com.Polarice3.Goety.client.render.model.CryologerModel;
import com.Polarice3.Goety.client.render.model.DrownedNecromancerModel;
import com.Polarice3.Goety.client.render.model.EarthFistModel;
import com.Polarice3.Goety.client.render.model.EnderKeeperModel;
import com.Polarice3.Goety.client.render.model.EndersentModel;
import com.Polarice3.Goety.client.render.model.EntangleVinesModel;
import com.Polarice3.Goety.client.render.model.GeomancerModel;
import com.Polarice3.Goety.client.render.model.GnasherModel;
import com.Polarice3.Goety.client.render.model.GraveGolemModel;
import com.Polarice3.Goety.client.render.model.GulfTentacleModel;
import com.Polarice3.Goety.client.render.model.IceGolemModel;
import com.Polarice3.Goety.client.render.model.IceologerModel;
import com.Polarice3.Goety.client.render.model.IllagerServantModel;
import com.Polarice3.Goety.client.render.model.LeapleafModel;
import com.Polarice3.Goety.client.render.model.MinionModel;
import com.Polarice3.Goety.client.render.model.MinisterModel;
import com.Polarice3.Goety.client.render.model.MinistrosityModel;
import com.Polarice3.Goety.client.render.model.NecromancerModel;
import com.Polarice3.Goety.client.render.model.PikerModel;
import com.Polarice3.Goety.client.render.model.PoisonQuillVineModel;
import com.Polarice3.Goety.client.render.model.PreacherModel;
import com.Polarice3.Goety.client.render.model.QuickGrowingVineModel;
import com.Polarice3.Goety.client.render.model.ReaperModel;
import com.Polarice3.Goety.client.render.model.RedstoneCubeModel;
import com.Polarice3.Goety.client.render.model.RedstoneGolemModel;
import com.Polarice3.Goety.client.render.model.RedstoneMonstrosityModel;
import com.Polarice3.Goety.client.render.model.SnarelingModel;
import com.Polarice3.Goety.client.render.model.SquallGolemModel;
import com.Polarice3.Goety.client.render.model.StormCasterModel;
import com.Polarice3.Goety.client.render.model.TidalSurgeModel;
import com.Polarice3.Goety.client.render.model.TridentStormModel;
import com.Polarice3.Goety.client.render.model.VanguardModel;
import com.Polarice3.Goety.client.render.model.ViciousPikeModel;
import com.Polarice3.Goety.client.render.model.VizierModel;
import com.Polarice3.Goety.client.render.model.WatchlingModel;
import com.Polarice3.Goety.client.render.model.WhispererModel;
import com.Polarice3.Goety.client.render.model.WightModel;
import com.Polarice3.Goety.client.render.model.WildfireModel;
import com.Polarice3.Goety.client.render.model.WindCallerModel;
import com.Polarice3.Goety.client.render.model.WitherNecromancerModel;
import com.Polarice3.Goety.client.render.model.WraithModel;
import io.github.stannummc.stannum.compat.ModelPartFastStream;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.stream.Stream;

@Mixin(
        value = {
                ArmoredIllagerModel.class,
                BeastHeadModel.class,
                BlackBeastModel.class,
                BlackguardModel.class,
                BlastlingModel.class,
                BoundIllagerAnimatedModel.class,
                CarrionMaggotModel.class,
                CrusherModel.class,
                CryologerModel.class,
                DrownedNecromancerModel.class,
                EarthFistModel.class,
                EnderKeeperModel.class,
                EndersentModel.class,
                EntangleVinesModel.class,
                GeomancerModel.class,
                GnasherModel.class,
                GraveGolemModel.class,
                GulfTentacleModel.class,
                IceGolemModel.class,
                IceologerModel.class,
                IllagerServantModel.class,
                LeapleafModel.class,
                MinionModel.class,
                MinisterModel.class,
                MinistrosityModel.class,
                NecromancerModel.class,
                PikerModel.class,
                PoisonQuillVineModel.class,
                PreacherModel.class,
                QuickGrowingVineModel.class,
                ReaperModel.class,
                RedstoneCubeModel.class,
                RedstoneGolemModel.class,
                RedstoneMonstrosityModel.class,
                SnarelingModel.class,
                SquallGolemModel.class,
                StormCasterModel.class,
                TidalSurgeModel.class,
                TridentStormModel.class,
                VanguardModel.class,
                ViciousPikeModel.class,
                VizierModel.class,
                WatchlingModel.class,
                WhispererModel.class,
                WightModel.class,
                WildfireModel.class,
                WindCallerModel.class,
                WitherNecromancerModel.class,
                WraithModel.class
        },
        remap = false
)
public abstract class GoetyRenderModelPoseResetMixin {
    @Redirect(
            method = "setupAnim",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/model/geom/ModelPart;m_171331_()Ljava/util/stream/Stream;"
            ),
            remap = false
    )
    private Stream<ModelPart> stannum$reusablePartsStream(ModelPart part) {
        return ModelPartFastStream.reusableStream(part);
    }
}
