package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageIngredientPatches {
    private StorageIngredientPatches() {}

    private static final String LEGACY = "mezz.jei.gui.overlay.";
    private static final String MODERN = LEGACY + "ingredients.";
    private static final String DRAW = "(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/gui/GuiGraphics;II)V";
    private static final String HIGHLIGHT = "(Lnet/minecraft/client/Minecraft;II)Ljava/util/Optional;";
    private static final String HELPERS = "io/github/stannummc/stannum/compat/storage/StorageCollections";

    static MixinModule module(boolean legacy) {
        String pkg = legacy ? LEGACY : MODERN;
        String id = legacy ? "jei_legacy_search" : "jei_search";
        return MixinModule.forMod(id, "jei", "JEI Ingredient Search", "jei")
                .anchors(pkg + "IngredientGrid")
                .optInPatch(legacy ? "LegacyIngredientSearchMixin" : "IngredientSearchMixin", "stannum.jeiIngredientSearch",
                        p -> original(method(p.findClass(pkg + "IngredientListRenderer"),
                                        "getSlots", "()Ljava/util/stream/Stream;"),
                                legacy ? "866ed578273ab05ba0562fb2" : "f792c8bb864a55f3ba88f344")
                                && GRID.matches(p, pkg + "IngredientGrid"), n -> GRID.edit(n, true)).build();
    }

    static final Edit GRID = (target, apply) -> {
        boolean legacy = target.name.equals((LEGACY + "IngredientGrid").replace('.', '/'));
        boolean neo = target.version >= V21;
        var hover = method(target, legacy ? "draw" : "getHighlightedSlot", legacy ? DRAW : HIGHLIGHT);
        var tips = method(target, "drawTooltips", DRAW);
        if (!original(hover, legacy ? "2688c26a3920442c8c92a5a9" : neo ? "9b1080d5eabc40aff87e5799" : "856bce379b54dedfb5cb23ea")
                || !original(tips, legacy ? "c7261543ae24d47de82d1e82" : neo ? "c6727dabf8f4aa25488494c7" : "205a17085603ff88b4c45562")) return false;
        if (apply) {
            // Retain JEI's getSlots() (including blocked slots), focus handling and mouse tests.
            // Raw lists exposed to extensions are never inspected or cached here.
            combineFilters(hover, legacy ? 27 : 30);
            if (legacy) combineFilters(tips, 29);
            else {
                var code = BytecodeInstructions.of(tips).code();
                tips.instructions.set(code[neo ? 59 : 58], new MethodInsnNode(INVOKESTATIC, HELPERS, "present",
                        "(Ljava/util/stream/Stream;Ljava/util/function/Function;)Ljava/util/stream/Stream;", false));
            }
        }
        return true;
    };

    private static void combineFilters(MethodNode draw, int filter) {
        var code = BytecodeInstructions.of(draw).code();
        draw.instructions.remove(code[filter]);
        draw.instructions.set(code[filter + 2], new MethodInsnNode(INVOKESTATIC, HELPERS, "firstSlot",
                "(Ljava/util/stream/Stream;Ljava/util/function/Predicate;Ljava/util/function/Predicate;)Ljava/util/Optional;", false));
        draw.instructions.remove(code[filter + 3]);
        draw.maxStack = Math.max(3, draw.maxStack);
    }
}
