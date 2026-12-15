package io.github.stannummc.stannum.startup.shared;

import jdk.jfr.Event;
import jdk.jfr.Name;
import jdk.jfr.StackTrace;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;

public final class StartupWork {
    public static final String AGENT_ACTIVE = "stannum.startup.agentActive";
    public static final String ATTACH_REQUEST = "stannum.startup.attachRequest";
    private static final String READ_AHEAD_STARTED = "stannum.startup.readAheadStarted";
    private static final int ZIP_TAIL_BYTES = 16 * 1024;

    private StartupWork() {}

    public static void milestone(String phase) {
        Milestone milestone = new Milestone();
        if (milestone.isEnabled()) {
            milestone.phase = phase;
            milestone.millis = ManagementFactory.getRuntimeMXBean().getUptime();
            milestone.commit();
        }
    }

    public static void startReadAhead(Path instance) {
        if (Boolean.getBoolean("stannum.startupAgent.measureOnly")) return;
        if (System.getProperties().putIfAbsent(READ_AHEAD_STARTED, "true") != null) return;
        Path mods = instance.resolve("mods");
        Thread prefetch = new Thread(() -> warmJarTails(mods), "Stannum startup I/O");
        prefetch.setDaemon(true);
        prefetch.start();
    }

    private static void warmJarTails(Path mods) {
        JarReadAhead event = new JarReadAhead();
        event.begin();
        ByteBuffer buffer = ByteBuffer.allocate(ZIP_TAIL_BYTES);
        try (var entries = Files.list(mods)) {
            for (Path jar : entries.filter(path -> path.getFileName().toString().endsWith(".jar"))
                    .sorted(Comparator.comparing(Path::getFileName)).toList()) {
                try (FileChannel channel = FileChannel.open(jar, StandardOpenOption.READ)) {
                    long size = channel.size();
                    buffer.clear();
                    channel.position(Math.max(0L, size - ZIP_TAIL_BYTES));
                    while (buffer.hasRemaining()) {
                        int read = channel.read(buffer);
                        if (read <= 0) break;
                        event.bytes += read;
                    }
                    event.jars++;
                } catch (IOException ignored) {
                    // Forge owns discovery and reports unreadable archives through its standard path.
                }
            }
        } catch (IOException ignored) {
            // A first launch may not have a mods directory.
        } finally {
            event.commit();
        }
    }

    @Name("stannum.StartupMilestone")
    @StackTrace(false)
    static final class Milestone extends Event {
        String phase;
        long millis;
    }

    @Name("stannum.StartupJarReadAhead")
    @StackTrace(false)
    static final class JarReadAhead extends Event {
        int jars;
        long bytes;
    }
}
