package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.*;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

/** Avoid preparing unused messages and book identifiers without caching mutable config values. */
final class LibraryMixinModules {
    private static final String CONFIG = "fuzs/puzzleslib/impl/config/ConfigHolderImpl";
    private static final String BOOK = "vazkii/patchouli/common/book/Book";
    private static final String ACCESS = "vazkii/patchouli/api/PatchouliConfigAccess";
    private static final String LOCATION = "net/minecraft/resources/ResourceLocation";
    private static final String PROVIDER = "dev/latvian/mods/rhino/ScriptRuntime$DefaultMessageProvider";
    private static final String BIOMES = "com/chaosthedude/naturescompass/util/BiomeUtils";
    private static final Handle CONCAT = new Handle(H_INVOKESTATIC, "java/lang/invoke/StringConcatFactory",
            "makeConcatWithConstants", "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;"
            + "Ljava/lang/invoke/MethodType;Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/invoke/CallSite;", false);

    private LibraryMixinModules() {}

    static List<MixinModule> all() {
        return List.of(
                MixinModule.forMod("compass_names", "naturescompass", "Nature's Compass", "naturescompass")
                        .anchors(BIOMES.replace('/', '.'))
                        .patch("BiomeDisplayNameMixin", "stannum.compassDisplayName",
                                p -> biomeName(p.findClass(BIOMES), false), c -> biomeName(c, true)).build(),
                MixinModule.forMod("puzzleslib", "puzzleslib", "Puzzles Lib", "puzzleslib")
                        .anchors(CONFIG.replace('/', '.'))
                        .serverPatch("ConfigHolderMixin", "stannum.lazyConfigMessage",
                                p -> holder(p.findClass(CONFIG), false), c -> holder(c, true)).build(),
                MixinModule.forMod("rhino", "rhino", "Rhino", "rhino")
                        .anchors(PROVIDER.replace('/', '.'))
                        .serverPatch("DefaultMessageProviderMixin", "stannum.rhinoPlainWarning",
                                p -> message(p.findClass(PROVIDER), false), c -> message(c, true)).build(),
                MixinModule.forMod("patchouli", "patchouli", "Patchouli", "patchouli")
                        .anchors(BOOK.replace('/', '.'))
                        .patch("BookAdvancementsMixin", "stannum.patchouliBookId",
                                p -> book(p.findClass(BOOK), false) && simpleId(p.findClass(LOCATION)),
                                c -> book(c, true)).build());
    }

