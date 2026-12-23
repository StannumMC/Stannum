package io.github.stannummc.stannum.bootstrap;

import cpw.mods.modlauncher.api.ITransformer;
import cpw.mods.modlauncher.api.ITransformerVotingContext;
import cpw.mods.modlauncher.api.TransformerVoteResult;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.Arrays;
import java.util.Set;

import static org.objectweb.asm.Opcodes.*;

/** Publishes a concurrent registry before the known mods insert launch plugins. */
final class LaunchPluginRegistryPatch implements ITransformer<ClassNode> {
    static final String ENDING_LIBRARY = "com/mega/endinglib/coremod/forge/LaunchPluginServiceBuilder";
    static final String REVELATION_FIX = "com/mega/revelationfix/util/RevelationFixMixinPlugin";
    private static final String LAUNCHER = "cpw/mods/modlauncher/Launcher";
    private static final String HANDLER = "cpw/mods/modlauncher/LaunchPluginHandler";
    private static final String FIELD = "java/lang/reflect/Field";
    private static final String REGISTRY = "java/util/Map";
    private static final String CONCURRENT_MAP = "java/util/concurrent/ConcurrentHashMap";

    @Override
    public ClassNode transform(ClassNode target, ITransformerVotingContext context) {
        if (patch(target)) {
            System.out.println("[Stannum Startup] Concurrent launch-plugin registration prepared for " + target.name);
        }
        return target;
    }

    @Override
    public TransformerVoteResult castVote(ITransformerVotingContext context) {
        return TransformerVoteResult.YES;
    }

    @Override
    public Set<Target> targets() {
        return Set.of(Target.targetClass(ENDING_LIBRARY.replace('/', '.')), Target.targetClass(REVELATION_FIX.replace('/', '.')));
    }

