package io.github.stannummc.stannum.startup;

import com.sun.tools.attach.VirtualMachine;
import java.nio.file.Path;

/** Loads the embedded Stannum agent into the Java process that launched this helper. */
public final class AttachParent {
    private AttachParent() {}

    public static void main(String[] args) {
        try {
            if (args.length != 2) throw new IllegalArgumentException("Expected instance and attach request");
            ProcessHandle owner = ProcessHandle.current().parent().orElseThrow(
                    () -> new IllegalStateException("Game parent is unavailable"));
            Path agent = Path.of(AttachParent.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            VirtualMachine game = VirtualMachine.attach(Long.toString(owner.pid()));
            try {
                game.loadAgent(agent.toString(), args[1] + "\n" + args[0]);
            } finally {
                game.detach();
            }
        } catch (Exception failure) {
            System.out.println("[Stannum Startup] Java agent unavailable (" + failure.getClass().getSimpleName()
                    + "): " + failure.getMessage());
            System.exit(1);
        }
    }
}
