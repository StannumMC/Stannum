package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.List;
import java.util.function.Predicate;

/** Removes SlashBlade's isolated collision and visual callbacks without changing the order of their checks. */
public final class SlashBladeCollisionBytecodePatcher {
    public static final String PROPERTY = "stannum.slashBladeFastCollision";

    public static final String TARGET_CLASS_NAME =
            "net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase";
    public static final String TARGET_INTERNAL_NAME =
            "net/minecraft/world/level/block/state/BlockBehaviour$BlockStateBase";
    public static final String BLOCK_BEHAVIOUR_CLASS_NAME =
            "net.minecraft.world.level.block.state.BlockBehaviour";
    public static final String SLASHBLADE_MIXIN_CLASS =
            "mods.flammpfeil.slashblade.mixin.MixinBlockBehaviour";

    public static final String STATE_BASE_SHAPE_DESC =
            "(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;"
                    + "Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;";
    public static final String BEHAVIOUR_SHAPE_DESC =
            "(Lnet/minecraft/world/level/block/state/BlockState;" + STATE_BASE_SHAPE_DESC.substring(1);

    private static final List<Predicate<AbstractInsnNode>> COLLISION = shapeExpression(1, "getCollisionShape");
    private static final List<Predicate<AbstractInsnNode>> VISUAL = shapeExpression(1, "getVisualShape");

    private SlashBladeCollisionBytecodePatcher() {}

    public static boolean isEnabled() {
        return Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));
    }

    public static boolean isCompatible(BytecodeProbe probe) {
        if (probe == null || !probe.hasMethod(TARGET_CLASS_NAME, "getCollisionShape", STATE_BASE_SHAPE_DESC)
                || !probe.hasMethod(TARGET_CLASS_NAME, "getVisualShape", STATE_BASE_SHAPE_DESC)) {
            return false;
        }
        String handlerDesc = MixinHeadCallback.handlerDescriptor(STATE_BASE_SHAPE_DESC);
        return probe.resolveMethod(SLASHBLADE_MIXIN_CLASS, "getCollisionShape", handlerDesc,
                handler -> ShapeCallbackBody.match(handler, 4, COLLISION) != null) != null
                && probe.resolveMethod(SLASHBLADE_MIXIN_CLASS, "getVisualShape", handlerDesc,
                handler -> ShapeCallbackBody.match(handler, 4, VISUAL) != null) != null;
    }

    public static int patchPostApply(String targetClassName, ClassNode targetClass) {
        return isEnabled() && (TARGET_CLASS_NAME.equals(targetClassName)
                || BLOCK_BEHAVIOUR_CLASS_NAME.equals(targetClassName)) && patch(targetClass) ? 1 : 0;
    }

    public static boolean patch(ClassNode target) {
        if (target == null || target.methods == null) {
            return false;
        }
        boolean patched = false;
        for (MethodNode method : target.methods) {
            if ((method.access & Opcodes.ACC_STATIC) != 0 || method.instructions.size() == 0) {
                continue;
            }
            boolean base = STATE_BASE_SHAPE_DESC.equals(method.desc);
            if (!base && !BEHAVIOUR_SHAPE_DESC.equals(method.desc)) {
                continue;
            }
            if ("getCollisionShape".equals(method.name)) {
                patched |= patchShapeMethod(target, method, base ? 4 : 5, "getCollisionShape",
                        base ? COLLISION : shapeExpression(2, "getCollisionShape"));
            } else if ("getVisualShape".equals(method.name)) {
                patched |= patchShapeMethod(target, method, base ? 4 : 5, "getVisualShape",
                        base ? VISUAL : shapeExpression(2, "getVisualShape"));
            }
        }
        return patched;
    }

    private static boolean patchShapeMethod(ClassNode target, MethodNode method, int callbackSlot,
                                            String handlerName, List<Predicate<AbstractInsnNode>> shape) {
        var callback = MixinHeadCallback.findUnique(target, method,
                (call, handler) -> MixinHeadCallback.belongsTo(handler, SLASHBLADE_MIXIN_CLASS,
                        call.name.endsWith("$" + handlerName))
                        && ShapeCallbackBody.match(handler, callbackSlot, shape) != null);
        if (callback == null) {
            return false;
        }
        ShapeCallbackBody.match(callback.handler(), callbackSlot, shape).inline(method, callback);
        return true;
    }

    private static List<Predicate<AbstractInsnNode>> shapeExpression(int worldSlot, String shapeMethod) {
        String block = "net/minecraft/world/level/block/Block";
        var scaffolding = BytecodeInstructions.member(Opcodes.GETSTATIC, "net/minecraft/world/level/block/Blocks",
                "SCAFFOLDING", "L" + block + ";");
        return List.of(scaffolding, BytecodeInstructions.member(Opcodes.INVOKEVIRTUAL, block, "defaultBlockState",
                        "()Lnet/minecraft/world/level/block/state/BlockState;"),
                ShapeCallbackBody.load(worldSlot), ShapeCallbackBody.load(worldSlot + 1),
                ShapeCallbackBody.load(worldSlot + 2),
                BytecodeInstructions.member(Opcodes.INVOKEVIRTUAL, "net/minecraft/world/level/block/state/BlockState", shapeMethod, STATE_BASE_SHAPE_DESC));
    }
}
