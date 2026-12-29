package io.github.stannummc.stannum.engine;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.*;
import java.util.ArrayList;

import static org.objectweb.asm.Opcodes.*;

/** Edit local types on an expanded copy so compressed APPEND and CHOP frames cannot drift. */
final class RenderLocals {
    private RenderLocals() {}

    static MethodNode expanded(ClassNode owner, MethodNode method) {
        var output = new ClassWriter(0);
        output.visit(owner.version, owner.access, owner.name, null, owner.superName, null);
        method.accept(output);
        output.visitEnd();
        var copy = new ClassNode();
        new ClassReader(output.toByteArray()).accept(copy, ClassReader.EXPAND_FRAMES);
        return copy.methods.get(0);
    }

    static void append(MethodNode method, int begin, int end, int slot, Object type) {
        int position = 0;
        for (var op : method.instructions) {
            if (op.getOpcode() >= 0) position++;
            if (!(op instanceof FrameNode frame) || position < begin || position > end) continue;
            var locals = new ArrayList<>(frame.local);
            int words = 0;
            for (Object local : locals) words += LONG.equals(local) || DOUBLE.equals(local) ? 2 : 1;
            if (words > slot) continue;
            while (words++ < slot) locals.add(TOP);
            locals.add(type);
            frame.local = locals;
        }
    }
}
