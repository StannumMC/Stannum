package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageRestrictionPatch {
    private StorageRestrictionPatch() {}

    private static final String WEATHER = "twilightforest.client.renderer.TFWeatherRenderer";
    private static final String RULE = "twilightforest/util/Restriction";
    private static final String ACCESS = "net.minecraft.core.RegistryAccess";
    private static final String IMMUTABLE = ACCESS + "$ImmutableRegistryAccess";
    private static final String KEY = "Lnet/minecraft/resources/ResourceKey;";
    private static final String REGISTRY = "Lnet/minecraft/core/Registry;";
    private static final String OPTIONAL = "Ljava/util/Optional;";
    private static final String INPUT = "(Lnet/minecraft/world/level/biome/Biome;Lnet/minecraft/world/entity/Entity;";
    private static final String LOCAL = "io/github/stannummc/stannum/compat/storage/RestrictionRegistries";
    private static final String BRIDGE = LOCAL + "$Bridge";
    private static final String NAME = "stannum$scanRestriction";
    private static final String DESC = INPUT + "L" + LOCAL + ";)" + OPTIONAL;

    static MixinModule module() {
        return MixinModule.forMod("twilight_biome_registries", "twilightforest", "Twilight Forest Biome Registries", "twilightforest")
                .anchors(WEATHER)
                .patch("RestrictionLookupMixin", "stannum.twilightBiomeRegistries",
                        StorageRestrictionPatch::supported, n -> RESTRICTION.edit(n, true))
                .patch("BiomeRegistryScanMixin", "stannum.twilightBiomeRegistries",
                        StorageRestrictionPatch::supported, n -> NEAR.edit(n, true)).build();
    }

    private static boolean supported(BytecodeProbe p) {
        if (!NEAR.matches(p, WEATHER) || !RESTRICTION.matches(p, RULE.replace('/', '.'))
                || !p.hasMethod("com.mojang.blaze3d.systems.RenderSystem", "isOnRenderThread", "()Z")) return false;
        var access = p.findClass(IMMUTABLE);
        var frozen = p.findClass(ACCESS + "$1FrozenAccess");
        var key = p.findClass("net.minecraft.resources.ResourceKey");
        return access != null && frozen != null && key != null
                && IMMUTABLE.replace('.', '/').equals(frozen.superName)
                && method(key, "hashCode", "()I") == null && method(key, "equals", "(Ljava/lang/Object;)Z") == null
                && access.fields.stream().anyMatch(f -> f.name.equals("registries") && f.desc.equals("Ljava/util/Map;")
                && (f.access & (ACC_PRIVATE | ACC_FINAL | ACC_STATIC)) == (ACC_PRIVATE | ACC_FINAL))
                && access.methods.stream().filter(m -> m.name.equals("<init>")).count() == 3
                && original(method(access, "<init>", "(Ljava/util/List;)V"), "319a93fa7f58fe5e585c2a1e")
                && original(method(access, "<init>", "(Ljava/util/Map;)V"), "a9a8d9703c0624910882cea6")
                && original(method(access, "<init>", "(Ljava/util/stream/Stream;)V"), "ef834f1082fe2a7c2c05a393")
                && original(method(access, "registry", "(" + KEY + ")" + OPTIONAL), "11dd02c4e9dc9e42eec38d22")
                && original(method(access, "lambda$registry$1", "(" + REGISTRY + ")" + REGISTRY),
                        "b8fb9d69c3ff81330e44f47b")
                && method(access, "registryOrThrow", "(" + KEY + ")" + REGISTRY) == null
                && original(method(p.findClass(ACCESS), "registryOrThrow", "(" + KEY + ")" + REGISTRY),
                        "5aef28b2b6b034457ec1e615")
                && frozen.methods.size() == 1
                && original(method(frozen, "<init>", "(Lnet/minecraft/core/RegistryAccess;Ljava/util/stream/Stream;)V"),
                        "45b0624ecbe05b65e4453b54");
    }

    static final Edit RESTRICTION = (target, apply) -> {
        var lookup = method(target, "getRestrictionForBiome", INPUT + ")" + OPTIONAL);
        if (!original(lookup, "b617ade28c89cff32186a0e4")
                || !original(method(target, "isBiomeSafeFor", INPUT + ")Z"), "3cc8b520dd713b7ce93c8ed1")
                || target.interfaces.contains(BRIDGE) || method(target, NAME, DESC) != null) return false;
        if (apply) {
            var local = new MethodNode(ACC_PUBLIC | ACC_STATIC | ACC_SYNTHETIC, NAME, DESC, null, null);
            lookup.accept(local);
            var code = BytecodeInstructions.of(local).code();
            for (var insn : code) if (insn instanceof VarInsnNode v && v.var >= 2) v.var++;
            // Preserve each entity.level(), registryAccess(), registry.getKey(), registry.get()
            // and advancement call. A registry may change contents or aliases during this scan.
            for (int i : new int[]{15, 25}) {
                var old = (MethodInsnNode) code[i];
                local.instructions.insertBefore(old, new VarInsnNode(ALOAD, 2));
                local.instructions.set(old, new MethodInsnNode(INVOKESTATIC, LOCAL,
                        i == 15 ? "biomes" : "restrictions",
                        "(L" + old.owner + ";" + KEY + "L" + LOCAL + ";)" + (i == 15 ? REGISTRY : OPTIONAL), false));
            }
            local.parameters = null;
            local.localVariables = null;
            local.maxLocals++;
            local.maxStack = Math.max(local.maxStack, 3);
            target.methods.add(local);
            target.interfaces.add(BRIDGE);
        }
        return true;
    };

    static final Edit NEAR = (target, apply) -> {
        var scan = method(target, "isNearLockedBiome", "(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;)Z");
        if (!original(scan, "65fb90134fd8e1cb8e726b2c")) return false;
        if (apply) {
            int local = scan.maxLocals++;
            int checked = scan.maxLocals++;
            var code = BytecodeInstructions.of(scan).code();
            var init = new InsnList();
            init.add(new InsnNode(ACONST_NULL));
            init.add(new VarInsnNode(ASTORE, local));
            init.add(new InsnNode(ICONST_0));
            init.add(new VarInsnNode(ISTORE, checked));
            scan.instructions.insert(init);
            var dispatch = new InsnList();
            var original = new LabelNode();
            var done = new LabelNode();
            dispatch.add(new VarInsnNode(ALOAD, local));
            dispatch.add(new JumpInsnNode(IFNULL, original));
            dispatch.add(new VarInsnNode(ALOAD, local));
            dispatch.add(new MethodInsnNode(INVOKESTATIC, RULE, NAME, DESC, false));
            dispatch.add(new MethodInsnNode(INVOKEVIRTUAL, "java/util/Optional", "isEmpty", "()Z", false));
            dispatch.add(new JumpInsnNode(GOTO, done));
            dispatch.add(original);
            scan.instructions.insertBefore(code[44], dispatch);
            // A lock in the very first column must not pay for a scan-local object. Only prepare
            // the two container references if the first original check actually passed.
            var prepare = new InsnList();
            prepare.add(new InsnNode(DUP));
            prepare.add(new JumpInsnNode(IFEQ, done));
            prepare.add(new VarInsnNode(ILOAD, checked));
            prepare.add(new JumpInsnNode(IFNE, done));
            prepare.add(new InsnNode(ICONST_1));
            prepare.add(new VarInsnNode(ISTORE, checked));
            prepare.add(new MethodInsnNode(INVOKESTATIC, "com/mojang/blaze3d/systems/RenderSystem",
                    "isOnRenderThread", "()Z", false));
            prepare.add(new JumpInsnNode(IFEQ, done));
            prepare.add(new LdcInsnNode(Type.getObjectType(BRIDGE)));
            prepare.add(new LdcInsnNode(Type.getObjectType(RULE)));
            prepare.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Class", "isAssignableFrom", "(Ljava/lang/Class;)Z", false));
            prepare.add(new JumpInsnNode(IFEQ, done));
            prepare.add(new TypeInsnNode(NEW, LOCAL));
            prepare.add(new InsnNode(DUP));
            prepare.add(new MethodInsnNode(INVOKESPECIAL, LOCAL, "<init>", "()V", false));
            prepare.add(new VarInsnNode(ASTORE, local));
            prepare.add(done);
            scan.instructions.insert(code[44], prepare);
        }
        return true;
    };
}
