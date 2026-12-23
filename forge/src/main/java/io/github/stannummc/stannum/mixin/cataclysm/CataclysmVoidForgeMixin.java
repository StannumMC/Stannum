package io.github.stannummc.stannum.mixin.cataclysm;

import com.github.L_Ender.cataclysm.entity.effect.ScreenShake_Entity;
import com.github.L_Ender.cataclysm.entity.projectile.Void_Rune_Entity;
import io.github.stannummc.stannum.compat.CataclysmCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(
        targets = {
                "com.github.L_Ender.cataclysm.items.void_forge",
                "com.github.L_Ender.cataclysm.items.Void_forge"
        },
        remap = false
)
public abstract class CataclysmVoidForgeMixin extends PickaxeItem {
    @Unique
    private static final float[] STANNUM_RAY_ANGLES = {
            0.0F, 0.3F, -0.3F, 0.6F, -0.6F, 0.9F, -0.9F
    };

    protected CataclysmVoidForgeMixin(Tier tier, int attackDamage, float attackSpeed, Item.Properties properties) {
        super(tier, attackDamage, attackSpeed, properties);
    }

    @Inject(
            method = "m_6225_(Lnet/minecraft/world/item/context/UseOnContext;)Lnet/minecraft/world/InteractionResult;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void stannum$fastUseOn(UseOnContext context, CallbackInfoReturnable<InteractionResult> cir) {
        if (!CataclysmCompat.VOID_FORGE_ENABLED || !CataclysmCompat.canUseFastVoidForge()) {
            return;
        }
        Player player = context.m_43723_();
        if (player == null) {
            return;
        }
        ItemStack stack = context.m_43722_();
        if (player.m_21205_() != stack) {
            return;
        }
        SoundEvent explosionSound = CataclysmCompat.resolveVoidForgeSound();
        if (explosionSound == null) {
            return;
        }

        int standingOnYPos = Mth.m_14107_(player.m_20186_()) - 3;
        Level world = context.m_43725_();
        Vec3 looking = player.m_20154_();
        double startY = player.m_20186_() + 1.0D;
        double playerX = player.m_20185_();
        double playerZ = player.m_20189_();

        world.m_6263_(
                null,
                playerX,
                player.m_20186_(),
                playerZ,
                explosionSound,
                SoundSource.PLAYERS,
                1.5F,
                1.0F / (player.m_217043_().m_188501_() * 0.4F + 0.8F));
        ScreenShake_Entity.ScreenShake(world, player.m_20182_(), 30.0F, 0.1F, 0, 30);

        // Apply item cooldown once instead of 7 times inside the ray loop.
        player.m_36335_().m_41524_(this, CataclysmCompat.getVoidForgeCooldown());

        CataclysmCompat.MutablePosPair scratch = CataclysmCompat.borrowPosPair();
        float runeDamage = (float) CataclysmCompat.getVoidRuneDamage();
        for (float angle : STANNUM_RAY_ANGLES) {
            Vec3 ray = angle == 0.0F ? looking : looking.m_82524_(angle);
            float yaw = (float) Mth.m_14136_(ray.f_82481_, ray.f_82479_);
            double cos = (double) Mth.m_14089_(yaw);
            double sin = (double) Mth.m_14031_(yaw);
            for (int step = 0; step < 5; ++step) {
                double distance = 1.75D * (double) (step + 1);
                stannum$spawnRuneAt(
                        playerX + cos * distance,
                        startY,
                        playerZ + sin * distance,
                        standingOnYPos,
                        yaw,
                        step,
                        runeDamage,
                        world,
                        player,
                        scratch);
            }
        }
        cir.setReturnValue(InteractionResult.SUCCESS);
    }

    @Inject(
            method = "spawnFangs(DDDIFILnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;)Z",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void stannum$fastSpawnFangs(double x, double y, double z, int lowestYCheck,
                                        float yRot, int warmupDelayTicks,
                                        Level world, Player player,
                                        CallbackInfoReturnable<Boolean> cir) {
        if (!CataclysmCompat.VOID_FORGE_ENABLED || !CataclysmCompat.canUseFastVoidForge()) {
            return;
        }
        cir.setReturnValue(stannum$spawnRuneAt(
                x, y, z, lowestYCheck, yRot, warmupDelayTicks,
                (float) CataclysmCompat.getVoidRuneDamage(), world, player, CataclysmCompat.borrowPosPair()));
    }

    @Unique
    private static boolean stannum$spawnRuneAt(double x, double y, double z, int lowestYCheck,
                                               float yRot, int warmupDelayTicks, float damage,
                                               Level world, Player player,
                                               CataclysmCompat.MutablePosPair scratch) {
        int bx = Mth.m_14107_(x);
        int by = Mth.m_14107_(y);
        int bz = Mth.m_14107_(z);
        BlockPos.MutableBlockPos pos = scratch.pos;
        BlockPos.MutableBlockPos below = scratch.below;
        boolean found = false;
        double topOffset = 0.0D;

        do {
            below.m_122178_(bx, by - 1, bz);
            BlockState belowState = world.m_8055_(below);
            if (belowState.m_60783_(world, below, Direction.UP)) {
                pos.m_122178_(bx, by, bz);
                if (!world.m_46859_(pos)) {
                    BlockState state = world.m_8055_(pos);
                    VoxelShape shape = state.m_60812_(world, pos);
                    if (!shape.m_83281_()) {
                        topOffset = shape.m_83297_(Direction.Axis.Y);
                    }
                }
                found = true;
                break;
            }
            --by;
        } while (by >= lowestYCheck);

        if (found) {
            world.m_7967_(new Void_Rune_Entity(
                    world, x, (double) by + topOffset, z,
                    yRot, warmupDelayTicks, damage, player));
            return true;
        }
        return false;
    }
}
