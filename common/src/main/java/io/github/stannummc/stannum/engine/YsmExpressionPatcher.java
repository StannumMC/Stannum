package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

/** YSM 2.6.5 ships different expression class names for each loader. */
final class YsmExpressionPatcher {
    private static final String PREFIX = "com/elfmcys/yesstevemodel/";
    private static final String BRIDGE = "io/github/stannummc/stannum/compat/YsmNumbers";
    private final String visitor;
    private final String literal;
    private final String arguments;
    private final String expressionType;
    private final String context;
    private final String dispatchDesc;
    private final boolean neo;

    private YsmExpressionPatcher(boolean neo) {
        this.neo = neo;
        visitor = PREFIX + (neo ? "O000OOoo0O0000oo0ooOooOo" : "oo00Oo00o0ooooOooo0Oo0OO");
        expressionType = "L" + PREFIX + (neo ? "O00OO0O000oO0ooOOO0o0OOO" : "oOOOOoo0O0Oo0O00oo0oooO0") + ";";
        context = PREFIX + (neo ? "oO0oO0OOO0O00Oo0ooooOOOO" : "oO0OoO0O0OoO0oo0oo0OOooo");
        dispatchDesc = "(" + expressionType + ")Ljava/lang/Object;";
        literal = PREFIX + (neo ? "o00o000oooOoOO0oO0O0o0OO" : "OoO00Oo0OoO0o000oOOO0Ooo");
        arguments = PREFIX + (neo ? "o0OO0oOOooOO0OOo0oo00o00$oOo0OO0O0o000OO0O000oo0o"
                : "O00OOo00o0O00ooo000OOo0O$Oo0Oo0o00O00Oo0OOoOOoooo");
    }

    static MixinModule expressions(boolean neo) {
        var rules = new YsmExpressionPatcher(neo);
        String direct = "stannum.ysmNumericArguments";
        return MixinModule.forMod("ysm_expressions", "ysm", "Yes Steve Model expressions", "yes_steve_model")
                .anchors(rules.visitor.replace('/', '.'))
                .patch("YsmSequenceMixin", "stannum.ysmLazySequence",
                        p -> rules.sequence(p.findClass(rules.visitor), false), c -> rules.sequence(c, true))
                .patch("YsmEvaluatorMixin", direct, rules::canReadLiteral, c -> rules.evaluator(c, true))
                .patch("YsmNumberMixin", direct, rules::canReadLiteral, c -> rules.number(c, true))
                .patch("YsmFloatArgumentMixin", direct, rules::canReadLiteral, c -> rules.argument(c, true))
                .patch("YsmOperatorMixin", "stannum.ysmArithmetic",
                        p -> rules.operators(p.findClass(rules.visitor), false), c -> rules.operators(c, true))
                .build();
    }

    private static MethodNode matching(ClassNode target, String digest) {
        return matching(target, null, digest);
    }

    private static MethodNode matching(ClassNode target, String desc, String digest) {
        if (target == null) return null;
        for (var m : target.methods) {
            if ((desc == null || desc.equals(m.desc)) && original(m, digest)) return m;
        }
        return null;
    }

    private boolean sequence(ClassNode c, boolean apply) {
        if (c == null || !visitor.equals(c.name)) return false;
        var m = matching(c, "(Ljava/lang/Iterable;Z)Ljava/lang/Object;",
                neo ? "50dd258fbc9ec802c67caa9f" : "0c23e7a352c7f687ef035401");
        if (m == null || m.maxLocals != 8) return false;
        if (apply) {
            var a = BytecodeInstructions.of(m).code();
            // A nonempty expression may legitimately evaluate to null.
            int seen = m.maxLocals++;
            var init = new InsnList();
            init.add(new InsnNode(ICONST_0));
            init.add(new VarInsnNode(ISTORE, seen));
            init.add(new InsnNode(ACONST_NULL));
            m.instructions.insertBefore(a[8], init);
            m.instructions.remove(a[8]);
            m.instructions.remove(a[9]);
            var mark = new InsnList();
            mark.add(new InsnNode(ICONST_1));
            mark.add(new VarInsnNode(ISTORE, seen));
            m.instructions.insert(a[24], mark);
            var end = new InsnList();
            var value = new LabelNode();
            end.add(new VarInsnNode(ILOAD, seen));
            end.add(new JumpInsnNode(IFNE, value));
            end.add(a[8]);
            end.add(a[9]);
            end.add(new InsnNode(ARETURN));
            end.add(value);
            m.instructions.insertBefore(a[66], end);
        }
        return true;
    }

