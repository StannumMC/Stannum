package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageAttributePatch {
    private StorageAttributePatch() {}

    private static final String MC = "net.minecraft.client.resources.language.";
    private static final String I18N = MC + "I18n";
    private static final String CACHE = "io/github/stannummc/stannum/compat/storage/AttributeNames";
    private static final String ATTR = "Lnet/minecraft/world/entity/ai/attributes/AttributeInstance;";
    private static final String FORMAT = "(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;";

    static MixinModule module(boolean neo) {
        String mod = neo ? "apothic_attributes" : "attributeslib";
        String owner = "dev.shadowsoffire." + mod + ".client.AttributesGui";
        return MixinModule.forMod("attribute_names", "attributeview", "Apothic Attributes", mod)
                .anchors(owner)
                .patch("AttributeNamesMixin", "stannum.attributeNames", p ->
                        original(method(p.findClass(I18N), neo ? "get" : "m_118938_", FORMAT),
                                neo ? "2e8924ca36ccefb5c7395a1a" : "ced173d6fb5989f4f4fba2d2")
                                && original(method(p.findClass(MC + "ClientLanguage"), neo ? "getOrDefault" : "m_118919_",
                                "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"),
                                neo ? "50c8ea99448220b8d6d89206" : "dcadef577766698f52538fb6")
                                && p.hasField(I18N, neo ? "language" : "f_118934_", "Lnet/minecraft/locale/Language;")
                                && p.hasField(MC + "ClientLanguage", neo ? "storage" : "f_118910_", "Ljava/util/Map;")
                                && p.hasMethod("com.mojang.blaze3d.systems.RenderSystem", "isOnRenderThread", "()Z")
                                && SORT.matches(p, owner), n -> SORT.edit(n, true))
                .build();
    }

    static final Edit SORT = (target, apply) -> {
        boolean neo = target.version >= V21;
        var refresh = method(target, "refreshData", "()V");
        var compare = method(target, "compareAttrs", "(" + ATTR + ATTR + ")I");
        String name = "stannum$compareAttributeNames";
        String desc = "(L" + CACHE + ";" + ATTR + ATTR + ")I";
        if (!original(refresh, neo ? "f078c05b51ec26f116456538" : "5a1486bc1cb62cf9245f460c")
                || !original(compare, neo ? "07197edb3723e6e15293f832" : "bcd1f5292d96b465a35febd5")
                || method(target, name, desc) != null) return false;
        if (apply) {
            var cached = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC, name, desc, null, null);
            compare.accept(cached);
            cached.parameters = null;
            var body = BytecodeInstructions.of(cached).code();
            // Keep the two independent holder/attribute/description reads for every comparison.
            for (var op : body) if (op instanceof VarInsnNode v && v.var > 0) v.var++;
            for (int i : neo ? new int[]{7, 16} : new int[]{5, 12}) {
                var translate = (MethodInsnNode) body[i];
                var args = new InsnList();
                args.add(new VarInsnNode(ALOAD, 1));
                args.add(new InvokeDynamicInsnNode("apply", "()Ljava/util/function/BiFunction;",
                        BytecodeInstructions.LAMBDA_METAFACTORY,
                        Type.getMethodType("(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"),
                        new Handle(H_INVOKESTATIC, translate.owner, translate.name, translate.desc, false),
                        Type.getMethodType(FORMAT)));
                cached.instructions.insertBefore(translate, args);
                cached.instructions.set(translate, new MethodInsnNode(INVOKESTATIC, CACHE, "translate",
                        "(Ljava/lang/String;[Ljava/lang/Object;L" + CACHE
                                + ";Ljava/util/function/BiFunction;)Ljava/lang/String;", false));
            }
            cached.maxLocals++;
            cached.maxStack = Math.max(cached.maxStack, 4);
            cached.localVariables = null;
            target.methods.add(cached);

            var code = BytecodeInstructions.of(refresh).code();
            int index = neo ? 28 : 29;
            var original = (InvokeDynamicInsnNode) code[index];
            var fallback = new LabelNode();
            var ready = new LabelNode();
            var make = new InsnList();
            make.add(new InsnNode(DUP));
            make.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
            make.add(new LdcInsnNode(Type.getType("Ljava/util/ArrayList;")));
            make.add(new JumpInsnNode(IF_ACMPNE, fallback));
            make.add(new InsnNode(DUP));
            make.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/List", "size", "()I", true));
            make.add(new IntInsnNode(BIPUSH, 8));
            make.add(new JumpInsnNode(IF_ICMPLT, fallback));
            make.add(new MethodInsnNode(INVOKESTATIC, "com/mojang/blaze3d/systems/RenderSystem",
                    "isOnRenderThread", "()Z", false));
            make.add(new JumpInsnNode(IFEQ, fallback));
            make.add(new VarInsnNode(ALOAD, 0));
            make.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
            make.add(new LdcInsnNode(Type.getObjectType(target.name)));
            make.add(new JumpInsnNode(IF_ACMPNE, fallback));
            make.add(new VarInsnNode(ALOAD, 0));
            make.add(new TypeInsnNode(NEW, CACHE));
            make.add(new InsnNode(DUP));
            make.add(new LdcInsnNode(Type.getObjectType(I18N.replace('.', '/'))));
            make.add(new MethodInsnNode(INVOKESPECIAL, CACHE, "<init>", "(Ljava/lang/Class;)V", false));
            make.add(new InvokeDynamicInsnNode("compare", "(L" + target.name + ";L" + CACHE
                    + ";)Ljava/util/Comparator;", original.bsm, original.bsmArgs[0],
                    new Handle(H_INVOKEVIRTUAL, target.name, name, desc, false), original.bsmArgs[2]));
            make.add(new JumpInsnNode(GOTO, ready));
            make.add(fallback);
            refresh.instructions.insertBefore(code[index - 1], make);
            refresh.instructions.insert(original, ready);
            refresh.maxStack = Math.max(5, refresh.maxStack);
        }
        return true;
    };
}
