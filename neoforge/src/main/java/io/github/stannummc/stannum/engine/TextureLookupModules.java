package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;
import static io.github.stannummc.stannum.engine.RenderTarget.method;
import static org.objectweb.asm.Opcodes.*;

final class TextureLookupModules {
    private static final String ROOT = "traben.entity_texture_features.";
    private static final String TEXTURE = "traben/entity_texture_features/features/player/ETFPlayerTexture";
    private static final String CACHE = ROOT + "utils.ETFLruCache";
    private static final String HELPER = "io/github/stannummc/stannum/compat/PlayerTextureLookup";
    private static final String USABLE = "stannum$usableTexture";

    private TextureLookupModules() {}

    static MixinModule module() {
        var target = new RenderTarget(ROOT + "features.ETFManager", TextureLookupModules::player);
        return MixinModule.forMod("etf_players", "etf", "ETF player textures", "entity_texture_features")
                .anchors(target.owner())
                .optInPatch("PlayerTextureLookupMixin", "stannum.playerTextureLookup", p -> {
                    var lru = p.findClass(CACHE);
                    return lru != null && lru.superName.equals("java/util/LinkedHashMap")
                            && lru.methods.stream().noneMatch(m -> m.name.equals("getOrDefault") || m.name.equals("containsKey"))
                            && RenderWorkModules.body(lru, "<init>,get",
                            "98237ff5de39ecc097031280ed58d46bc2bc2a7fda7808188b86eb678603ce93")
                            && MixinModules.matchesBody(p, TEXTURE.replace('/', '.') + "$Key", "<init>,hashCode,equals",
                            "ea10da59603a16c6a5893d679fd17c81adc6b224924053d3eb324b35a028c2e9")
                            && target.matches(p);
                }, target::patch)
                .build();
    }

    private static Runnable player(ClassNode node) {
        if (!RenderWorkModules.body(node, "getPlayerTexture,getUsablePlayerTexture",
                "23bbe04b14b56eb61bac225d438012c706ad0b077663bfff6bba9904a8a9a7cd")
                || node.methods.stream().anyMatch(m -> m.name.equals(USABLE))) return null;
        var usable = method(node, "getUsablePlayerTexture", "(L" + TEXTURE + "$Key;)L" + TEXTURE + ";",
                "9a2a48c0c47922812136ea736462efbb9d6f7706364502f88a39a5dd6f5bbaf8");
        if (usable == null || (usable.access & ACC_PRIVATE) == 0) return null;
        for (var get : node.methods) {
            if (!get.name.equals("getPlayerTexture") || !get.desc.startsWith("(Ltraben/entity_texture_features/")) continue;
            return () -> {
                var check = usable(BytecodeInstructions.of(usable).code()[9]);
                node.methods.add(check);
                var code = BytecodeInstructions.of(get).code();
                var lookup = new InsnList();
                lookup.add(new LdcInsnNode(Type.getObjectType(CACHE.replace('.', '/'))));
                lookup.add(new MethodInsnNode(INVOKESTATIC, HELPER, "read",
                        "(Ljava/util/Map;Ljava/lang/Object;Ljava/lang/Class;)Ljava/lang/Object;", false));
                lookup.add(new VarInsnNode(ASTORE, 5));
                lookup.add(new VarInsnNode(ALOAD, 5));
                lookup.add(new MethodInsnNode(INVOKESTATIC, HELPER, "present", "(Ljava/lang/Object;)Z", false));
                get.instructions.insertBefore(code[35], lookup);
                get.instructions.remove(code[35]);
                get.instructions.set(code[37], new VarInsnNode(ALOAD, 5));
                get.instructions.remove(code[38]);
                get.instructions.set(code[39], new MethodInsnNode(INVOKESTATIC, node.name, USABLE, check.desc, false));
                get.maxLocals = Math.max(get.maxLocals, 6);
            };
        }
        return null;
    }

    private static MethodNode usable(AbstractInsnNode playerField) {
        var check = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, USABLE,
                "(Ljava/lang/Object;)L" + TEXTURE + ";", null, null);
        var out = check.instructions;
        var none = new LabelNode();
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new TypeInsnNode(CHECKCAST, TEXTURE));
        out.add(new VarInsnNode(ASTORE, 0));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new JumpInsnNode(IFNULL, none));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(playerField.clone(null));
        out.add(new JumpInsnNode(IFNULL, none));
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new InsnNode(ARETURN));
        out.add(none);
        out.add(new FrameNode(F_SAME, 0, null, 0, null));
        out.add(new InsnNode(ACONST_NULL));
        out.add(new InsnNode(ARETURN));
        check.maxStack = check.maxLocals = 1;
        return check;
    }
}
