package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.MethodNode;
import java.util.function.Function;
import static org.objectweb.asm.Opcodes.F_FULL;
import static org.objectweb.asm.Opcodes.F_NEW;

/** Resolve against both the launch probe and the post-Mixin class. A null plan leaves it untouched. */
record RenderTarget(String owner, Function<ClassNode, Runnable> resolve) {
    boolean matches(BytecodeProbe probe) {
        ClassNode node = probe.findClass(owner);
        return node != null && owner.replace('.', '/').equals(node.name) && resolve.apply(node) != null;
    }

    boolean patch(ClassNode node) {
        if (node == null || !owner.replace('.', '/').equals(node.name)) return false;
        Runnable plan = resolve.apply(node);
        if (plan == null) return false;
        plan.run();
        return true;
    }

    static MethodNode method(ClassNode node, String name, String desc, String expected) {
        for (MethodNode method : node.methods) {
            if (method.name.equals(name) && method.desc.equals(desc) && method.tryCatchBlocks.isEmpty()
                    && expected.equals(NativeKernelPatcher.shape(node, method))) return method;
        }
        return null;
    }

    /** Preserve the reader's frame encoding. Mixed expanded and compressed frames can corrupt offsets. */
    static FrameNode frame(MethodNode method, Object... locals) {
        for (var op : method.instructions) {
            if (op instanceof FrameNode frame) {
                return new FrameNode(frame.type == F_NEW ? F_NEW : F_FULL, locals.length, locals, 0, null);
            }
        }
        return new FrameNode(F_FULL, locals.length, locals, 0, null);
    }
}