    static boolean patch(ClassNode target) {
        boolean endingLibrary = ENDING_LIBRARY.equals(target.name);
        if (!endingLibrary && !REVELATION_FIX.equals(target.name)) return false;

        for (var method : target.methods) {
            if (endingLibrary) {
                if (!"register".equals(method.name) || !("(L" + ENDING_LIBRARY + ";)V").equals(method.desc)
                        || (method.access & (ACC_PRIVATE | ACC_STATIC | ACC_SYNCHRONIZED)) != (ACC_PRIVATE | ACC_STATIC)) continue;
            } else if (!"<clinit>".equals(method.name) || !"()V".equals(method.desc)) {
                continue;
            }
            var code = Arrays.stream(method.instructions.toArray()).filter(node -> node.getOpcode() >= 0)
                    .toArray(AbstractInsnNode[]::new);
            int firstLocal = endingLibrary ? 1 : 0;
            int registration = -1;
            for (int start = 0; start + 30 < code.length; start++) {
                if (!looksUpRegistry(code, start, firstLocal)) continue;
                int put = start + 24;
                if (!local(code[put], ALOAD, firstLocal + 3)
                        || !passesPlugin(code, put + 1, endingLibrary)
                        || !call(code[put + 5], INVOKEINTERFACE, REGISTRY, "put", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;")
                        || code[put + 6].getOpcode() != POP) continue;
                if (registration != -1) return false;
                registration = put;
            }
            if (registration == -1) return false;
            method.instructions.insertBefore(code[registration], prepareRegistry(firstLocal));
            if (endingLibrary) method.access |= ACC_SYNCHRONIZED;
            return true;
        }
        return false;
    }

    private static boolean looksUpRegistry(AbstractInsnNode[] code, int start, int launcherField) {
        int handler = launcherField + 1;
        int registryField = launcherField + 2;
        int registry = launcherField + 3;
        return looksUpField(code, start, LAUNCHER, "launchPlugins", launcherField)
                && local(code[start + 7], ALOAD, launcherField)
                && field(code[start + 8], GETSTATIC, LAUNCHER, "INSTANCE", "L" + LAUNCHER + ";")
                && getField(code[start + 9]) && cast(code[start + 10], HANDLER) && local(code[start + 11], ASTORE, handler)
                && looksUpField(code, start + 12, HANDLER, "plugins", registryField)
                && local(code[start + 19], ALOAD, registryField) && local(code[start + 20], ALOAD, handler)
                && getField(code[start + 21]) && cast(code[start + 22], REGISTRY) && local(code[start + 23], ASTORE, registry);
    }

    private static boolean passesPlugin(AbstractInsnNode[] code, int start, boolean endingLibrary) {
        if (endingLibrary) {
            return local(code[start], ALOAD, 0) && field(code[start + 1], GETFIELD, ENDING_LIBRARY, "name", "Ljava/lang/String;")
                    && local(code[start + 2], ALOAD, 0)
                    && field(code[start + 3], GETFIELD, ENDING_LIBRARY, "service", "Lcpw/mods/modlauncher/serviceapi/ILaunchPluginService;");
        }
        String pluginClass = REVELATION_FIX + "$1";
        return constant(code[start], "RevelationFixPlugin") && code[start + 1] instanceof TypeInsnNode allocation
                && allocation.getOpcode() == NEW && pluginClass.equals(allocation.desc) && code[start + 2].getOpcode() == DUP
                && call(code[start + 3], INVOKESPECIAL, pluginClass, "<init>", "()V");
    }

    private static InsnList prepareRegistry(int firstLocal) {
        int handler = firstLocal + 1;
        int registryField = firstLocal + 2;
        int registry = firstLocal + 3;
        var code = new InsnList();
        var ready = new LabelNode();
        code.add(new VarInsnNode(ALOAD, registry));
        code.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
        code.add(new LdcInsnNode(Type.getObjectType("java/util/HashMap")));
        code.add(new JumpInsnNode(IF_ACMPNE, ready));
        code.add(new TypeInsnNode(NEW, CONCURRENT_MAP));
        code.add(new InsnNode(DUP));
        code.add(new VarInsnNode(ALOAD, registry));
        code.add(new MethodInsnNode(INVOKESPECIAL, CONCURRENT_MAP, "<init>", "(Ljava/util/Map;)V", false));
        code.add(new VarInsnNode(ASTORE, registry));
        code.add(new VarInsnNode(ALOAD, registryField));
        code.add(new VarInsnNode(ALOAD, handler));
        code.add(new VarInsnNode(ALOAD, registry));
        code.add(new MethodInsnNode(INVOKEVIRTUAL, FIELD, "set", "(Ljava/lang/Object;Ljava/lang/Object;)V", false));
        code.add(new FieldInsnNode(GETSTATIC, "java/lang/System", "out", "Ljava/io/PrintStream;"));
        code.add(new LdcInsnNode("[Stannum Startup] Published concurrent ModLauncher launch-plugin registry"));
        code.add(new MethodInsnNode(INVOKEVIRTUAL, "java/io/PrintStream", "println", "(Ljava/lang/String;)V", false));
        code.add(ready);
        return code;
    }

    private static boolean looksUpField(AbstractInsnNode[] code, int start, String owner, String name, int slot) {
        return constant(code[start], Type.getObjectType(owner)) && constant(code[start + 1], name)
                && call(code[start + 2], INVOKEVIRTUAL, "java/lang/Class", "getDeclaredField", "(Ljava/lang/String;)Ljava/lang/reflect/Field;")
                && local(code[start + 3], ASTORE, slot) && local(code[start + 4], ALOAD, slot)
                && code[start + 5].getOpcode() == ICONST_1
                && call(code[start + 6], INVOKEVIRTUAL, FIELD, "setAccessible", "(Z)V");
    }

    private static boolean getField(AbstractInsnNode node) {
        return call(node, INVOKEVIRTUAL, FIELD, "get", "(Ljava/lang/Object;)Ljava/lang/Object;");
    }

    private static boolean cast(AbstractInsnNode node, String name) {
        return node instanceof TypeInsnNode cast && cast.getOpcode() == CHECKCAST && name.equals(cast.desc);
    }

    private static boolean constant(AbstractInsnNode node, Object value) {
        return node instanceof LdcInsnNode constant && value.equals(constant.cst);
    }

    private static boolean local(AbstractInsnNode node, int opcode, int slot) {
        return node instanceof VarInsnNode local && local.getOpcode() == opcode && local.var == slot;
    }

    private static boolean field(AbstractInsnNode node, int opcode, String owner, String name, String descriptor) {
        return node instanceof FieldInsnNode field && field.getOpcode() == opcode
                && owner.equals(field.owner) && name.equals(field.name) && descriptor.equals(field.desc);
    }

    private static boolean call(AbstractInsnNode node, int opcode, String owner, String name, String descriptor) {
        return node instanceof MethodInsnNode call && call.getOpcode() == opcode
                && owner.equals(call.owner) && name.equals(call.name) && descriptor.equals(call.desc);
    }
}