    private boolean canReadLiteral(BytecodeProbe p) {
        var conversion = p.findClass(PREFIX + (neo ? "O000oO00OOOO0OOOOO000ooO" : "OO0O00ooOo0OO0oooOoo0Oo0"));
        return matching(p.findClass(context), dispatchDesc,
                        neo ? "931825fc7e7233c1c1d5ef84" : "bd8f0620e0638a88b801706e") != null
                && matching(conversion, "(Ljava/lang/Object;)F",
                        neo ? "4a005f2aebf62a6e8cd15368" : "d7bb11635a6daa821c43858d") != null
                && method(conversion, "<clinit>", "()V") == null
                && number(p.findClass(literal), false) && evaluator(p.findClass(visitor), false)
                && argument(p.findClass(arguments), false);
    }

    private boolean number(ClassNode c, boolean apply) {
        if (c == null || !literal.equals(c.name) || (c.access & ACC_FINAL) == 0
                || c.interfaces.contains(BRIDGE + "$Literal") || method(c, "stannum$literal", "()F") != null
                || matching(c, neo ? "284e90737723890d0cdd0ef5" : "b88f0fbaf4a62008c2946ec3") == null) return false;
        var getter = matching(c, "()F", neo ? "308256fcef087f1b0bdb4e7a" : "25f02ee23a169d9a47a1ebe6");
        if (getter == null) return false;
        if (apply) {
            c.interfaces.add(BRIDGE + "$Literal");
            var read = c.visitMethod(ACC_PUBLIC | ACC_SYNTHETIC, "stannum$literal", "()F", null, null);
            getter.accept(read);
        }
        return true;
    }

    private boolean evaluator(ClassNode c, boolean apply) {
        if (c == null || !visitor.equals(c.name) || (c.access & ACC_FINAL) == 0
                || c.interfaces.contains(BRIDGE + "$Evaluator") || method(c, "stannum$clearExpressionState", "()V") != null
                || matching(c, "(L" + literal + ";)Ljava/lang/Object;",
                        neo ? "e8adeb6a2148dc003f7dad71" : "82ef251b4699c0c736db5487") == null) return false;
        var dispatch = matching(c, dispatchDesc, neo ? "7ffde16ea6526a0b7f49512e" : "30d71db539df466211b8b356");
        // An override of the interface wrapper can change even literal evaluation.
        String wrapper = neo ? "OO000o0ooOooooOOOOO0Ooo0" : "O00OOOooOoooOoo0o0o0oO0O";
        if (dispatch == null || method(c, wrapper, dispatch.desc) != null) return false;
        if (apply) {
            // Copy the same two clear operations used by both exits of the visitor.
            var a = BytecodeInstructions.of(dispatch).code();
            c.interfaces.add(BRIDGE + "$Evaluator");
            var clear = c.visitMethod(ACC_PUBLIC | ACC_SYNTHETIC, "stannum$clearExpressionState", "()V", null, null);
            clear.visitCode();
            for (int i = 4; i <= 9; i++) a[i].accept(clear);
            clear.visitInsn(RETURN);
            clear.visitMaxs(2, 1);
            clear.visitEnd();
        }
        return true;
    }

    private boolean argument(ClassNode c, boolean apply) {
        if (c == null || !arguments.equals(c.name)) return false;
        var m = matching(c, "(L" + context + ";I)F", neo ? "bc480c679bdab1e3fe2ed4d5" : "65dbd9115f588d84c3015fa3");
        if (m == null) return false;
        if (apply) {
            // Keep List.get, its bounds check and the cast before touching evaluator state.
            var call = BytecodeInstructions.of(m).code()[6];
            var normal = new LabelNode();
            var fast = new InsnList();
            fast.add(new InsnNode(DUP));
            fast.add(new TypeInsnNode(INSTANCEOF, BRIDGE + "$Literal"));
            fast.add(new JumpInsnNode(IFEQ, normal));
            fast.add(new VarInsnNode(ALOAD, 1));
            fast.add(new TypeInsnNode(INSTANCEOF, BRIDGE + "$Evaluator"));
            fast.add(new JumpInsnNode(IFEQ, normal));
            fast.add(new MethodInsnNode(INVOKESTATIC, BRIDGE, "evaluate", "(Ljava/lang/Object;Ljava/lang/Object;)F", false));
            fast.add(new InsnNode(FRETURN));
            fast.add(normal);
            m.instructions.insertBefore(call, fast);
            m.maxStack = Math.max(m.maxStack, 3);
        }
        return true;
    }

