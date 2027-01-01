package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.spongepowered.asm.service.MixinService;
import org.spongepowered.asm.service.ServiceNotAvailableError;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Non-loading ASM bytecode and mod metadata inspector used by {@link StannumMixinEngine}
 * before Mixin applies any class. Reads raw class structure without initializing target mod classes.
 */
public final class BytecodeProbe {
    private static final Pattern MOD_ID_PATTERN = Pattern.compile(
            "\\[\\[mods]][\\s\\S]*?\\bmodId\\s*=\\s*(?:\"([^\"]+)\"|'([^']+)')");
    private static final Pattern VERSION_PATTERN = Pattern.compile(
            "\\bversion\\s*=\\s*(?:\"([^\"]+)\"|'([^']+)')");

    @FunctionalInterface
    public interface Source {
        ClassNode load(String dotClassName) throws Exception;
    }

    @FunctionalInterface
    public interface ModLookup {
        ModDetector.ModMetadata find(String modId);
    }

    private final Source source;
    private final ModLookup modLookup;
    private final Map<String, ClassLookup> cache = new ConcurrentHashMap<>(160);
    private final ThreadLocal<String> diagnostic = new ThreadLocal<>();
    private final AtomicInteger indexedBodies = new AtomicInteger();

    public record Stats(int classReads, int indexedMethodBodies) {}

    public Stats stats() {
        return new Stats(cache.size(), indexedBodies.get());
    }

    void discardClassIndexes() {
        // Keep negative lookups, including unreadable classes. Late patches can reload
        // individual classes from the same source without retaining the whole scan.
        cache.values().removeIf(lookup -> lookup.index != null);
    }

    void clearDiagnostic() {
        diagnostic.remove();
    }

    String lastDiagnostic() {
        return diagnostic.get();
    }

    private boolean checked(boolean matched, String detail) {
        if (!matched && diagnostic.get() == null) {
            diagnostic.set(detail);
        }
        return matched;
    }

    public BytecodeProbe(Source source) {
        this(source, null);
    }

    public BytecodeProbe(Source source, ModLookup modLookup) {
        this.source = source;
        this.modLookup = modLookup;
    }

    public static BytecodeProbe runtime() {
        return new BytecodeProbe(
                withRawResourceFallback(name -> {
                    var provider = MixinService.getService().getBytecodeProvider();
                    if (provider == null) {
                        throw new UnsupportedOperationException("Mixin bytecode provider unavailable");
                    }
                    return provider.getClassNode(name, false);
                }, name -> loadFromClassLoader(BytecodeProbe.class.getClassLoader(), name)),
                ModDetector::queryForgeLoadingModList);
    }

    public static BytecodeProbe fromClassLoader(ClassLoader loader) {
        Function<String, ModDetector.ModMetadata> tomlIndex = buildClassLoaderModsIndex(loader);
        return new BytecodeProbe(
                name -> loadFromClassLoader(loader, name),
                tomlIndex::apply);
    }

    public ModDetector.ModMetadata findMod(String modId) {
        if (modLookup == null || modId == null || modId.isEmpty()) {
            return null;
        }
        return modLookup.find(modId);
    }

    private static Function<String, ModDetector.ModMetadata> buildClassLoaderModsIndex(ClassLoader loader) {
        if (loader == null) {
            return id -> null;
        }
        final class Holder {
            private volatile Map<String, ModDetector.ModMetadata> parsed;

            Map<String, ModDetector.ModMetadata> get() {
                Map<String, ModDetector.ModMetadata> local = parsed;
                if (local != null) {
                    return local;
                }
                Map<String, ModDetector.ModMetadata> map = new LinkedHashMap<>();
                try {
                    Enumeration<URL> urls = loader.getResources("META-INF/mods.toml");
                    while (urls.hasMoreElements()) {
                        URL url = urls.nextElement();
                        try (InputStream in = url.openStream()) {
                            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                            parseModsTomlInto(text, map);
                        } catch (Throwable ignored) {
                        }
                    }
                } catch (Throwable ignored) {
                }
                parsed = map;
                return map;
            }
        }
        Holder holder = new Holder();
        return id -> holder.get().get(id);
    }

