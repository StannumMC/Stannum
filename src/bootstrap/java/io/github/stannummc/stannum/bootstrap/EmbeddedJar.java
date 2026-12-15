package io.github.stannummc.stannum.bootstrap;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

final class EmbeddedJar {
    private EmbeddedJar() {}

    static Path publish(Path instance, String name) throws IOException {
        try (var resource = EmbeddedJar.class.getResourceAsStream("/META-INF/stannum/" + name + ".jar")) {
            if (resource == null) throw new IOException("Stannum embedded " + name + " JAR is missing");
            byte[] payload = resource.readAllBytes();
            byte[] checksum = digest(payload);
            Path published = instance.resolve("cache/stannum").resolve(name)
                    .resolve(HexFormat.of().formatHex(checksum) + ".jar");
            if (Files.isRegularFile(published) && Files.size(published) == payload.length
                    && MessageDigest.isEqual(checksum, digest(Files.readAllBytes(published)))) {
                return published;
            }

            Files.createDirectories(published.getParent());
            Path staging = Files.createTempFile(published.getParent(), "jar-", ".part");
            try {
                Files.write(staging, payload);
                try {
                    Files.move(staging, published, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(staging, published, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(staging);
            }
            return published;
        }
    }

    private static byte[] digest(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException(missing);
        }
    }
}
