package io.github.stannummc.stannum.mixin.cataclysm;

import com.github.L_Ender.cataclysm.entity.effect.ScreenShake_Entity;
import com.github.L_Ender.cataclysm.entity.projectile.Void_Rune_Entity;
import io.github.stannummc.stannum.compat.CataclysmCompat;
import com.github.L_Ender.cataclysm.config.CMCommonConfig;
import com.github.L_Ender.cataclysm.init.ModSounds;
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
@Mixin(targets = "com.github.L_Ender.cataclysm.items.Void_forge", remap = false)
public abstract class CataclysmVoidForgeMixin extends PickaxeItem {
    @Unique
    private static final float[] STANNUM_RAY_ANGLES = {
            0.0F, 0.3F, -0.3F, 0.6F, -0.6F, 0.9F, -0.9F
    };

    protected CataclysmVoidForgeMixin(Tier tier, Item.Properties properties) {
        super(tier, properties);
    }

    @Inject(
            method = "useOn(Lnet/minecraft/world/item/context/UseOnContext;)Lnet/minecraft/world/InteractionResult;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void stannum$fastUseOn(UseOnContext context, CallbackInfoReturnable<InteractionResult> cir) {
        if (!CataclysmCompat.VOID_FORGE_ENABLED) {
            return;
        }
        Player player = context.getPlayer();
        if (player == null) {
            return;
        }
        ItemStack stack = context.getItemInHand();
        if (player.getMainHandItem() != stack) {
            return;
        }
        SoundEvent explosionSound = ModSounds.EXPLOSION.get();
        if (explosionSound == null) {
            return;
        }

        int standingOnYPos = Mth.floor(player.getY()) - 3;
        Level world = context.getLevel();
        Vec3 looking = player.getLookAngle();
        double startY = player.getY() + 1.0D;
        double playerX = player.getX();
        double playerZ = player.getZ();

        world.playSound(
                null,
                playerX,
                player.getY(),
                playerZ,
                explosionSound,
                SoundSource.PLAYERS,
                1.5F,
                1.0F / (player.getRandom().nextFloat() * 0.4F + 0.8F));
        ScreenShake_Entity.ScreenShake(world, player.position(), 30.0F, 0.1F, 0, 30);

        CataclysmCompat.MutablePosPair scratch = CataclysmCompat.borrowPosPair();
        float runeDamage = (float) CMCommonConfig.VoidForge.runeDamage;
        for (float angle : STANNUM_RAY_ANGLES) {
            Vec3 ray = angle == 0.0F ? looking : looking.yRot(angle);
            float yaw = (float) Mth.atan2(ray.z, ray.x);
            player.getCooldowns().addCooldown(this, CMCommonConfig.VoidForge.cooldown);
            double cos = (double) Mth.cos(yaw);
            double sin = (double) Mth.sin(yaw);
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
        if (!CataclysmCompat.VOID_FORGE_ENABLED) {
            return;
        }
        cir.setReturnValue(stannum$spawnRuneAt(
                x, y, z, lowestYCheck, yRot, warmupDelayTicks,
                (float) CMCommonConfig.VoidForge.runeDamage, world, player, CataclysmCompat.borrowPosPair()));
    }

    @Unique
    private static boolean stannum$spawnRuneAt(double x, double y, double z, int lowestYCheck,
                                               float yRot, int warmupDelayTicks, float damage,
                                               Level world, Player player,
                                               CataclysmCompat.MutablePosPair scratch) {
        int bx = Mth.floor(x);
        int by = Mth.floor(y);
        int bz = Mth.floor(z);
        BlockPos.MutableBlockPos pos = scratch.pos;
        BlockPos.MutableBlockPos below = scratch.below;
        boolean found = false;
        double topOffset = 0.0D;

        do {
            below.set(bx, by - 1, bz);
            BlockState belowState = world.getBlockState(below);
            if (belowState.isFaceSturdy(world, below, Direction.UP)) {
                pos.set(bx, by, bz);
                if (!world.isEmptyBlock(pos)) {
                    BlockState state = world.getBlockState(pos);
                    VoxelShape shape = state.getCollisionShape(world, pos);
                    if (!shape.isEmpty()) {
                        topOffset = shape.max(Direction.Axis.Y);
                    }
                }
                found = true;
                break;
            }
            --by;
        } while (by >= lowestYCheck);

        if (found) {
            world.addFreshEntity(new Void_Rune_Entity(
                    world, x, (double) by + topOffset, z,
                    yRot, warmupDelayTicks, damage, player));
            return true;
        }
        return false;
    }
}
