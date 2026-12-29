package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

/** Fold only the one known Sodium Extra direction edit after all @ModifyArgs handlers have merged. */
final class FogDirections {
    private static final String ROOT = "net/caffeinemc/mods/sodium/client/";
    private static final String CULLER = ROOT + "render/chunk/occlusion/OcclusionCuller";
    private static final String OWNER = "me.flashyreese.mods.sodiumextra.mixin.fog.MixinOcclusionCuller";
    private static final String QUEUE = "L" + ROOT + "util/collections/WriteQueue;";
    private static final String SECTION = "L" + ROOT + "render/chunk/RenderSection;";
    private static final String PARAMETERS = "(" + QUEUE + SECTION + "II)";
    private static final String PROCESS = "(L" + ROOT + "render/chunk/lists/RenderSectionVisitor;L"
            + ROOT + "render/viewport/Viewport;FZIL" + ROOT + "util/collections/ReadQueue;" + QUEUE + ")V";
    private static final String HANDLER = "sodiumExtra$allowExpandedCylindricalVerticalTraversal";
    private static final String ARGS = "(Lorg/spongepowered/asm/mixin/injection/invoke/arg/Args;)V";
    private static final String OUTWARD = "sodiumExtra$getOutwardVerticalDirections";
    private static final String OUTWARD_DESC = "(Lnet/minecraft/core/SectionPos;" + SECTION + ")I";

    private FogDirections() {}

    static boolean compatible(BytecodeProbe probe) {
        var raw = probe.findClass(CULLER);
        var mixin = probe.findClass(OWNER);
        return probe.findMod("chloride") == null
                && original(method(raw, "processQueue", PROCESS), "3a8b9d07673c2e6a0e7ae26f")
                && original(method(raw, "visitNeighbors", PARAMETERS + "V"), "5af4f69852270aac42ff6694")
                && original(method(mixin, HANDLER, ARGS), "553c5b35021407720fca3462")
                && original(method(mixin, OUTWARD, OUTWARD_DESC), "c5dc45a7743d2bf0a4a4396f");
    }

    static boolean patch(ClassNode c) {
        if (c == null || !CULLER.equals(c.name)) return false;
        var m = method(c, "processQueue", PROCESS);
        var outward = method(c, OUTWARD, OUTWARD_DESC);
        if (m == null || !m.tryCatchBlocks.isEmpty()
                || !original(outward, "c5dc45a7743d2bf0a4a4396f") || !OWNER.equals(mergedOwner(outward))
                || !original(method(c, "visitNeighbors", PARAMETERS + "V"), "5af4f69852270aac42ff6694")) return false;
        var call = uniqueCall(m, INVOKESTATIC, CULLER, "visitNeighbors", PARAMETERS + "V");
        var view = BytecodeInstructions.of(m);
        var a = view.code();
        int i = index(a, call) - 13;
        if (i < 0 || !(a[i] instanceof MethodInsnNode of)
                || !of.owner.startsWith("org/spongepowered/asm/synthetic/args/Args$")
                || !(a[i + 2] instanceof MethodInsnNode edit) || !edit.name.endsWith("$" + HANDLER)) return false;
        var handler = method(c, edit.name, ARGS);
        if (handler == null || !OWNER.equals(mergedOwner(handler))) return false;
        // Only the generated handler prefix depends on the Mixin session.
        var normalized = new MethodNode(handler.access, "args$zza000$" + HANDLER, ARGS, null, null);
        handler.accept(normalized);
        if (!original(normalized, "3ff386e19da8852d9ff33682")) return false;
        String pack = of.owner;
        if (!view.matches(i, List.of(
                member(INVOKESTATIC, pack, "of", PARAMETERS + "L" + pack + ";"), opcode(DUP),
                member(INVOKESTATIC, CULLER, edit.name, ARGS), opcode(DUP),
                member(INVOKEVIRTUAL, pack, "$0", "()" + QUEUE), opcode(SWAP), opcode(DUP),
                member(INVOKEVIRTUAL, pack, "$1", "()" + SECTION), opcode(SWAP), opcode(DUP),
                member(INVOKEVIRTUAL, pack, "$2", "()I"), opcode(SWAP),
                member(INVOKEVIRTUAL, pack, "$3", "()I"), n -> n == call))) return false;

        // A visitor can re-enter traversal. Reload the origin at this call, even when it is null.
        int update = m.maxLocals, mask = update + 1;
        var direct = new InsnList();
        direct.add(new VarInsnNode(ISTORE, update));
        direct.add(new VarInsnNode(ISTORE, mask));
        direct.add(new InsnNode(DUP));
        direct.add(new FieldInsnNode(GETSTATIC, CULLER, "SODIUM_EXTRA$EXPANDED_CYLINDRICAL_ORIGIN", "Ljava/lang/ThreadLocal;"));
        direct.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/ThreadLocal", "get", "()Ljava/lang/Object;", false));
        direct.add(new TypeInsnNode(CHECKCAST, "net/minecraft/core/SectionPos"));
        direct.add(new InsnNode(SWAP));
        direct.add(new MethodInsnNode(INVOKESTATIC, CULLER, OUTWARD, OUTWARD_DESC, false));
        direct.add(new VarInsnNode(ILOAD, mask));
        direct.add(new InsnNode(IOR));
        direct.add(new VarInsnNode(ILOAD, update));
        m.instructions.insertBefore(of, direct);
        for (int j = i; j < i + 13; j++) m.instructions.remove(a[j]);
        m.maxLocals += 2;
        return true;
    }
}
