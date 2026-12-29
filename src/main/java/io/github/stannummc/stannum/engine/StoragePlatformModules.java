package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StoragePlatformModules {
    private StoragePlatformModules() {}

    static final String FILTER = StorageFilterPatch.FORGE_FILTER;

    private static final String ROOT = "net/blay09/mods/cookingforblockheads/";
    private static final String COOKING = (ROOT + "registry/CookingRegistry").replace('/', '.');
    private static final String SOURCE = (ROOT + "api/SourceItem").replace('/', '.');
    private static final String PROVIDER = "L" + ROOT + "api/capability/IKitchenItemProvider;";

    static List<MixinModule> all() {
        return List.of(StorageApotheosisPatch.module(), StorageAttributePatch.module(false),
                StorageCellPatches.module(),
                StorageLootPatches.module(), StorageDiskPatch.module(),
                StorageChestPatch.module(), StorageIngredientPatches.module(true),
                MixinModule.forMod("cookingforblockheads", "cookingforblockheads",
                        "Cooking for Blockheads", "cookingforblockheads")
                .anchors(COOKING)
                .serverPatch("RecipeToolMixin", "stannum.recipeToolCandidates",
                        p -> original(method(p.findClass(SOURCE), "<init>",
                                "(" + PROVIDER + "ILnet/minecraft/world/item/ItemStack;)V"), "319178d53c9181971949c3a0")
                                && original(method(p.findClass(SOURCE), "getSourceProvider", "()" + PROVIDER),
                                        "d89acccf4ab00a46e8fc8d25")
                                && STATUS.matches(p, COOKING), n -> STATUS.edit(n, true))
                .build());
    }

    private static final Edit STATUS = (target, apply) -> {
        String desc = "(L" + ROOT + "registry/recipe/FoodIngredient;Ljava/util/List;ZZ)Ljava/util/List;";
        String helper = "stannum$statusCandidates";
        var find = method(target, "findSourceCandidates", desc);
        var status = method(target, "getRecipeStatus", "(L" + ROOT
                + "registry/recipe/FoodRecipe;Ljava/util/List;Z)L" + ROOT + "api/RecipeStatus;");
        if (method(target, helper, desc) != null || !original(find, "0febd3ca9ae6fd340a3c6d08")
                || !original(status, "5fd843abc766b8786b4b0340")
                || !original(method(target, "lambda$getRecipeStatus$3", "(L" + ROOT + "api/SourceItem;)Z"),
                        "123a107334163096078d7e91")) return false;
        if (apply) {
            // Status needs only one missing-tool placeholder. Keep the detailed menu's full list
            // and all source lookups, including later variants and the original markAsUsed call.
            var narrow = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, helper, desc, null, null);
            find.accept(narrow);
            var code = BytecodeInstructions.of(narrow).code();
            var first = new InsnList();
            first.add(new VarInsnNode(ALOAD, 5));
            first.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/List", "isEmpty", "()Z", true));
            first.add(new JumpInsnNode(IFEQ, ((JumpInsnNode) code[56]).label));
            narrow.instructions.insertBefore(code[57], first);
            target.methods.add(narrow);
            var body = BytecodeInstructions.of(status).code();
            ((MethodInsnNode) body[38]).name = helper;
            status.instructions.remove(body[46]);
            status.instructions.set(body[48], new MethodInsnNode(INVOKESTATIC,
                    "io/github/stannummc/stannum/compat/storage/RecipeSources", "allMissing",
                    "(Ljava/util/List;Ljava/util/function/Predicate;)Z", false));
        }
        return true;
    };
}
