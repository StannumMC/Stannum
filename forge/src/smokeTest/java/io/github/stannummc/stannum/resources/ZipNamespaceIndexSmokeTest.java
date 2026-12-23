package io.github.stannummc.stannum.resources;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class ZipNamespaceIndexSmokeTest {
    public static void main(String[] args) throws Exception {
        try (var archive = new ZipFile(args[0])) {
            var index = new ZipNamespaceIndex(archive);
            Set<String> prefixes = new LinkedHashSet<>();
            for (ZipEntry entry : Collections.list(archive.entries())) {
                String[] parts = entry.getName().split("/", 3);
                if (parts.length == 3 && parts[0].equals("assets")) {
                    prefixes.add(parts[1]);
                }
            }
            for (String namespace : prefixes) {
                String prefix = "assets/" + namespace + "/";
                List<String> expected = new ArrayList<>();
                var original = archive.entries();
                while (original.hasMoreElements()) {
                    ZipEntry entry = original.nextElement();
                    if (!entry.isDirectory() && entry.getName().startsWith(prefix)) {
                        expected.add(entry.getName());
                    }
                }
                var actual = Collections.list(index.entries("assets", namespace)).stream()
                        .map(ZipEntry::getName).toList();
                if (!expected.equals(actual)) {
                    throw new AssertionError("Resource membership or source order changed for " + namespace);
                }
            }
            if (index.entries("assets", "unregistered_bench_namespace").hasMoreElements()) {
                throw new AssertionError("Unexpected resources for a missing namespace");
            }
            System.out.println("PASS: identical resources and order for " + prefixes.size() + " namespaces.");
        }
    }
}
