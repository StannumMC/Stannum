package io.github.stannummc.stannum.startup;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Checks the original library resource, whose constant pool is stable across retransformation. */
final class VerifiedClass {
    private VerifiedClass() {}

    static boolean matches(Module module, String className, String expected) throws IOException, NoSuchAlgorithmException {
        return expected.equals(hash(module, className));
    }

    static String hash(Module module, String className) throws IOException, NoSuchAlgorithmException {
        try (var stream = module.getResourceAsStream(className + ".class")) {
            if (stream == null) return "";
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(stream.readAllBytes());
            return HexFormat.of().formatHex(hash);
        }
    }
}