    private static void parseModsTomlInto(String toml, Map<String, ModDetector.ModMetadata> out) {
        if (toml == null || toml.isEmpty()) {
            return;
        }
        String[] blocks = toml.split("(?=\\[\\[mods]])");
        for (String block : blocks) {
            if (!block.startsWith("[[mods]]")) {
                continue;
            }
            int depIdx = block.indexOf("[[dependencies");
            String modSection = depIdx >= 0 ? block.substring(0, depIdx) : block;
            Matcher idMatcher = MOD_ID_PATTERN.matcher(modSection);
            if (!idMatcher.find()) {
                continue;
            }
            String modId = firstMatchedGroup(idMatcher);
            if (modId == null || modId.isEmpty()) {
                continue;
            }
            Matcher verMatcher = VERSION_PATTERN.matcher(modSection);
            String version = verMatcher.find() ? firstMatchedGroup(verMatcher) : "unknown";
            if (version == null || version.isEmpty()) {
                version = "unknown";
            }
            out.putIfAbsent(modId, new ModDetector.ModMetadata(modId, version, ModDetector.Source.MODS_TOML));
        }
        parseInlineModsTables(toml, out);
    }

    private static String firstMatchedGroup(Matcher matcher) {
        String value = matcher.group(1);
        if (value == null) {
            value = matcher.group(2);
        }
        return value == null ? null : value.trim();
    }

    /**
     * Parses Modrinth {@code lowcodefml} inline TOML arrays such as
     * {@code mods = [ { modId = 'mr_mine_treasure', version = '1.3.2', ... } ]},
     * skipping comments and quoted/triple-quoted strings cleanly.
     */
    private static void parseInlineModsTables(String toml, Map<String, ModDetector.ModMetadata> out) {
        int len = toml.length();
        boolean lineStart = true;
        int i = 0;
        while (i < len) {
            char c = toml.charAt(i);
            if (c == '\r' || c == '\n') {
                lineStart = true;
                i++;
                continue;
            }
            if (c == '#') {
                i = skipToLineEnd(toml, i);
                continue;
            }
            if (c == '"' || c == '\'') {
                lineStart = false;
                i = skipTomlString(toml, i);
                continue;
            }
            if (lineStart && (c == ' ' || c == '\t')) {
                i++;
                continue;
            }
            if (lineStart && toml.startsWith("mods", i)) {
                int p = i + 4;
                if (p < len && !isTomlKeyChar(toml.charAt(p))) {
                    while (p < len && (toml.charAt(p) == ' ' || toml.charAt(p) == '\t')) {
                        p++;
                    }
                    if (p < len && toml.charAt(p) == '=') {
                        p++;
                        while (p < len && (toml.charAt(p) == ' ' || toml.charAt(p) == '\t')) {
                            p++;
                        }
                        if (p < len && toml.charAt(p) == '[') {
                            i = parseInlineModsArray(toml, p + 1, out);
                            lineStart = false;
                            continue;
                        }
                    }
                }
            }
            lineStart = false;
            i++;
        }
    }

    private static int parseInlineModsArray(String toml, int start, Map<String, ModDetector.ModMetadata> out) {
        int len = toml.length();
        int bracketDepth = 1;
        int braceDepth = 0;
        int tableStart = -1;
        int i = start;
        while (i < len && bracketDepth > 0) {
            char c = toml.charAt(i);
            if (c == '#') {
                i = skipToLineEnd(toml, i);
                continue;
            }
            if (c == '"' || c == '\'') {
                i = skipTomlString(toml, i);
                continue;
            }
            if (c == '[') {
                bracketDepth++;
            } else if (c == ']') {
                bracketDepth--;
            } else if (c == '{') {
                if (bracketDepth == 1 && braceDepth == 0) {
                    tableStart = i + 1;
                }
                braceDepth++;
            } else if (c == '}') {
                if (braceDepth > 0) {
                    braceDepth--;
                    if (bracketDepth == 1 && braceDepth == 0 && tableStart >= 0) {
                        parseInlineModTable(toml, tableStart, i, out);
                        tableStart = -1;
                    }
                }
            }
            i++;
        }
        return i;
    }