    private static boolean biomeName(ClassNode c, boolean apply) {
        if (c == null || !BIOMES.equals(c.name)) return false;
        for (var m : c.methods) {
            if (!"getBiomeNameForDisplay".equals(m.name) || !BytecodeMatch.original(m,
                    "ec520fdc4dbde6374fa8891b", "a795e30fb34c70874c55a6dc", "04cdd1b18be6dbdac9265fe0")) continue;
            var a = BytecodeInstructions.of(m).code();
            for (int i = 1; i < a.length; i++) {
                if (!(a[i] instanceof LdcInsnNode text) || !"".equals(text.cst)
                        || !variable(ASTORE, 2).test(a[i - 1])) continue;
                if (apply) {
                    // Translate once. Preserve the original null and oversized input paths.
                    var original = new LabelNode();
                    var fast = new InsnList();
                    fast.add(new VarInsnNode(ALOAD, 2));
                    fast.add(new JumpInsnNode(IFNULL, original));
                    fast.add(new VarInsnNode(ALOAD, 2));
                    fast.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/String", "length", "()I", false));
                    fast.add(new LdcInsnNode(Integer.MAX_VALUE / 4));
                    fast.add(new JumpInsnNode(IF_ICMPGT, original));
                    fast.add(new VarInsnNode(ALOAD, 2));
                    fast.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/BiomeDisplayName",
                            "format", "(Ljava/lang/String;)Ljava/lang/String;", false));
                    fast.add(new InsnNode(ARETURN));
                    fast.add(original);
                    m.instructions.insertBefore(text, fast);
                }
                return true;
            }
        }
        return false;
    }

    private static MethodNode method(ClassNode c, String owner, String name, String desc) {
        if (c == null || !owner.equals(c.name)) return null;
        for (var m : c.methods) {
            if (name.equals(m.name) && desc.equals(m.desc) && (m.access & ACC_STATIC) == 0) return m;
        }
        return null;
    }

    private static Predicate<AbstractInsnNode> concat(String desc, String recipe) {
        return n -> n instanceof InvokeDynamicInsnNode call && CONCAT.equals(call.bsm)
                && call.name.equals(CONCAT.getName()) && desc.equals(call.desc)
                && call.bsmArgs.length == 1 && recipe.equals(call.bsmArgs[0]);
    }

    private static boolean holder(ClassNode c, boolean apply) {
        var m = method(c, CONFIG, "getHolder", "(Ljava/lang/Class;)Lfuzs/puzzleslib/api/config/v3/ConfigDataHolder;");
        if (m == null || !m.tryCatchBlocks.isEmpty()) return false;
        var view = BytecodeInstructions.of(m);
        var a = view.code();
        boolean explicit = a.length == 14;
        int i = explicit ? 9 : 8;
        if (a.length != i + 5 || !view.matches(0, List.of(
                variable(ALOAD, 0), member(GETFIELD, CONFIG, "configsByClass", "Ljava/util/Map;"),
                variable(ALOAD, 1), member(INVOKEINTERFACE, "java/util/Map", "get", "(Ljava/lang/Object;)Ljava/lang/Object;"),
                n -> n instanceof TypeInsnNode t && t.getOpcode() == CHECKCAST
                        && t.desc.equals("fuzs/puzzleslib/impl/config/ConfigDataHolderImpl"),
                variable(ASTORE, 2), variable(ALOAD, 2), variable(ALOAD, 1)))) return false;
        if (explicit && !member(INVOKESTATIC, "java/lang/String", "valueOf",
                "(Ljava/lang/Object;)Ljava/lang/String;").test(a[8])) return false;
        if (!view.matches(i, List.of(
                concat(explicit ? "(Ljava/lang/String;)Ljava/lang/String;" : "(Ljava/lang/Class;)Ljava/lang/String;",
                        "No config holder available for type \1"),
                member(INVOKESTATIC, "java/util/Objects", "requireNonNull",
                        "(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;"),
                opcode(POP), variable(ALOAD, 2), opcode(ARETURN)))) return false;
        if (apply) {
            var found = new LabelNode();
            var guard = new InsnList();
            guard.add(new VarInsnNode(ALOAD, 2));
            guard.add(new JumpInsnNode(IFNONNULL, found));
            m.instructions.insertBefore(a[6], guard);
            m.instructions.insertBefore(a[i + 3], found);
        }
        return true;
    }

    private static boolean simpleId(ClassNode c) {
        var m = method(c, LOCATION, "toString", "()Ljava/lang/String;");
        if (m == null || !m.tryCatchBlocks.isEmpty()) return false;
        var view = BytecodeInstructions.of(m);
        return view.code().length == 6 && view.matches(0, List.of(
                variable(ALOAD, 0), member(GETFIELD, LOCATION, "f_135804_", "Ljava/lang/String;"),
                variable(ALOAD, 0), member(GETFIELD, LOCATION, "f_135805_", "Ljava/lang/String;"),
                concat("(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", "\1:\1"), opcode(ARETURN)));
    }

    private static boolean book(ClassNode c, boolean apply) {
        var m = method(c, BOOK, "advancementsEnabled", "()Z");
        if (m == null || !m.tryCatchBlocks.isEmpty()) return false;
        var view = BytecodeInstructions.of(m);
        var a = view.code();
        var get = member(INVOKESTATIC, "vazkii/patchouli/common/base/PatchouliConfig", "get", "()L" + ACCESS + ";");
        if (a.length != 14 || !view.matches(0, List.of(get, member(INVOKEINTERFACE, ACCESS, "disableAdvancementLocking", "()Z"),
                opcode(IFNE))) || !view.matches(3, List.of(
                get, member(INVOKEINTERFACE, ACCESS, "noAdvancementBooks", "()Ljava/util/List;"),
                variable(ALOAD, 0), member(GETFIELD, BOOK, "id", "L" + LOCATION + ";"),
                member(INVOKEVIRTUAL, LOCATION, "toString", "()Ljava/lang/String;"),
                member(INVOKEINTERFACE, "java/util/List", "contains", "(Ljava/lang/Object;)Z"),
                opcode(IFNE))) || !view.matches(10, List.of(opcode(ICONST_1), opcode(GOTO)))
                || !view.jumpsTo(2, 12) || !view.jumpsTo(9, 12) || !view.jumpsTo(11, 13)
                || a[12].getOpcode() != ICONST_0 || a[13].getOpcode() != IRETURN) return false;
        if (apply) {
            var normal = new LabelNode();
            var guard = new InsnList();
            guard.add(new InsnNode(DUP2));
            guard.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/BookExceptions",
                    "canSkipLookup", "(Ljava/util/List;L" + LOCATION + ";)Z", false));
            guard.add(new JumpInsnNode(IFEQ, normal));
            guard.add(new InsnNode(POP2));
            guard.add(new InsnNode(ICONST_1));
            guard.add(new InsnNode(IRETURN));
            guard.add(normal);
            m.instructions.insertBefore(a[7], guard);
            m.maxStack = Math.max(4, m.maxStack);
        }
        return true;
    }

    private static boolean message(ClassNode c, boolean apply) {
        var m = method(c, PROVIDER, "getMessage", "(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;");
        if (m == null || m.tryCatchBlocks.size() != 1) return false;
        var view = BytecodeInstructions.of(m);
        var a = view.code();
        var handler = m.tryCatchBlocks.get(0);
        if (a.length != 29 || !"java/util/MissingResourceException".equals(handler.type)
                || !Integer.valueOf(8).equals(view.labels().get(handler.start))
                || !Integer.valueOf(12).equals(view.labels().get(handler.end))
                || !Integer.valueOf(13).equals(view.labels().get(handler.handler))
                || !view.matches(8, List.of(variable(ALOAD, 5), variable(ALOAD, 1),
                member(INVOKEVIRTUAL, "java/util/ResourceBundle", "getString", "(Ljava/lang/String;)Ljava/lang/String;"),
                variable(ASTORE, 6))) || !view.jumpsTo(12, 20) || a[12].getOpcode() != GOTO
                || !view.matches(20, List.of(n -> n instanceof TypeInsnNode type && type.getOpcode() == NEW
                        && type.desc.equals("java/text/MessageFormat"), opcode(DUP), variable(ALOAD, 6),
                member(INVOKESPECIAL, "java/text/MessageFormat", "<init>", "(Ljava/lang/String;)V"),
                variable(ASTORE, 7), variable(ALOAD, 7), variable(ALOAD, 2),
                member(INVOKEVIRTUAL, "java/text/MessageFormat", "format", "(Ljava/lang/Object;)Ljava/lang/String;"),
                opcode(ARETURN)))) return false;
        if (apply) {
            var normal = new LabelNode();
            var guard = new InsnList();
            guard.add(new VarInsnNode(ALOAD, 2));
            guard.add(new JumpInsnNode(IFNONNULL, normal));
            guard.add(new LdcInsnNode("params.omit.non.js.object.warning"));
            guard.add(new VarInsnNode(ALOAD, 1));
            guard.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/String", "equals", "(Ljava/lang/Object;)Z", false));
            guard.add(new JumpInsnNode(IFEQ, normal));
            guard.add(new LdcInsnNode("true"));
            guard.add(new VarInsnNode(ALOAD, 6));
            guard.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/String", "equals", "(Ljava/lang/Object;)Z", false));
            guard.add(new JumpInsnNode(IFEQ, normal));
            // MessageFormat reads this locale even on its first, literal-only invocation.
            guard.add(new FieldInsnNode(GETSTATIC, "java/util/Locale$Category", "FORMAT", "Ljava/util/Locale$Category;"));
            guard.add(new MethodInsnNode(INVOKESTATIC, "java/util/Locale", "getDefault",
                    "(Ljava/util/Locale$Category;)Ljava/util/Locale;", false));
            guard.add(new InsnNode(POP));
            guard.add(new TypeInsnNode(NEW, "java/lang/String"));
            guard.add(new InsnNode(DUP));
            guard.add(new VarInsnNode(ALOAD, 6));
            guard.add(new MethodInsnNode(INVOKESPECIAL, "java/lang/String", "<init>", "(Ljava/lang/String;)V", false));
            guard.add(new InsnNode(ARETURN));
            guard.add(normal);
            m.instructions.insertBefore(a[20], guard);
        }
        return true;
    }
}
