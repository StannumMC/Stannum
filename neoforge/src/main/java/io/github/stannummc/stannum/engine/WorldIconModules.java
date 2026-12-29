package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.RenderTarget.method;
import static org.objectweb.asm.Opcodes.*;

final class WorldIconModules {
    private static final String ICON = "dev.ftb.mods.ftbchunks.client.mapicon.EntityMapIcon";
    private static final String OPTION = "stannum.ftbMinimapIcons";

    private WorldIconModules() {}

    static MixinModule module() {
        var screen = new RenderTarget("dev.ftb.mods.ftbchunks.client.FTBChunksClient", WorldIconModules::screen);
        return MixinModule.forMod("ftbchunks_world", "ftbchunks", "FTB Chunks world icons", "ftbchunks")
                .anchors(screen.owner())
                .optInGroup(java.util.List.of("EntityIconSourceMixin"), java.util.List.of(OPTION), OPTION,
                        p -> screen.matches(p) && supported(p))
                .optInPatch("InWorldIconMixin", OPTION, p -> screen.matches(p) && supported(p), screen::patch)
                .build();
    }

    private static boolean supported(BytecodeProbe probe) {
        var icon = probe.findClass(ICON);
        var map = probe.findClass("dev.ftb.mods.ftbchunks.api.client.icon.MapType");
        var distance = probe.findClass("dev.ftb.mods.ftblibrary.math.MathUtils");
        var entity = probe.findClass("net.minecraft.world.entity.Entity");
        return icon != null && map != null && distance != null && entity != null
                && probe.hasField(ICON, "entity", "Lnet/minecraft/world/entity/Entity;")
                && method(icon, "getPos", "(F)Lnet/minecraft/world/phys/Vec3;",
                "7710d3bc062c056b844bfa0b182ede27e2f49b6242eebbf52a77eb9aa3520f9a") != null
                && method(icon, "isVisible", "(Ldev/ftb/mods/ftbchunks/api/client/icon/MapType;DZ)Z",
                "1846a73f256fffe89789c68f0a3abfc957d55953acaa717f87f8509721063e17") != null
                && method(map, "isWorldIcon", "()Z",
                "5b6406dcc5f376daab2a1e6b7b6b69cf3f30f965c6da7f74e25e9abc3781fb58") != null
                && method(distance, "dist", "(DDDDDD)D",
                "0099d2ee486502924868bdc97f09701b0b6f446d12c97de5c040d4292c3c0b28") != null
                && method(distance, "distSq", "(DDDDDD)D",
                "5fad43616ab72b1aa9d645d8411162bb54775cca46852c0965e03a7c46eff448") != null
                && method(distance, "sqrt", "(D)D",
                "b1e37ba9041c111073f1c988a75c665abcda59895d0da0412997bb0b3987fac3") != null
                && getter(entity, "getPosition", "(F)Lnet/minecraft/world/phys/Vec3;",
                "dd38079203efb416e6a291b439d8113ba7b0304b6582030acbbb3699902e63fe")
                && getter(entity, "getX", "()D", "d4e7eeba33a065bd5645c3266bcd4db56e8a13802a0446a6438a004cd45c3911")
                && getter(entity, "getY", "()D", "ce7352f9c5c6112bf2126f639178c0f5da1f35658b7116d2c058880cdd5b95b1")
                && getter(entity, "getZ", "()D", "06059f43de6783e499063a2d27c16c5703e140f2c34f65e77945400959ccc70c");
    }

    private static boolean getter(ClassNode node, String name, String desc, String expected) {
        var getter = method(node, name, desc, expected);
        return getter != null && (getter.access & ACC_FINAL) != 0;
    }

    private static Runnable screen(ClassNode node) {
        var draw = method(node, "drawInWorldIcons", "(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/gui/GuiGraphics;"
                + "Lnet/minecraft/client/DeltaTracker;DDDII)V",
                "19ca85bb9bac89e1624dd96c9c4a1be876b890e4c943c9f41bf3ee19ea572a00");
        if (draw == null) return null;
        var graph = BytecodeInstructions.of(draw);
        if (!graph.jumpsTo(161, 17)) return null;
        return () -> {
            // Store the already-read tick fraction in the position slot until getPos overwrites it.
            var code = graph.code();
            draw.instructions.remove(code[24]);
            var check = new InsnList();
            check.add(new VarInsnNode(FSTORE, 17));
            check.add(new VarInsnNode(ALOAD, 16));
            check.add(new VarInsnNode(FLOAD, 17));
            check.add(new LdcInsnNode(Type.getObjectType(ICON.replace('.', '/'))));
            check.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/EntityIconSource",
                    "onlyMinimap", "(Ljava/lang/Object;FLjava/lang/Class;)Z", true));
            check.add(new JumpInsnNode(IFNE, ((JumpInsnNode) code[161]).label));
            check.add(new VarInsnNode(ALOAD, 16));
            check.add(new VarInsnNode(FLOAD, 17));
            draw.instructions.insertBefore(code[28], check);
        };
    }
}
