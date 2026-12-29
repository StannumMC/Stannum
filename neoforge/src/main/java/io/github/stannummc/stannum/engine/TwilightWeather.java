package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static org.objectweb.asm.Opcodes.*;

final class TwilightWeather {
    private static final String TARGET = "twilightforest/client/renderer/TFWeatherRenderer";

    private TwilightWeather() {}

    static MixinModule module() {
        return MixinModule.forMod("twilight_weather", "twilightforest", "Twilight Forest", "twilightforest")
                .anchors(TARGET.replace('/', '.'))
                .patch("WeatherColumnsMixin", "stannum.twilightWeather",
                        p -> edit(p.findClass(TARGET), false), c -> edit(c, true)).build();
    }

    private static MethodNode known(ClassNode c, String name, String signature) {
        for (var method : c.methods) {
            if (method.name.equals(name) && BytecodeMatch.original(method, signature)) return method;
        }
        return null;
    }

    private static boolean edit(ClassNode c, boolean apply) {
        if (c == null || !TARGET.equals(c.name)
                || known(c, "renderEffect", "e64d397f2c385fd01dc6ec40") == null) return false;
        var structure = known(c, "renderLockedStructure", "ef918979e22a68207d451196");
        var biome = known(c, "renderLockedBiome", "759cd4daf3aafcdb3246cfdb");
        if (structure == null && biome == null) return false;
        if (apply) {
            if (structure != null) {
                // Continue reading the real map on every column, even when a protection update reuses it.
                var code = BytecodeInstructions.of(structure).code();
                structure.instructions.remove(code[92]);
                structure.instructions.remove(code[94]);
                structure.instructions.set(code[95], new MethodInsnNode(INVOKESTATIC,
                        "io/github/stannummc/stannum/compat/WeatherColumnKeys", "key",
                        "(II)Lcom/mojang/datafixers/util/Pair;", false));
                reuseColor(structure);
            }
            if (biome != null) reuseColor(biome);
        }
        return true;
    }

    // All four components are written before renderEffect reads the buffer. Nested renders have their own local.
    private static void reuseColor(MethodNode method) {
        var code = method.instructions;
        int color = method.maxLocals++;
        var init = new InsnList();
        init.add(new InsnNode(ACONST_NULL));
        init.add(new VarInsnNode(ASTORE, color));
        code.insert(init);
        var a = BytecodeInstructions.of(method).code();
        for (int i = 1; i < a.length; i++) {
            if (!(a[i] instanceof IntInsnNode array) || array.getOpcode() != NEWARRAY
                    || array.operand != T_FLOAT || a[i - 1].getOpcode() != ICONST_4) continue;
            var cached = new LabelNode();
            var check = new InsnList();
            check.add(new VarInsnNode(ALOAD, color));
            check.add(new JumpInsnNode(IFNONNULL, cached));
            code.insertBefore(a[i - 1], check);
            var load = new InsnList();
            load.add(new VarInsnNode(ASTORE, color));
            load.add(cached);
            load.add(new VarInsnNode(ALOAD, color));
            code.insert(array, load);
        }
    }
}