    private static void parseInlineModTable(String toml, int start, int end,
                                            Map<String, ModDetector.ModMetadata> out) {
        String modId = null;
        String version = null;
        int braceDepth = 0;
        int bracketDepth = 0;
        int entryStart = start;
        for (int i = start; i <= end; i++) {
            boolean atEnd = i == end;
            char c = atEnd ? ',' : toml.charAt(i);
            if (!atEnd) {
                if (c == '#') {
                    i = Math.min(end, skipToLineEnd(toml, i)) - 1;
                    continue;
                }
                if (c == '"' || c == '\'') {
                    i = Math.min(end, skipTomlString(toml, i)) - 1;
                    continue;
                }
                if (c == '{') {
                    braceDepth++;
                    continue;
                }
                if (c == '}') {
                    if (braceDepth > 0) {
                        braceDepth--;
                    }
                    continue;
                }
                if (c == '[') {
                    bracketDepth++;
                    continue;
                }
                if (c == ']') {
                    if (bracketDepth > 0) {
                        bracketDepth--;
                    }
                    continue;
                }
            }
            if (c == ',' && braceDepth == 0 && bracketDepth == 0) {
                int eq = findTopLevelEquals(toml, entryStart, i);
                if (eq > entryStart) {
                    String key = toml.substring(entryStart, eq).trim();
                    if ("modId".equals(key) && modId == null) {
                        modId = unquoteTomlScalar(toml.substring(eq + 1, i).trim());
                    } else if ("version".equals(key) && version == null) {
                        version = unquoteTomlScalar(toml.substring(eq + 1, i).trim());
                    }
                }
                entryStart = i + 1;
            }
        }
        if (modId != null && !modId.isEmpty()) {
            String resolvedVersion = (version == null || version.isEmpty()) ? "unknown" : version;
            out.putIfAbsent(modId, new ModDetector.ModMetadata(modId, resolvedVersion, ModDetector.Source.MODS_TOML));
        }
    }

    private static int findTopLevelEquals(String text, int start, int end) {
        for (int i = start; i < end; i++) {
            char c = text.charAt(i);
            if (c == '"' || c == '\'') {
                i = Math.min(end, skipTomlString(text, i)) - 1;
            } else if (c == '=') {
                return i;
            }
        }
        return -1;
    }

