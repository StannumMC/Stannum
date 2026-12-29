package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageComputerPatch {
    private StorageComputerPatch() {}

    static final String TERMINAL = "dan200.computercraft.shared.computer.terminal.NetworkedTerminal";

    static MixinModule module() {
        return MixinModule.forMod("computercraft", "computercraft", "CC: Tweaked", "computercraft")
                .anchors(TERMINAL)
                .optInServerPatch("TerminalColoursMixin", "stannum.terminalColours",
                        p -> original(method(p.findClass("dan200.computercraft.core.util.Colour"), "<clinit>", "()V"),
                                "70dd4c1fcdf44b2511500291")
                                && original(method(p.findClass("dan200.computercraft.core.terminal.Terminal"),
                                "getColour", "(CLdan200/computercraft/core/util/Colour;)I"), "4cd66d151bf10184480a97c6")
                                && COLOURS.matches(p, TERMINAL),
                        n -> COLOURS.edit(n, true))
                .build();
    }

    static final Edit COLOURS = (target, apply) -> {
        var write = method(target, "write", "()Ldan200/computercraft/shared/computer/terminal/TerminalState;");
        if (!original(write, "2b188929d861edf3ed048938")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(write).code();
            for (int index : new int[]{65, 72}) {
                // Keep the original character read and Colour initialization at the same point.
                write.instructions.insertBefore(code[index], new InsnNode(POP));
                write.instructions.set(code[index], new MethodInsnNode(INVOKESTATIC,
                        "io/github/stannummc/stannum/compat/storage/TerminalColours",
                        index == 65 ? "background" : "foreground", "(C)I", false));
            }
        }
        return true;
    };
}
