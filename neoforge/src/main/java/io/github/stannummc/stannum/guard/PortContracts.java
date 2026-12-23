package io.github.stannummc.stannum.guard;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.util.*;

/** Each opt-in is independent. Audit the complete selected method bodies on new NeoForge versions before changing a digest. */
public final class PortContracts {
    private PortContracts() {}

    public record Contract(String type, String methods, String keys) {}

    static final Map<String, Contract> TABLE = Map.ofEntries(
            row("BeehiveEmptyTrunk", "world.level.levelgen.feature.treedecorators.BeehiveDecorator", "place", "beehiveEmptyTrunkGuard"),
            row("BiomeCornerLookup", "world.level.biome.BiomeManager", "getBiome,getFiddledDistance,getFiddle", "module.vanilla_worldgen,biomeCornerCache"),
            row("CubicSampler", "util.CubicSampler", "gaussianSampleVec3", "module.vanilla_worldgen,fastCubicSampler"),
            row("FilePackResources", "server.packs.FilePackResources", "listResources,addPrefix,close", "module.vanilla_client_core,zipNamespaceIndex"),
            row("FireTickRule", "world.level.GameRules", "getBoolean,getRule", "fireTickRuleLookup"),
            row("RegionStructureScan", "world.level.chunk.storage.RegionFileStorage", "scanChunk,getRegionFile", "regionStructureScan"),
            row("ResourceReaderBuffer", "server.packs.resources.Resource", "openAsReader", "compactResourceReader"),
            row("SurfaceRuleSequence", "world.level.levelgen.SurfaceRules$SequenceRule", "tryApply", "module.vanilla_worldgen"),
            row("TreeFeatureFast", "world.level.levelgen.feature.TreeFeature", "updateLeaves", "module.vanilla_worldgen,fastTreeFeature"),
            row("UniformPalettePacking", "world.level.chunk.PalettedContainer", "pack,swapPalette", "module.vanilla_worldgen"));

    private static Map.Entry<String, Contract> row(String name, String type, String methods, String keys) {
        return Map.entry(name + "Mixin", new Contract("net.minecraft." + type, methods, keys));
    }

    static boolean enabled(Contract contract) {
        for (String key : ("mod.minecraft,module.minecraft," + contract.keys()).split(",")) {
            if (!Boolean.parseBoolean(System.getProperty("stannum." + key, "true"))) return false;
        }
        return true;
    }

    public static String fingerprint(Contract contract, ClassNode input) {
        if (input == null || !input.name.equals(contract.type().replace('.', '/'))) return "";
        // Ignore compiler line tables, local names and stack frames. Include the fields used by @Shadow.
        var writer = new ClassWriter(0);
        input.accept(writer);
        var node = new ClassNode();
        new ClassReader(writer.toByteArray()).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        var text = new StringWriter();
        var out = new PrintWriter(text);
        node.fields.stream().map(f -> f.name + " " + f.desc + " " + f.access).sorted().forEach(out::println);
        for (String name : contract.methods().split(",")) {
            var methods = node.methods.stream().filter(m -> m.name.equals(name))
                    .sorted(Comparator.comparing(m -> m.desc)).toList();
            if (methods.isEmpty()) return "";
            for (var method : methods) {
                out.println(method.name + " " + method.desc + " " + method.access);
                var trace = new Textifier();
                method.accept(new TraceMethodVisitor(trace));
                trace.print(out);
            }
        }
        out.flush();
        return digest(text.toString().replace("\r\n", "\n").getBytes(StandardCharsets.UTF_8));
    }

    static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    public static Properties expected() {
        var properties = new Properties();
        try (var in = PortContracts.class.getResourceAsStream("/stannum-neoforge.properties")) {
            if (in != null) properties.load(in);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return properties;
    }
}
