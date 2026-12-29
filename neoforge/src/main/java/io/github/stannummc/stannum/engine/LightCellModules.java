package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;

final class LightCellModules {
    private static final String STATE = "io/github/stannummc/stannum/compat/LightIndexState";
    private static final String FIELD = "stannum$lightIndexState";
    private static final String OFFSETS = "[Lnet/minecraft/core/Vec3i;";

    private LightCellModules() {}

    static MixinModule module() {
        var engine = new RenderTarget("dev.lambdaurora.lambdynlights.engine.DynamicLightingEngine", LightCellModules::resolve);
        return MixinModule.forMod("lambdynlights_empty", "lambdynlights", "LambDynamicLights empty cells", "lambdynlights")
                .anchors(engine.owner())
                .optInPatch("EmptyLightCellsMixin", "stannum.emptyLightCells", engine::matches, engine::patch)
                .build();
    }

    private static Runnable resolve(ClassNode node) {
        if (!RenderWorkModules.body(node, "<init>,resetSize,resize,computeSpatialLookup,computeSpatialEntries,getDynamicLightLevel,hashCell",
                "1e88c9c1a8fd75a2e0bbbb94c96fd412af24299b1346ddf1ed38125ff3a43b50")) return null;
        return () -> {
            node.fields.add(new FieldNode(ACC_PRIVATE | ACC_FINAL | ACC_SYNTHETIC, FIELD, "L" + STATE + ";", null, null));
            for (var method : node.methods) {
                switch (method.name) {
                    case "<init>" -> {
                        for (var op : method.instructions.toArray()) if (op.getOpcode() == RETURN) {
                            var code = new InsnList();
                            code.add(new VarInsnNode(ALOAD, 0));
                            code.add(new TypeInsnNode(NEW, STATE));
                            code.add(new InsnNode(DUP));
                            code.add(new MethodInsnNode(INVOKESPECIAL, STATE, "<init>", "()V", false));
                            code.add(new FieldInsnNode(PUTFIELD, node.name, FIELD, "L" + STATE + ";"));
                            method.instructions.insertBefore(op, code);
                        }
                        method.maxStack = Math.max(3, method.maxStack);
                    }
                    case "computeSpatialLookup" -> {
                        method.instructions.insert(mark(node, "begin"));
                        for (var op : method.instructions.toArray()) if (op.getOpcode() == RETURN) {
                            var finish = state(node);
                            read(finish, node, "spatialLookupEntries",
                                    "[Ldev/lambdaurora/lambdynlights/engine/lookup/SpatialLookupEntry;");
                            read(finish, node, "startIndices", "[I");
                            read(finish, node, "lastEntryCount", "I");
                            finish.add(new MethodInsnNode(INVOKEVIRTUAL, STATE, "complete", "([Ljava/lang/Object;[II)V", false));
                            method.instructions.insertBefore(op, finish);
                        }
                        method.maxStack = Math.max(4, method.maxStack);
                    }
                    case "resetSize" -> method.instructions.insert(mark(node, "reset"));
                    case "getDynamicLightLevel" -> {
                        // Preserve mode and all position reads before selecting the offsets for this call.
                        var offsets = BytecodeInstructions.of(method).code()[25];
                        var check = state(node);
                        check.add(new MethodInsnNode(INVOKESTATIC, STATE, "offsets",
                                "(" + OFFSETS + "L" + STATE + ";)" + OFFSETS, false));
                        method.instructions.insert(offsets, check);
                    }
                }
            }
        };
    }

    private static InsnList state(ClassNode node) {
        var code = new InsnList();
        read(code, node, FIELD, "L" + STATE + ";");
        return code;
    }

    private static InsnList mark(ClassNode node, String operation) {
        var code = state(node);
        code.add(new MethodInsnNode(INVOKEVIRTUAL, STATE, operation, "()V", false));
        return code;
    }

    private static void read(InsnList code, ClassNode node, String name, String desc) {
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new FieldInsnNode(GETFIELD, node.name, name, desc));
    }
}