    private boolean operators(ClassNode c, boolean apply) {
        if (c == null || !visitor.equals(c.name) || c.fields.stream().anyMatch(f -> f.name.startsWith("stannum$op"))) return false;
        var init = method(c, "<clinit>", "()V");
        if (!original(init, neo ? "45bf4ecfe15022e11a97d7b3" : "44610447b835c3b77bbec3df")) return false;
        var body = BytecodeInstructions.of(init).code();
        String operator = ((InvokeDynamicInsnNode) body[38]).desc.substring(2);
        var helper = matching(c, "(" + operator + "L" + visitor + ";" + expressionType + expressionType + ")Ljava/lang/Object;",
                neo ? "f1512d590f7dd58b58cbc648" : "3453bc37a2b603735004e331");
        if (helper == null) return false;
        var args = BytecodeInstructions.of(helper).code();
        Handle left = (Handle) ((InvokeDynamicInsnNode) args[3]).bsmArgs[1];
        Handle right = (Handle) ((InvokeDynamicInsnNode) args[6]).bsmArgs[1];
        if (!original(method(c, left.getName(), left.getDesc()), neo ? "6c44941ea224a651722da57d" : "693aed2ceb1eca5dde42fca9")
                || !original(method(c, right.getName(), right.getDesc()), neo ? "097893d76853a88854ebaa1f" : "f525460ee9f6cb42fb1cb5d5")) return false;
        String[] shapes = neo ? new String[]{"ae3008d24598c7c8c97a14dd", "0c4513e1ac1d5caee3f15192", "bfb9bc6ae69b2f1524555f23"}
                : new String[]{"2fbcb821b3d7f4e329730eef", "4f18815c4d66736ce355929e", "b0b6ac546eb36abcfa7f95f2"};
        for (int i = 0; i < 3; i++) {
            var factory = (InvokeDynamicInsnNode) body[38 + i * 5];
            Handle op = (Handle) factory.bsmArgs[1];
            if (!original(method(c, op.getName(), op.getDesc()), shapes[i])) return false;
        }
        if (!apply) return true;

        // Match the exact three singleton operators, never a replacement installed in their table.
        var fast = new InsnList();
        var slow = new LabelNode();
        fast.add(new VarInsnNode(ALOAD, 0));
        fast.add(new JumpInsnNode(IFNULL, slow));
        for (int i = 0; i < 3; i++) {
            var factory = (InvokeDynamicInsnNode) body[38 + i * 5];
            String desc = factory.desc.substring(2);
            String field = "stannum$op" + i;
            c.fields.add(new FieldNode(ACC_PRIVATE | ACC_SYNTHETIC | ACC_STATIC | ACC_FINAL, field, desc, null, null));
            var save = new InsnList();
            save.add(new InsnNode(DUP));
            save.add(new FieldInsnNode(PUTSTATIC, c.name, field, desc));
            init.instructions.insert(factory, save);
            var next = new LabelNode();
            fast.add(new VarInsnNode(ALOAD, 0));
            fast.add(new FieldInsnNode(GETSTATIC, c.name, field, desc));
            fast.add(new JumpInsnNode(IF_ACMPNE, next));
            operand(fast, left, 2);
            operand(fast, right, 3);
            if (i == 2) divide(fast);
            else fast.add(new InsnNode(i == 0 ? FSUB : FMUL));
            fast.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Float", "valueOf", "(F)Ljava/lang/Float;", false));
            fast.add(new InsnNode(ARETURN));
            fast.add(next);
        }
        fast.add(slow);
        helper.instructions.insert(fast);
        init.maxStack++;
        helper.maxStack = Math.max(helper.maxStack, 4);
        return true;
    }

    private static void operand(InsnList out, Handle callback, int slot) {
        out.add(new VarInsnNode(ALOAD, slot));
        out.add(new VarInsnNode(ALOAD, 1));
        out.add(new MethodInsnNode(INVOKESTATIC, callback.getOwner(), callback.getName(), callback.getDesc(), false));
    }

    private static void divide(InsnList out) {
        var divide = new LabelNode();
        var done = new LabelNode();
        out.add(new InsnNode(DUP));
        out.add(new InsnNode(FCONST_0));
        out.add(new InsnNode(FCMPL));
        out.add(new JumpInsnNode(IFNE, divide));
        out.add(new InsnNode(POP2));
        out.add(new InsnNode(FCONST_0));
        out.add(new JumpInsnNode(GOTO, done));
        out.add(divide);
        out.add(new InsnNode(FDIV));
        out.add(done);
    }
}
