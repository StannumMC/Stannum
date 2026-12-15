package io.github.stannummc.stannum.bootstrap;

import io.github.stannummc.stannum.startup.shared.StartupWork;

import java.io.File;
import java.io.IOException;
import java.lang.module.ModuleFinder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

final class AutoAttach {
    private AutoAttach() {}

    static void request(Path instance) {
        if (Boolean.getBoolean(StartupWork.AGENT_ACTIVE)
                || !Boolean.parseBoolean(System.getProperty("stannum.startup.autoAttach", "true"))) return;
        if (ModuleFinder.ofSystem().find("jdk.attach").isEmpty()) {
            System.out.println("[Stannum Startup] Java agent unavailable: jdk.attach is absent");
            return;
        }

        String request = Long.toUnsignedString(System.nanoTime());
        if (System.getProperties().putIfAbsent(StartupWork.ATTACH_REQUEST, request) != null) return;
        StartupWork.milestone("agent-attach-request");
        Thread helper = new Thread(() -> run(instance, request), "Stannum startup attach");
        helper.setDaemon(true);
        helper.start();
    }

    private static void run(Path instance, String request) {
        Process helper = null;
        try {
            Path agent = EmbeddedJar.publish(instance, "startup-agent");
            Path bin = Path.of(System.getProperty("java.home"), "bin");
            Path java = bin.resolve("java");
            if (File.separatorChar == '\\') {
                Path windowless = bin.resolve("javaw.exe");
                java = Files.isRegularFile(windowless) ? windowless : bin.resolve("java.exe");
            }
            helper = new ProcessBuilder(java.toString(), "--add-modules", "jdk.attach",
                    "-cp", agent.toString(), "io.github.stannummc.stannum.startup.AttachParent", instance.toString(), request)
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.INHERIT)
                    .start();
            StartupWork.milestone("agent-helper-started");
            if (!helper.waitFor(20, TimeUnit.SECONDS)) {
                System.out.println("[Stannum Startup] Java agent attach timed out");
            }
        } catch (IOException | SecurityException failure) {
            System.out.println("[Stannum Startup] Java agent unavailable: " + failure.getMessage());
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
        } finally {
            if (helper != null && helper.isAlive()) helper.destroyForcibly();
            System.getProperties().remove(StartupWork.ATTACH_REQUEST, request);
        }
    }
}
