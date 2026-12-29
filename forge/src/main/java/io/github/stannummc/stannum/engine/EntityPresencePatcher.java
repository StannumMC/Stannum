package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class EntityPresencePatcher {
    static final String HOPPER = "vazkii.botania.common.block.flower.functional.HopperhockBlockEntity";
    static final String CAMERA = "com.bobmowzie.mowziesmobs.client.ClientEventHandler";
    private static final String FRAME = "net.minecraft.world.entity.decoration.ItemFrame";
    private static final String SHAKE = "com.bobmowzie.mowziesmobs.server.entity.effects.EntityCameraShake";
    private static final String STORAGE = "net.minecraft.world.level.entity.EntitySectionStorage";
    private static final String QUERY = "net.minecraft.world.level.entity.EntityTypeTest";
    private static final String HOOK = "io/github/stannummc/stannum/compat/EntityPresence";
    private static final String WORLD = "Lnet/minecraft/world/level/Level;";
    private static final String TYPE = "Lnet/minecraft/world/entity/EntityType;";
    private static final String TEST = "Lnet/minecraft/world/level/entity/EntityTypeTest;";
    private static final String BOX = "Lnet/minecraft/world/phys/AABB;";
    private static final String FILTER = "Lnet/minecraft/util/AbortableIterationConsumer;)V";
    private static final String GUARD = "(Ljava/lang/Object;" + TEST + BOX + "Ljava/lang/Object;)Z";

    private EntityPresencePatcher() {}

    static boolean compatible(BytecodeProbe p, boolean shake) {
        return (shake ? original(method(p.findClass(CAMERA), "onSetupCamera",
                "(Lnet/minecraftforge/client/event/ViewportEvent$ComputeCameraAngles;)V"), "bf82b7e2981e2a3157289329")
                : original(method(p.findClass(HOPPER), "getFilterForInventory",
                "(" + WORLD + "Lnet/minecraft/core/BlockPos;Z)Ljava/util/List;"), "d2a62bc731e8fbbefc75d79c"))
                && original(method(p.findClass(QUERY), "m_156916_", "(Ljava/lang/Class;)" + TEST), "3bd7572b6772d52b76cf2d23")
                && test(p.findClass(QUERY + "$1"), shake, false)
                && constructors(p.findClass(shake ? SHAKE : FRAME), shake, false)
                && storage(p.findClass(STORAGE), shake, false);
    }

    static boolean test(ClassNode node, boolean shake, boolean apply) {
        String marker = HOOK + (shake ? "$ShakeTest" : "$FrameTest");
        if (!original(method(node, "<init>", "(Ljava/lang/Class;)V"), "c80586e66d040e6d54591fb7")
                || !original(method(node, "m_142225_", "()Ljava/lang/Class;"), "dad146a50858823cb49ae8c9")
                || !original(method(node, "m_141992_", "(Ljava/lang/Object;)Ljava/lang/Object;"), "ffed585a3d40aee89d000325")
                || node.interfaces.contains(marker)) return false;
        if (apply) node.interfaces.add(marker);
        return true;
    }

    static boolean constructors(ClassNode node, boolean shake, boolean apply) {
        String marker = HOOK + (shake ? "$Shake" : "$Frame");
        if (node == null || node.interfaces.contains(marker)
                || node.methods.stream().filter(m -> m.name.equals("<init>")).count() != (shake ? 2 : 3)
                || !original(method(node, "<init>", "(" + TYPE + WORLD + ")V"),
                shake ? "5854083fa1583387b4eb0100" : "637b5ed5bffb8d29351868fc")) return false;
        if (shake) {
            if (!original(method(node, "<init>", "(" + WORLD + "Lnet/minecraft/world/phys/Vec3;FFII)V"),
                    "ccf3b575d527b88339a5182f")) return false;
        } else {
            String args = WORLD + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)V";
            if (!original(method(node, "<init>", "(" + args), "a2a958e4f29e2a37c6a9a100")
                    || !original(method(node, "<init>", "(" + TYPE + args), "8aa839fce595bc874205a836")) return false;
        }
        if (!apply) return true;
        for (var m : node.methods) {
            if (m.name.equals("<init>")) {
                m.instructions.insert(new MethodInsnNode(INVOKESTATIC, HOOK, shake ? "shakeCreated" : "frameCreated", "()V", false));
            }
        }
        node.interfaces.add(marker);
        return true;
    }

    static boolean storage(ClassNode node, boolean shake, boolean apply) {
        var m = method(node, "m_261191_", "(" + TEST + BOX + FILTER);
        if (m == null || !original(method(node, "m_188362_", "(" + BOX + FILTER),
                "e6bb59d3b235c36bcf438383", "a5a9e727f122d12cb3a40d5b")) return false;
        var body = m;
        if (apply && of(m).code().length == 15) {
            // Accept only the identical guard for the other entity type ahead of the original method.
            body = new MethodNode(m.access, m.name, m.desc, null, null);
            m.accept(body);
            var b = of(body);
            if (!b.matches(0, List.of(variable(ALOAD, 0), variable(ALOAD, 1), variable(ALOAD, 2), variable(ALOAD, 3),
                    member(INVOKESTATIC, HOOK, shake ? "noFrame" : "noShake", GUARD), opcode(IFEQ)))
                    || !b.jumpsTo(5, 7) || b.code()[6].getOpcode() != RETURN) return false;
            for (int i = 0; i < 7; i++) body.instructions.remove(b.code()[i]);
        }
        if (!original(body, "b5964d836e2554d8125428f2")) return false;
        if (!apply) return true;
        var guard = new MethodNode();
        var normal = new Label();
        for (int i = 0; i < 4; i++) guard.visitVarInsn(ALOAD, i);
        guard.visitMethodInsn(INVOKESTATIC, HOOK, shake ? "noShake" : "noFrame", GUARD, false);
        guard.visitJumpInsn(IFEQ, normal);
        guard.visitInsn(RETURN);
        guard.visitLabel(normal);
        m.instructions.insert(guard.instructions);
        return true;
    }
}
