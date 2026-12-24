package io.github.stannummc.stannum.bootstrap;

import cpw.mods.modlauncher.serviceapi.ILaunchPluginService;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import java.lang.constant.MethodTypeDesc;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import static org.objectweb.asm.Opcodes.ACC_ABSTRACT;
import static org.objectweb.asm.Opcodes.ACC_NATIVE;
import static org.objectweb.asm.Opcodes.ACC_STATIC;

/** Opt-in only. Pin the body seen at Stannum postApply until the end of ModLauncher AFTER dispatch. */
final class MethodProtection implements ILaunchPluginService {
    static final String NAME = "stannum_protected_methods";

    private final Map<String, Set<String>> targets = new HashMap<>();
    private final Map<ClassNode, List<MethodNode>> snapshots = Collections.synchronizedMap(new WeakHashMap<>());

    static MethodProtection configured() {
        // Comma-separated runtime names, e.g. example.Renderer#draw(I)V. No wildcard matching.
        String config = System.getProperty("stannum.protectedMethods", "");
        if (config.isBlank()) return null;
        var guard = new MethodProtection();
        for (String entry : config.split(",")) {
            String key = entry.strip();
            int hash = key.indexOf('#');
            int args = key.indexOf('(');
            if (hash > 0 && args > hash + 1 && !key.contains("*") && key.charAt(hash + 1) != '<') {
                try {
                    MethodTypeDesc.ofDescriptor(key.substring(args));
                    String owner = key.substring(0, hash).replace('.', '/');
                    guard.targets.computeIfAbsent(owner, unused -> new HashSet<>()).add(key.substring(hash + 1));
                    continue;
                } catch (IllegalArgumentException invalid) {
                    // Ignore just this entry.
                }
            }
            System.out.println("[Stannum Startup] Invalid protected method: " + key);
        }
        return guard.targets.isEmpty() ? null : guard;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public EnumSet<Phase> handlesClass(Type type, boolean empty) {
        return !empty && targets.containsKey(type.getInternalName())
                ? EnumSet.of(Phase.AFTER) : EnumSet.noneOf(Phase.class);
    }

    // The service and game modules share ASM and the JDK, but not their own classes.
    @Override
    @SuppressWarnings("unchecked")
    public <T> T getExtension() {
        return (T) (Consumer<ClassNode>) this::capture;
    }

    private void capture(ClassNode node) {
        Set<String> selected = targets.get(node.name);
        if (selected == null) return;
        var saved = new ArrayList<MethodNode>();
        for (MethodNode method : node.methods) {
            if ((method.access & (ACC_NATIVE | ACC_ABSTRACT)) != 0
                    || !selected.contains(method.name + method.desc)) continue;
            var copy = new MethodNode(method.access, method.name, method.desc, method.signature, null);
            method.accept(copy);
            saved.add(copy);
        }
        if (!saved.isEmpty()) snapshots.put(node, saved);
    }

    @Override
    public int processClassWithFlags(Phase phase, ClassNode node, Type type, String reason) {
        if (phase != Phase.AFTER) return ComputeFlags.NO_REWRITE;
        var saved = snapshots.remove(node);
        if (saved == null || !type.getInternalName().equals(node.name)) return ComputeFlags.NO_REWRITE;
        boolean restored = false;
        for (MethodNode copy : saved) {
            for (MethodNode method : node.methods) {
                if (!copy.name.equals(method.name) || !copy.desc.equals(method.desc)
                        || (method.access & (ACC_STATIC | ACC_NATIVE | ACC_ABSTRACT)) != (copy.access & ACC_STATIC)) continue;
                // Preserve late access changes, annotations, other overloads and unrelated additions.
                method.instructions = copy.instructions;
                method.tryCatchBlocks = copy.tryCatchBlocks;
                method.localVariables = copy.localVariables;
                method.visibleLocalVariableAnnotations = copy.visibleLocalVariableAnnotations;
                method.invisibleLocalVariableAnnotations = copy.invisibleLocalVariableAnnotations;
                method.maxLocals = copy.maxLocals;
                method.maxStack = copy.maxStack;
                restored = true;
                System.out.println("[Stannum Startup] Protected " + node.name + "#" + copy.name + copy.desc);
                break;
            }
        }
        return restored ? ComputeFlags.COMPUTE_FRAMES : ComputeFlags.NO_REWRITE;
    }
}
