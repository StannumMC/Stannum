package io.github.stannummc.stannum.engine.terrain;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

public final class IrisQuadSortingPatcher {
    public static final String PROPERTY = "stannum.irisQuadCenterScratch";
    private static final String BUILDER = "com/mojang/blaze3d/vertex/BufferBuilder";
    private static final String SEGMENTS = "net.irisshaders.batchedentityrendering.impl.SegmentedBufferBuilder";
    private static final String SORTING = "Lcom/mojang/blaze3d/vertex/VertexSorting;";
    private static final String VECTOR = "org/joml/Vector3f";
    private static final String CENTERS = "[L" + VECTOR + ";";
    private static final String ACCESS = "io/github/stannummc/stannum/compat/iris/IrisQuadSortingAccess";
    private static final String SCRATCH = "io/github/stannummc/stannum/compat/iris/IrisQuadCenterScratch";
    private static final String SORT_STATE = BUILDER + "$SortState";
    private static final String INDEX_TYPE = "(Lcom/mojang/blaze3d/vertex/VertexFormat$IndexType;)V";
    private static final String SET_SORT = "(" + SORTING + ")V";
    private static final String DRAW = "()L" + BUILDER + "$RenderedBuffer;";
    private static final String BUILD = "()" + CENTERS;
    private static final String REUSED = "stannum$makeReusedQuadCenters";

    private record Fill(AbstractInsnNode array, AbstractInsnNode point, AbstractInsnNode duplicate,
                        AbstractInsnNode constructor, AbstractInsnNode store) {}

