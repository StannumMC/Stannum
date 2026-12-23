package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.List;
import java.util.function.Predicate;

/** Removes the isolated carpet callback while preserving config, world lookup and context call order. */
public final class ShetiphianCollisionBytecodePatcher {
    public static final String PROPERTY = "stannum.shetiphianFastCollision";

    public static final String TARGET_CLASS_NAME =
            "net.minecraft.world.level.block.state.BlockBehaviour";
    public static final String TARGET_INTERNAL_NAME =
            "net/minecraft/world/level/block/state/BlockBehaviour";
    public static final String BEHAVIOUR_SHAPE_DESC = SlashBladeCollisionBytecodePatcher.BEHAVIOUR_SHAPE_DESC;

    public static final String SPC_MIXIN_CLASS =
            "shetiphian.core.mixins.SPC_CarpetPassthrough";
    public static final String SPC_HANDLER_SUFFIX =
            "shetiphiancore_getCollisionShape_CarpetPassthrough";

    private static final List<Predicate<AbstractInsnNode>> SHAPE = List.of(BytecodeInstructions.member(
            Opcodes.INVOKESTATIC, "net/minecraft/world/phys/shapes/Shapes",
            "m_83040_", "()Lnet/minecraft/world/phys/shapes/VoxelShape;"));

    private ShetiphianCollisionBytecodePatcher() {}

    public static boolean isEnabled() {
        return Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));
    }

    public static boolean isCompatible(BytecodeProbe probe) {
        return probe != null && probe.hasClass("shetiphian.core.Configuration")
                && probe.hasMethod(TARGET_CLASS_NAME, "m_5939_", BEHAVIOUR_SHAPE_DESC)
                && probe.resolveMethod(SPC_MIXIN_CLASS, SPC_HANDLER_SUFFIX,
                MixinHeadCallback.handlerDescriptor(BEHAVIOUR_SHAPE_DESC),
                handler -> ShapeCallbackBody.match(handler, 5, SHAPE) != null) != null;
    }

    public static int patchPostApply(String targetClassName, ClassNode targetClass) {
        return isEnabled() && TARGET_CLASS_NAME.equals(targetClassName) && patch(targetClass) ? 1 : 0;
    }

    public static boolean patch(ClassNode target) {
        if (target == null || target.methods == null) {
            return false;
        }
        boolean patched = false;
        for (MethodNode method : target.methods) {
            if ((method.access & Opcodes.ACC_STATIC) != 0 || !BEHAVIOUR_SHAPE_DESC.equals(method.desc)
                    || !("m_5939_".equals(method.name) || "getCollisionShape".equals(method.name))) {
                continue;
            }
            var callback = MixinHeadCallback.findUnique(target, method,
                    (call, handler) -> MixinHeadCallback.belongsTo(handler, SPC_MIXIN_CLASS,
                            call.name.endsWith("$" + SPC_HANDLER_SUFFIX))
                            && ShapeCallbackBody.match(handler, 5, SHAPE) != null);
            if (callback != null) {
                ShapeCallbackBody.match(callback.handler(), 5, SHAPE).inline(method, callback);
                patched = true;
            }
        }
        return patched;
    }
}
