package io.github.stannummc.stannum.resources;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class ZipNamespaceIndex {
    private final ZipFile archive;
    private final Map<String, List<ZipEntry>> namespaces = new HashMap<>();

    public ZipNamespaceIndex(ZipFile archive) {
        this.archive = archive;
        var entries = archive.entries();
        while (entries.hasMoreElements()) {
            var entry = entries.nextElement();
            if (entry.isDirectory()) {
                continue;
            }
            String name = entry.getName();
            int typeEnd = name.indexOf('/');
            int namespaceEnd = name.indexOf('/', typeEnd + 1);
            if (typeEnd > 0 && namespaceEnd > typeEnd) {
                String key = name.substring(0, namespaceEnd);
                namespaces.computeIfAbsent(key, ignored -> new ArrayList<>()).add(entry);
            }
        }
    }

    public boolean matches(ZipFile file) {
        return archive == file;
    }

    public Enumeration<? extends ZipEntry> entries(String directory, String namespace) {
        var entries = namespaces.get(directory + "/" + namespace);
        return entries == null ? Collections.emptyEnumeration() : Collections.enumeration(entries);
    }
}