    private IrisQuadSortingPatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        ClassNode builder = probe.findClass(BUILDER.replace('/', '.'));
        ClassNode iris = probe.findClass(SEGMENTS);
        return fill(method(builder, "m_166794_", BUILD)) != null
                && centerCall(method(builder, "m_277127_", SET_SORT)) != null
                && snapshotRead(method(builder, "m_166770_", "()L" + SORT_STATE + ";")) != null
                && sortCall(method(builder, "m_166786_", INDEX_TYPE)) != null
                && immediateFlush(method(iris, "m_6299_",
                        "(Lnet/minecraft/client/renderer/RenderType;)Lcom/mojang/blaze3d/vertex/VertexConsumer;"))
                && immediateFlush(method(iris, "getSegments", "()Ljava/util/List;"))
                && immediateFlush(method(iris, "getSegmentsForType",
                        "(Lnet/irisshaders/batchedentityrendering/impl/TransparencyType;)Ljava/util/List;"));
    }

    private static MethodNode method(ClassNode owner, String name, String desc) {
        if (owner == null) return null;
        for (MethodNode m : owner.methods) if (m.name.equals(name) && m.desc.equals(desc)) return m;
        return null;
    }

    private static boolean immediateFlush(MethodNode m) {
        if (m == null) return false;
        var b = BytecodeInstructions.of(m);
        var code = b.code();
        int matched = 0;
        for (int i = 0; i < code.length; i++) {
            if (!member(INVOKEVIRTUAL, BUILDER, "m_277127_", SET_SORT).test(code[i])) continue;
            // Iris selects the current projection's sorter immediately before ending this same builder.
            var buffer = member(GETFIELD, SEGMENTS, "buffer", "L" + BUILDER + ";");
            if (!b.matches(i - 3, List.of(variable(ALOAD, 0), buffer,
                    member(INVOKESTATIC, "com/mojang/blaze3d/systems/RenderSystem", "getVertexSorting", "()" + SORTING),
                    member(INVOKEVIRTUAL, BUILDER, "m_277127_", SET_SORT)))
                    || !b.matches(i + 1, List.of(variable(ALOAD, 0),
                    member(GETFIELD, SEGMENTS, "buffers", "Ljava/util/List;"),
                    type(NEW, "net/irisshaders/batchedentityrendering/impl/BufferSegment"), opcode(DUP),
                    variable(ALOAD, 0), buffer, member(INVOKEVIRTUAL, BUILDER, "m_231175_", DRAW)))) return false;
            matched++;
        }
        return matched == 1;
    }

    private static AbstractInsnNode snapshotRead(MethodNode m) {
        if (m == null) return null;
        var b = BytecodeInstructions.of(m);
        return b.matches(0, List.of(type(NEW, SORT_STATE), opcode(DUP), variable(ALOAD, 0),
                member(GETFIELD, BUILDER, "f_85657_", "Lcom/mojang/blaze3d/vertex/VertexFormat$Mode;"),
                variable(ALOAD, 0), member(GETFIELD, BUILDER, "f_85654_", "I"),
                variable(ALOAD, 0), member(GETFIELD, BUILDER, "f_166766_", CENTERS),
                variable(ALOAD, 0), member(GETFIELD, BUILDER, "f_276463_", SORTING),
                member(INVOKESPECIAL, SORT_STATE, "<init>",
                        "(Lcom/mojang/blaze3d/vertex/VertexFormat$Mode;I" + CENTERS + SORTING + ")V"),
                opcode(ARETURN))) && b.code().length == 12 ? b.code()[7] : null;
    }

    private static MethodInsnNode sortCall(MethodNode m) {
        if (m == null) return null;
        var b = BytecodeInstructions.of(m);
        MethodInsnNode found = null;
        for (int i = 0; i + 4 < b.code().length; i++) {
            if (!b.matches(i, List.of(variable(ALOAD, 0), member(GETFIELD, BUILDER, "f_276463_", SORTING),
                    variable(ALOAD, 0), member(GETFIELD, BUILDER, "f_166766_", CENTERS),
                    member(INVOKEINTERFACE, "com/mojang/blaze3d/vertex/VertexSorting", "m_277065_", "(" + CENTERS + ")[I")))) continue;
            if (found != null) return null;
            found = (MethodInsnNode) b.code()[i + 4];
        }
        return found;
    }

    private static MethodInsnNode centerCall(MethodNode m) {
        if (m == null) return null;
        var b = BytecodeInstructions.of(m);
        MethodInsnNode found = null;
        for (int i = 2; i + 1 < b.code().length; i++) {
            if (!member(INVOKEVIRTUAL, BUILDER, "m_166794_", BUILD).test(b.code()[i])) continue;
            if (found != null || !b.matches(i - 2, List.of(variable(ALOAD, 0), variable(ALOAD, 0),
                    member(INVOKEVIRTUAL, BUILDER, "m_166794_", BUILD),
                    member(PUTFIELD, BUILDER, "f_166766_", CENTERS)))) return null;
            found = (MethodInsnNode) b.code()[i];
        }
        return found;
    }

    private static Fill fill(MethodNode m) {
        if (m == null || !m.tryCatchBlocks.isEmpty()) return null;
        var b = BytecodeInstructions.of(m);
        var code = b.code();
        int allocation = -1;
        for (int i = 1; i + 10 < code.length; i++) {
            if (!type(ANEWARRAY, VECTOR).test(code[i])) continue;
            if (allocation != -1) return null;
            allocation = i;
        }
        if (allocation < 0 || !(code[allocation - 1] instanceof VarInsnNode n) || n.getOpcode() != ILOAD
                || !(code[allocation + 1] instanceof VarInsnNode a) || a.getOpcode() != ASTORE
                || !(code[allocation + 3] instanceof VarInsnNode index) || index.getOpcode() != ISTORE) return null;
        int header = allocation + 4;
        int end = code.length - 2;
        if (!b.matches(allocation + 2, List.of(opcode(ICONST_0), variable(ISTORE, index.var)))
                || !b.matches(header, List.of(variable(ILOAD, index.var), variable(ILOAD, n.var), opcode(IF_ICMPGE)))
                || !b.jumpsTo(header + 2, end) || !b.jumpsTo(end - 1, header)
                || !b.matches(end, List.of(variable(ALOAD, a.var), opcode(ARETURN)))
                || !(code[end - 2] instanceof IincInsnNode step) || step.var != index.var || step.incr != 1
                || code[end - 3].getOpcode() != AASTORE
                || !member(INVOKESPECIAL, VECTOR, "<init>", "(FFF)V").test(code[end - 4])) return null;
        int constructor = end - 4;
        int point = -1;
        for (int i = header + 3; i < constructor; i++) {
            if (type(NEW, VECTOR).test(code[i])) {
                if (point != -1) return null;
                point = i;
            }
            if (b.boundaries().get(i) && i != header + 3) return null;
        }
        if (point < header + 5 || !b.matches(point - 2, List.of(variable(ALOAD, a.var),
                variable(ILOAD, index.var), type(NEW, VECTOR), opcode(DUP)))
                || !coordinates(b, point + 2, constructor)) return null;
        for (int i = allocation + 2; i < end; i++) {
            if (code[i] instanceof VarInsnNode use && use.var == a.var && i != point - 2) return null;
        }
        return new Fill(code[allocation], code[point], code[point + 1], code[constructor], code[end - 3]);
    }

    private static Predicate<AbstractInsnNode> type(int opcode, String desc) {
        return n -> n instanceof TypeInsnNode t && t.getOpcode() == opcode && t.desc.equals(desc);
    }

    private static boolean coordinates(BytecodeInstructions b, int from, int to) {
        // Forge loads three precomputed centers. Embeddium computes the same midpoint here.
        var code = b.code();
        if (to - from == 3) {
            for (int i = from; i < to; i++) if (code[i].getOpcode() != FLOAD) return false;
            return true;
        }
        if (to - from != 15) return false;
        for (int i = from; i < to; i += 5) {
            if (!b.matches(i, List.of(opcode(FLOAD), opcode(FLOAD), opcode(FADD),
                    n -> n instanceof LdcInsnNode c && Float.valueOf(0.5f).equals(c.cst), opcode(FMUL)))) return false;
        }
        return true;
    }

    public static boolean patch(ClassNode target) {
        if (!target.name.equals(BUILDER) || !target.interfaces.contains(ACCESS)) return false;
        var original = method(target, "m_166794_", BUILD);
        var reserved = method(target, REUSED, BUILD);
        var setter = method(target, "m_277127_", SET_SORT);
        var build = centerCall(setter);
        var snapshot = method(target, "m_166770_", "()L" + SORT_STATE + ";");
        var writeIndices = method(target, "m_166786_", INDEX_TYPE);
        var savedPoints = snapshotRead(snapshot);
        var call = sortCall(writeIndices);
        if (original == null || reserved == null || build == null || savedPoints == null || call == null) return false;

        MethodNode centers = new MethodNode(reserved.access, reserved.name, reserved.desc, null, null);
        original.accept(centers);
        var fill = fill(centers);
        if (fill == null) return false;
        centers.visibleAnnotations = reserved.visibleAnnotations;
        centers.invisibleAnnotations = reserved.invisibleAnnotations;
        centers.instructions.insertBefore(fill.array(), withOwner());
        centers.instructions.set(fill.array(), new MethodInsnNode(INVOKEINTERFACE, ACCESS, "stannum$quadCenters",
                "(I)" + CENTERS, true));
        centers.instructions.remove(fill.duplicate());
        centers.instructions.remove(fill.point());
        centers.instructions.set(fill.constructor(), new MethodInsnNode(INVOKESTATIC, SCRATCH, "store",
                "(" + CENTERS + "IFFF)V", false));
        centers.instructions.remove(fill.store());
        target.methods.set(target.methods.indexOf(reserved), centers);

        setter.instructions.set(build, new MethodInsnNode(INVOKEINTERFACE, ACCESS,
                "stannum$buildQuadCenters", BUILD, true));

        var detach = withOwner();
        detach.add(new MethodInsnNode(INVOKEINTERFACE, ACCESS, "stannum$detachQuadCenters",
                "(" + CENTERS + ")" + CENTERS, true));
        snapshot.instructions.insert(savedPoints, detach);
        snapshot.maxStack++;

        var owner = new InsnList();
        owner.add(new VarInsnNode(ALOAD, 0));
        owner.add(new InsnNode(DUP_X2));
        owner.add(new InsnNode(POP));
        writeIndices.instructions.insertBefore(call, owner);
        writeIndices.instructions.set(call, new MethodInsnNode(INVOKEINTERFACE, ACCESS, "stannum$sortQuadCenters",
                "(" + SORTING + CENTERS + ")[I", true));
        writeIndices.maxStack = Math.max(writeIndices.maxStack, 4);
        return true;
    }

    private static InsnList withOwner() {
        var instructions = new InsnList();
        instructions.add(new VarInsnNode(ALOAD, 0));
        instructions.add(new InsnNode(SWAP));
        return instructions;
    }
}
