package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageRecipePatches {
    private StorageRecipePatches() {}

    private static final String POT = "vectorwing.farmersdelight.common.crafting.CookingPotRecipe";
    private static final String INVENTORY = "dev.emi.emi.api.recipe.EmiPlayerInventory";
    private static final String EMI_RECIPE = "(Ldev/emi/emi/api/recipe/EmiRecipe;";

    static List<MixinModule> all() {
        return List.of(MixinModule.forMod("farmersdelight_cooking", "farmersdelight", "Farmer's Delight", "farmersdelight")
                .anchors(POT)
                .optInServerPatch("PotIngredientsMixin", "stannum.potIngredients",
                        p -> INGREDIENTS.matches(p, POT), n -> INGREDIENTS.edit(n, true))
                .build(),
                MixinModule.forMod("emi_inventory", "emi", "EMI Inventory", "emi")
                        .anchors(INVENTORY)
                        .patch("IngredientUsageMixin", "stannum.emiIngredientUsage",
                                p -> USAGE.matches(p, INVENTORY), n -> USAGE.edit(n, true))
                        .build());
    }

    private static final Edit USAGE = (target, apply) -> {
        var availability = method(target, "getCraftAvailability", EMI_RECIPE + ")Ljava/util/List;");
        var canCraft = method(target, "canCraft", EMI_RECIPE + "J)Z");
        if (!original(availability, "3ede66440bd5e300a4756b86")
                || !original(canCraft, "9a33aceff1a87532ac54d14c")) return false;
        if (apply) {
            delayMap(availability, 42);
            delayMap(canCraft, 46);
        }
        return true;
    };

    private static void delayMap(MethodNode method, int read) {
        // Allocate just before the first real getOrDefault, including its key hash and exceptions.
        var code = BytecodeInstructions.of(method).code();
        var allocate = new InsnList();
        var ready = new LabelNode();
        allocate.add(code[read].clone(null));
        allocate.add(new JumpInsnNode(IFNONNULL, ready));
        for (int i = 0; i < 4; i++) allocate.add(code[i].clone(null));
        allocate.add(ready);
        method.instructions.set(code[0], new InsnNode(ACONST_NULL));
        method.instructions.remove(code[1]);
        method.instructions.remove(code[2]);
        method.instructions.insertBefore(code[read], allocate);
    }

    private static final Edit INGREDIENTS = (target, apply) -> {
        boolean neo = target.version >= V21;
        String wrapper = neo ? "net/neoforged/neoforge/items/wrapper/RecipeWrapper" : "net/minecraftforge/items/wrapper/RecipeWrapper";
        var matches = method(target, "matches", "(L" + wrapper + ";Lnet/minecraft/world/level/Level;)Z");
        if (!original(matches, neo ? "79184401459340270e8652d1" : "2c63f87685a06e94d5972dcb")) return false;
        if (apply) {
            // Preserve read/isEmpty interleaving. Null is only a local sentinel after isEmpty()
            // returned true. A null from getItem still throws at the original check.
            var code = BytecodeInstructions.of(matches).code();
            var collect = new InsnList();
            int base = matches.maxLocals;
            matches.maxLocals += 6;
            collect.add(new InsnNode(ICONST_0));
            collect.add(new VarInsnNode(ISTORE, 4));
            for (int i = 0; i < 6; i++) {
                var present = new LabelNode();
                var saved = new LabelNode();
                collect.add(new VarInsnNode(ALOAD, 1));
                collect.add(new InsnNode(ICONST_0 + i));
                collect.add(code[13].clone(null));
                collect.add(new InsnNode(DUP));
                collect.add(code[16].clone(null));
                collect.add(new JumpInsnNode(IFEQ, present));
                collect.add(new InsnNode(POP));
                collect.add(new InsnNode(ACONST_NULL));
                collect.add(new JumpInsnNode(GOTO, saved));
                collect.add(present);
                collect.add(new IincInsnNode(4, 1));
                collect.add(saved);
                collect.add(new VarInsnNode(ASTORE, base + i));
            }
            // Emit a fresh list only when RecipeMatcher will consume it, in original slot order.
            var list = new InsnList();
            for (int i = 0; i < 4; i++) list.add(code[i].clone(null));
            for (int i = 0; i < 6; i++) {
                var empty = new LabelNode();
                list.add(new VarInsnNode(ALOAD, base + i));
                list.add(new JumpInsnNode(IFNULL, empty));
                list.add(new VarInsnNode(ALOAD, 3));
                list.add(new VarInsnNode(ALOAD, base + i));
                list.add(code[21].clone(null));
                list.add(new InsnNode(POP));
                list.add(empty);
            }
            matches.instructions.insertBefore(code[0], collect);
            for (int i = 0; i < 25; i++) matches.instructions.remove(code[i]);
            matches.instructions.insertBefore(code[30], list);
            matches.localVariables = null;
        }
        return true;
    };
}