    private static String unquoteTomlScalar(String raw) {
        if (raw.length() < 2) {
            return null;
        }
        char first = raw.charAt(0);
        if (first != '\'' && first != '"') {
            return null;
        }
        int end = skipTomlString(raw, 0);
        if (end < 2 || raw.charAt(end - 1) != first) {
            return null;
        }
        for (int i = end; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '#') {
                break;
            }
            if (!Character.isWhitespace(c)) {
                return null;
            }
        }
        String inner = raw.substring(1, end - 1).trim();
        return inner.isEmpty() ? null : inner;
    }

    private static int skipToLineEnd(String text, int start) {
        int len = text.length();
        int i = start;
        while (i < len && text.charAt(i) != '\n' && text.charAt(i) != '\r') {
            i++;
        }
        return i;
    }

    private static int skipTomlString(String text, int start) {
        int len = text.length();
        char quote = text.charAt(start);
        boolean triple = start + 2 < len && text.charAt(start + 1) == quote && text.charAt(start + 2) == quote;
        if (triple) {
            int i = start + 3;
            while (i < len) {
                char c = text.charAt(i);
                if (quote == '"' && c == '\\' && i + 1 < len) {
                    i += 2;
                    continue;
                }
                if (c == quote && i + 2 < len && text.charAt(i + 1) == quote && text.charAt(i + 2) == quote) {
                    return i + 3;
                }
                i++;
            }
            return len;
        }
        int i = start + 1;
        while (i < len) {
            char c = text.charAt(i);
            if (quote == '"' && c == '\\' && i + 1 < len) {
                i += 2;
                continue;
            }
            if (c == quote) {
                return i + 1;
            }
            if (c == '\n' || c == '\r') {
                return i;
            }
            i++;
        }
        return len;
    }

    private static boolean isTomlKeyChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9') || c == '_' || c == '-';
    }

    static Source withRawResourceFallback(Source provider, Source resources) {
        return new Source() {
            private volatile boolean resourcesOnly;

            @Override
            public ClassNode load(String name) throws Exception {
                if (!resourcesOnly) {
                    try {
                        return provider.load(name);
                    } catch (ServiceNotAvailableError | UnsupportedOperationException unsupported) {
                        resourcesOnly = true;
                    } catch (IllegalArgumentException error) {
                        // Mixin 0.8.5's ModLauncher service rejects runTransformers=false.
                        if (!"ModLauncher service does not currently support retrieval of untransformed bytecode"
                                .equals(error.getMessage())) {
                            throw error;
                        }
                        resourcesOnly = true;
                    }
                }
                return resources.load(name);
            }
        };
    }

    private static ClassNode loadFromClassLoader(ClassLoader loader, String dotClassName) throws IOException {
        if (loader == null) {
            return null;
        }
        String resource = dotClassName.replace('.', '/') + ".class";
        try (InputStream stream = loader.getResourceAsStream(resource)) {
            if (stream == null) {
                return null;
            }
            return new ClassHeader(new ClassReader(stream));
        }
    }

    // Raw resource lookups frequently need only a field or method signature. Do not
    // materialize instructions for these classes. A body query upgrades the same
    // cached bytes once, without a second classloader lookup.
    private static final class ClassHeader extends ClassNode {
        final ClassReader reader;

        ClassHeader(ClassReader reader) {
            super(Opcodes.ASM9);
            this.reader = reader;
        }

        ClassNode read(boolean code) {
            ClassNode result = code ? new ClassNode() : this;
            reader.accept(result, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES | (code ? 0 : ClassReader.SKIP_CODE));
            return result;
        }
    }

    public ClassNode findClass(String className) {
        ClassIndex index = classIndex(className);
        return index == null ? null : index.node;
    }

    private ClassIndex classIndex(String className) {
        return classIndex(className, true);
    }

    private ClassIndex classIndex(String className, boolean code) {
        if (className == null || className.isEmpty()) {
            return null;
        }
        String normalized = className.replace('/', '.');
        ClassLookup lookup = cache.get(normalized);
        if (lookup == null || (code && lookup.headerOnly())) {
            lookup = cache.compute(normalized, (key, previous) -> {
                if (previous != null && (!code || !previous.headerOnly())) return previous;
                try {
                    ClassNode node = previous == null ? source.load(key) : previous.index.node;
                    if (node instanceof ClassHeader header) node = header.read(code);
                    if (node != null) return new ClassLookup(new ClassIndex(node), null);
                } catch (ClassNotFoundException missing) {
                    return new ClassLookup(null, "class missing: " + key);
                } catch (Exception | LinkageError unreadable) {
                    OptimizationWarnings.fallback("bytecodeProbe", key, unreadable);
                    return new ClassLookup(null, "class unreadable: " + key + " (" + unreadable + ")");
                }
                return new ClassLookup(null, "class missing: " + key);
            });
        }
        checked(lookup.index != null, lookup.failure);
        return lookup.index;
    }

    public boolean hasClass(String className) {
        return classIndex(className, false) != null;
    }

    public boolean hasAnyClass(Collection<String> classNames) {
        if (classNames == null) {
            return false;
        }
        for (String name : classNames) {
            if (hasClass(name)) {
                return true;
            }
        }
        return false;
    }

    public boolean hasField(String className, String fieldName, String fieldDesc) {
        ClassIndex index = classIndex(className, false);
        return index != null && (index.hasField(fieldName, fieldDesc) || checked(false,
                "field missing: " + className + "." + fieldName + " " + fieldDesc));
    }

    public boolean hasMethod(String className, String methodName, String methodDesc) {
        ClassIndex index = classIndex(className, false);
        return (index != null && !index.methods(methodName, methodDesc).isEmpty()) || checked(false,
                "method missing: " + className + "." + methodName + methodDesc);
    }

    public boolean hasAnyMethod(String className, String methodName, String... methodDescs) {
        for (String desc : methodDescs) {
            if (hasMethod(className, methodName, desc)) {
                return true;
            }
        }
        return false;
    }

    public boolean methodCalls(String className, String methodName, String methodDesc,
                               String ownerInternal, String callName, String callDesc) {
        return memberCount(className, methodName, methodDesc, true, -1, ownerInternal, callName, callDesc, false);
    }

    public boolean methodCallsOnce(String className, String methodName, String methodDesc,
                                   String ownerInternal, String callName, String callDesc) {
        return methodCallsOnce(className, methodName, methodDesc, -1, ownerInternal, callName, callDesc);
    }

    public boolean methodCallsOnce(String className, String methodName, String methodDesc,
                                   int opcode, String ownerInternal, String callName, String callDesc) {
        return memberCount(className, methodName, methodDesc, true, opcode, ownerInternal, callName, callDesc, true);
    }

    public boolean methodWritesFieldOnce(String className, String methodName, String methodDesc,
                                         String fieldOwner, String fieldName, String fieldDesc) {
        return memberCount(className, methodName, methodDesc, false, Opcodes.PUTFIELD,
                fieldOwner, fieldName, fieldDesc, true);
    }

    public boolean methodReadsStaticField(String className, String methodName, String methodDesc,
                                          String fieldOwner, String fieldName, String fieldDesc) {
        return memberCount(className, methodName, methodDesc, false, Opcodes.GETSTATIC,
                fieldOwner, fieldName, fieldDesc, false);
    }

    public boolean methodHasInstanceOf(String className, String methodName, String methodDesc,
                                       String typeInternal) {
        return methodHasTypeInstruction(className, methodName, methodDesc, Opcodes.INSTANCEOF, typeInternal);
    }

    public boolean methodOnlyHasInstanceOfs(String className, String methodName, String methodDesc,
                                            Collection<String> allowedTypes) {
        List<MethodIndex> methods = methods(className, methodName, methodDesc);
        if (methods.isEmpty() || allowedTypes == null) {
            return false;
        }
        Set<String> allowed = new HashSet<>(allowedTypes.size());
        for (String type : allowedTypes) {
            allowed.add(type.replace('.', '/'));
        }
        for (MethodIndex method : methods) {
            if (method.node.instructions == null) {
                return false;
            }
            for (AbstractInsnNode insn : method.code().code()) {
                if (insn.getOpcode() == Opcodes.INSTANCEOF && insn instanceof TypeInsnNode typeInsn
                        && !allowed.contains(typeInsn.desc)) {
                    return checked(false, "unexpected type in " + className + "." + methodName + ": " + typeInsn.desc);
                }
            }
        }
        return true;
    }

    private List<MethodIndex> methods(String owner, String name, String desc) {
        ClassIndex index = classIndex(owner);
        return index == null ? List.of() : index.methods(name, desc);
    }

    private boolean memberCount(String className, String methodName, String desc, boolean invocation, int opcode,
                                String owner, String name, String memberDesc, boolean once) {
        var query = new MemberInstruction(invocation, opcode, owner.replace('.', '/'), name, memberDesc);
        int count = 0;
        for (MethodIndex method : methods(className, methodName, desc)) {
            count += method.count(query);
        }
        if (once ? count == 1 : count > 0) {
            return true;
        }
        return checked(false, "instruction count " + count + (once ? " (expected one)" : " (expected at least one)")
                + " in " + className + "." + methodName + desc + " for " + owner + "." + name + " " + memberDesc
                + (opcode < 0 ? "" : " opcode " + opcode));
    }

    public boolean methodAllocates(String className, String methodName, String methodDesc, String typeInternal) {
        return methodHasTypeInstruction(className, methodName, methodDesc, Opcodes.NEW, typeInternal);
    }

    public boolean methodHasIntConstant(String className, String methodName, String methodDesc, int expected) {
        return methodContains(className, methodName, methodDesc,
                instruction -> BytecodeInstructions.isInt(instruction, expected), "integer constant " + expected);
    }

    private boolean methodHasTypeInstruction(String className, String name, String desc, int opcode, String type) {
        String internal = type.replace('.', '/');
        return methodContains(className, name, desc,
                node -> node.getOpcode() == opcode && node instanceof TypeInsnNode insn && internal.equals(insn.desc),
                "type instruction " + type + " opcode " + opcode);
    }

    private boolean methodContains(String owner, String name, String desc, Predicate<AbstractInsnNode> predicate,
                                   String detail) {
        for (MethodIndex method : methods(owner, name, desc)) {
            for (AbstractInsnNode instruction : method.code().code()) {
                if (predicate.test(instruction)) {
                    return true;
                }
            }
        }
        return checked(false, "missing " + detail + " in " + owner + "." + name + desc);
    }

    public boolean methodHasAccess(String owner, String name, String desc, int required, int prohibited) {
        for (MethodIndex method : methods(owner, name, desc)) {
            if ((method.node.access & required) == required && (method.node.access & prohibited) == 0) {
                return true;
            }
        }
        return checked(false, "method access mismatch: " + owner + "." + name + desc);
    }

    /** Allows a structural fallback only when the named signature itself is missing. */
    public MethodNode resolveMethod(String owner, String name, String desc, Predicate<MethodNode> structure) {
        ClassIndex index = classIndex(owner);
        if (index == null) {
            return null;
        }
        List<MethodIndex> exact = index.methods(name, desc);
        if (!exact.isEmpty()) {
            if (exact.size() == 1 && structure.test(exact.get(0).node)) {
                return exact.get(0).node;
            }
            checked(false, "named method structure changed: " + owner + "." + name + desc);
            return null;
        }
        MethodNode candidate = null;
        List<MethodNode> candidates = index.node.methods != null ? index.node.methods : List.of();
        for (MethodNode method : candidates) {
            if (!desc.equals(method.desc) || method.name.startsWith("<") || !structure.test(method)) {
                continue;
            }
            if (candidate != null) {
                checked(false, "ambiguous structure in " + owner + desc + " (" + candidate.name + ", " + method.name + ")");
                return null;
            }
            candidate = method;
        }
        if (candidate == null) {
            checked(false, "no compatible structure for " + owner + "." + name + desc);
        }
        return candidate;
    }

    private record ClassLookup(ClassIndex index, String failure) {
        boolean headerOnly() {
            return index != null && index.node instanceof ClassHeader;
        }
    }

    private final class ClassIndex {
        final ClassNode node;
        private Map<String, Set<String>> fields;
        private Map<String, List<MethodIndex>> methods;

        ClassIndex(ClassNode node) {
            this.node = node;
        }

        synchronized boolean hasField(String name, String desc) {
            if (fields == null) {
                fields = new HashMap<>(4);
            }
            Set<String> descriptors = fields.computeIfAbsent(name, this::fieldDescriptors);
            return desc == null ? !descriptors.isEmpty() : descriptors.contains(desc);
        }

        synchronized List<MethodIndex> methods(String name, String desc) {
            if (methods == null) {
                methods = new HashMap<>(4);
            }
            List<MethodIndex> overloads = methods.computeIfAbsent(name, this::methodOverloads);
            if (desc == null || overloads.isEmpty()) {
                return overloads;
            }
            if (overloads.size() == 1) {
                return desc.equals(overloads.get(0).node.desc) ? overloads : List.of();
            }
            return overloads.stream().filter(method -> desc.equals(method.node.desc)).toList();
        }

        private Set<String> fieldDescriptors(String name) {
            Set<String> matches = new HashSet<>();
            if (node.fields != null) {
                for (FieldNode field : node.fields) {
                    if (name.equals(field.name)) {
                        matches.add(field.desc);
                    }
                }
            }
            return matches;
        }

        private List<MethodIndex> methodOverloads(String name) {
            List<MethodIndex> matches = new ArrayList<>(1);
            if (node.methods != null) {
                for (MethodNode method : node.methods) {
                    if (name.equals(method.name)) {
                        matches.add(new MethodIndex(method));
                    }
                }
            }
            return matches;
        }
    }

    private final class MethodIndex {
        final MethodNode node;
        private BytecodeInstructions code;
        private Map<MemberInstruction, Integer> references;

        MethodIndex(MethodNode node) {
            this.node = node;
        }

        synchronized BytecodeInstructions code() {
            if (code == null) {
                code = node.instructions == null ? BytecodeInstructions.of(new InsnList())
                        : BytecodeInstructions.of(node);
                indexedBodies.incrementAndGet();
            }
            return code;
        }

        synchronized int count(MemberInstruction query) {
            if (references == null) {
                references = new HashMap<>();
                for (AbstractInsnNode instruction : code().code()) {
                    if (instruction instanceof MethodInsnNode call) {
                        addReference(true, call.getOpcode(), call.owner, call.name, call.desc);
                    } else if (instruction instanceof FieldInsnNode field) {
                        addReference(false, field.getOpcode(), field.owner, field.name, field.desc);
                    }
                }
            }
            if (query.opcode >= 0 && query.desc != null) {
                return references.getOrDefault(query, 0);
            }
            int result = 0;
            for (var ref : references.entrySet()) {
                if (query.matches(ref.getKey())) {
                    result += ref.getValue();
                }
            }
            return result;
        }

        private void addReference(boolean invocation, int opcode, String owner, String name, String desc) {
            references.merge(new MemberInstruction(invocation, opcode, owner, name, desc), 1, Integer::sum);
        }
    }

    private record MemberInstruction(boolean invocation, int opcode, String owner, String name, String desc) {
        boolean matches(MemberInstruction other) {
            return invocation == other.invocation && (opcode < 0 || opcode == other.opcode)
                    && owner.equals(other.owner) && name.equals(other.name) && (desc == null || desc.equals(other.desc));
        }
    }
}
