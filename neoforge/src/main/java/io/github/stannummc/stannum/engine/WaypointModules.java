package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.MethodInsnNode;
import static org.objectweb.asm.Opcodes.INVOKESTATIC;

final class WaypointModules {
    private WaypointModules() {}

    static MixinModule module() {
        var waypoint = new RenderTarget("xaero.hud.minimap.waypoint.render.AbstractWaypointRenderProvider", node -> {
            var begin = RenderTarget.method(node, "begin", "(Lxaero/hud/minimap/element/render/MinimapElementRenderLocation;"
                    + "Lxaero/hud/minimap/waypoint/render/AbstractWaypointRenderContext;)V",
                    "65b0a42b6c0cc81a9c58feee737ce2f471f7aa718fc0ca1ac2c6138aea8a2e16");
            if (begin == null) return null;
            return () -> {
                var code = BytecodeInstructions.of(begin).code();
                begin.instructions.remove(code[96]);
                begin.instructions.remove(code[99]);
                begin.instructions.remove(code[100]);
                begin.instructions.set(code[101], new MethodInsnNode(INVOKESTATIC,
                        "io/github/stannummc/stannum/compat/WaypointIterator", "sorted",
                        "(Ljava/util/List;Ljava/util/function/Predicate;)Ljava/util/Iterator;", false));
            };
        });
        return MixinModule.forMod("xaero_waypoints", "xaerominimap", "Xaero minimap waypoints", "xaerominimap")
                .anchors(waypoint.owner())
                .optInPatch("WaypointIteratorMixin", "stannum.emptyWaypointStream", waypoint::matches, waypoint::patch)
                .build();
    }
}
