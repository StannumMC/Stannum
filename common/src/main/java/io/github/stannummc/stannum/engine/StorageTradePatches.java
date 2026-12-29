package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageTradePatches {
    private StorageTradePatches() {}

    private static final String ENTRY = "jeresources.entry.AbstractVillagerEntry";
    private static final String LIST = "jeresources/collection/TradeList";
    private static final String FOCUS = "mezz/jei/api/recipe/IFocus";
    private static final String BRIDGE = "io/github/stannummc/stannum/compat/storage/TradeCounts";
    private static final String COUNT = "stannum$matchingTrades";

    static MixinModule module() {
        return MixinModule.forMod("jeresources", "jeresources", "Just Enough Resources", "jeresources")
                .anchors(ENTRY)
                .patch("TradeCountsMixin", "stannum.villagerTradeCounts", StorageTradePatches::supported,
                        n -> TRADES.edit(n, true))
                .patch("VillagerLevelsMixin", "stannum.villagerTradeCounts", StorageTradePatches::supported,
                        n -> LEVELS.edit(n, true))
                .build();
    }

    private static boolean supported(BytecodeProbe p) {
        return p.hasMethod(FOCUS.replace('/', '.'), "getRole", "()Lmezz/jei/api/recipe/RecipeIngredientRole;")
                && p.hasMethod(FOCUS.replace('/', '.'), "getTypedValue", "()Lmezz/jei/api/ingredients/ITypedIngredient;")
                && LEVELS.matches(p, ENTRY) && TRADES.matches(p, LIST.replace('/', '.'));
    }

    static final Edit TRADES = (target, apply) -> {
        boolean neo = target.version >= V21;
        var focused = method(target, "getFocusedList", "(L" + FOCUS + ";)L" + LIST + ";");
        var buy = method(target, "getSubListBuy", "(Lnet/minecraft/world/item/ItemStack;)L" + LIST + ";");
        var sell = method(target, "getSubListSell", "(Lnet/minecraft/world/item/ItemStack;)L" + LIST + ";");
        if (!"java/util/LinkedList".equals(target.superName) || target.interfaces.contains(BRIDGE)
                || method(target, COUNT, "(Ljava/lang/Object;)I") != null
                || !original(focused, "79f6b3f967b35737bbf1fba5")
                || !original(buy, "4844ad6fc3fb9c51c7881011") || !original(sell, "bb9efe1461088bb192fc6c81")
                || !original(method(target, "<init>", neo ? "(Ljeresources/entry/AbstractVillagerEntry;)V"
                        : "(Lnet/minecraft/world/entity/npc/AbstractVillager;)V"),
                        neo ? "0f665a51ec6be5e755d69187" : "d5e2aadf4f9b7d57cf4b0827")
                || !original(method(target, "lambda$getSubListSell$2", "()L" + LIST + ";"),
                        neo ? "5586164e68a01cb6e9944099" : "054549aa9ee43afd49fccba2")
                || !original(method(target, "lambda$getSubListBuy$4", "()L" + LIST + ";"),
                        neo ? "2f6710a91762d2022538368c" : "dd55eb1a54b10086e4537ebb")
                || target.methods.stream().anyMatch(m -> m.name.equals("size") || m.name.equals("stream")
                        || m.name.equals("spliterator") || m.name.equals("add"))) return false;
        if (apply) {
            var count = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, COUNT, "(Ljava/lang/Object;)I", null, null);
            focused.accept(count);
            var code = BytecodeInstructions.of(count).code();
            var cast = new InsnList();
            cast.add(new VarInsnNode(ALOAD, 1));
            cast.add(new TypeInsnNode(CHECKCAST, FOCUS));
            cast.add(new VarInsnNode(ASTORE, 1));
            count.instructions.insert(cast);
            // Null focus and unrelated roles return this.size(). For item roles count the same
            // filtered stream in full. anyMatch would suppress later predicate calls and failures.
            for (int index : new int[]{2, 24}) {
                count.instructions.insert(code[index], new MethodInsnNode(INVOKEVIRTUAL, LIST, "size", "()I", false));
            }
            for (int index : new int[]{15, 22}) {
                var filter = BytecodeInstructions.of(index == 15 ? buy : sell).code();
                var sum = new InsnList();
                sum.add(new InsnNode(SWAP));
                sum.add(filter[1].clone(null));
                sum.add(new InsnNode(SWAP));
                sum.add(filter[3].clone(null));
                sum.add(filter[4].clone(null));
                sum.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/stream/Stream", "count", "()J", true));
                sum.add(new InsnNode(L2I));
                count.instructions.insertBefore(code[index], sum);
                count.instructions.remove(code[index]);
            }
            count.instructions.set(code[3], new InsnNode(IRETURN));
            count.instructions.set(code[25], new InsnNode(IRETURN));
            target.interfaces.add(BRIDGE);
            target.methods.add(count);
        }
        return true;
    };

    static final Edit LEVELS = (target, apply) -> {
        var levels = method(target, "getPossibleLevels", "(L" + FOCUS + ";)Ljava/util/List;");
        if (!original(levels, "96542f2e1e78ea322648a407")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(levels).code();
            var fallback = new LabelNode();
            var done = new LabelNode();
            var select = new InsnList();
            select.add(new InsnNode(DUP));
            select.add(new TypeInsnNode(INSTANCEOF, BRIDGE));
            select.add(new JumpInsnNode(IFEQ, fallback));
            select.add(new InsnNode(DUP));
            select.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
            select.add(new LdcInsnNode(Type.getObjectType(LIST)));
            select.add(new JumpInsnNode(IF_ACMPNE, fallback));
            select.add(new TypeInsnNode(CHECKCAST, BRIDGE));
            select.add(code[21].clone(null));
            select.add(new MethodInsnNode(INVOKEINTERFACE, BRIDGE, COUNT, "(Ljava/lang/Object;)I", true));
            select.add(new JumpInsnNode(GOTO, done));
            select.add(fallback);
            levels.instructions.insertBefore(code[21], select);
            levels.instructions.insert(code[23], done);
            levels.maxStack = Math.max(3, levels.maxStack);
        }
        return true;
    };
}
