package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageApotheosisPatch {
    private StorageApotheosisPatch() {}

    private static final String ROOT = "dev/shadowsoffire/apotheosis/client/";
    private static final String ITEM = ROOT + "AffixItemEffectRenderer";
    private static final String BEAM = ROOT + "BeamRenderer";
    private static final String TYPES = ROOT + "ApothRenderTypes";
    private static final String MARKER = "io/github/stannummc/stannum/compat/storage/ItemBeams";
    private static final String NAME = "stannum$renderItemBeam";
    private static final String ARGS = "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;"
            + "Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/resources/ResourceLocation;FFJFFIIFF";
    private static final String CACHED = ARGS + "[Ljava/lang/Object;)V";

    static MixinModule module() {
        return MixinModule.forMod("apotheosis_beams", "apotheosis", "Apotheosis Beams", "apotheosis")
                .anchors(ITEM.replace('/', '.'))
                .optInPatch("BeamTypesMixin", "stannum.apotheosisBeams",
                        StorageApotheosisPatch::supported, n -> TYPES_FOR_ITEM.edit(n, true))
                .optInPatch("ItemBeamsMixin", "stannum.apotheosisBeams",
                        StorageApotheosisPatch::supported, n -> ITEM_BEAMS.edit(n, true)).build();
    }

    private static boolean supported(BytecodeProbe p) {
        if (!TYPES_FOR_ITEM.matches(p, BEAM.replace('/', '.')) || !ITEM_BEAMS.matches(p, ITEM.replace('/', '.'))) {
            return false;
        }
        var types = p.findClass(TYPES.replace('/', '.'));
        return original(method(types, "affixBeam",
                        "(Lnet/minecraft/resources/ResourceLocation;Z)Lnet/minecraft/client/renderer/RenderType;"),
                        "d6ddb58a5532eacbf359fe65")
                && original(method(types, "<clinit>", "()V"), "cc0ca177b561ebae7a66e712")
                && types.fields.stream().anyMatch(f -> f.name.equals("BEAM") && f.desc.equals("Ljava/util/function/BiFunction;")
                        && (f.access & (ACC_PUBLIC | ACC_FINAL | ACC_STATIC)) == (ACC_PUBLIC | ACC_FINAL | ACC_STATIC))
                && original(method(p.findClass("net.minecraft.Util$11"), "apply",
                        "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"), "4b00a4c20aabe2df8648115d");
    }

    static final Edit TYPES_FOR_ITEM = (target, apply) -> {
        var draw = method(target, "renderBeaconBeam", ARGS + ")V");
        if (!original(draw, "9f167fac3ee7939be19a59e1") || target.interfaces.contains(MARKER)
                || method(target, NAME, CACHED) != null) return false;
        if (apply) {
            var cached = new MethodNode(ACC_PUBLIC | ACC_STATIC | ACC_SYNTHETIC, NAME, CACHED, null, null);
            draw.accept(cached);
            var code = BytecodeInstructions.of(cached).code();
            for (var op : code) if (op instanceof VarInsnNode v && v.var >= 14) v.var++;
            cached.localVariables = null;
            cached.parameters = null;
            cached.maxLocals++;
            cached.maxStack += 3;
            for (int i : new int[]{82, 129}) {
                var replacement = new InsnList();
                replacement.add(new VarInsnNode(ALOAD, 14));
                replacement.add(new InsnNode(i == 82 ? ICONST_0 : ICONST_2));
                replacement.add(new FieldInsnNode(GETSTATIC, TYPES, "BEAM", "Ljava/util/function/BiFunction;"));
                replacement.add(new MethodInsnNode(INVOKESTATIC, MARKER, "type",
                        "(Ljava/lang/Object;Z[Ljava/lang/Object;ILjava/util/function/BiFunction;)Ljava/lang/Object;", true));
                replacement.add(new TypeInsnNode(CHECKCAST, "net/minecraft/client/renderer/RenderType"));
                cached.instructions.insertBefore(code[i], replacement);
                cached.instructions.remove(code[i]);
            }
            target.methods.add(cached);
            target.interfaces.add(MARKER);
        }
        return true;
    };

    static final Edit ITEM_BEAMS = (target, apply) -> {
        var draw = method(target, "render", "(Lnet/neoforged/neoforge/client/event/RenderLevelStageEvent;)V");
        if (!original(draw, "e3e22cd39e9a43c1fbdfa2d8")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(draw).code();
            int cache = draw.maxLocals++;
            var start = new InsnList();
            var skip = new LabelNode();
            start.add(new InsnNode(ACONST_NULL));
            start.add(new VarInsnNode(ASTORE, cache));
            start.add(new LdcInsnNode(Type.getObjectType(MARKER)));
            start.add(new LdcInsnNode(Type.getObjectType(BEAM)));
            start.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Class", "isAssignableFrom", "(Ljava/lang/Class;)Z", false));
            start.add(new JumpInsnNode(IFEQ, skip));
            start.add(new InsnNode(ICONST_5));
            start.add(new TypeInsnNode(ANEWARRAY, "java/lang/Object"));
            start.add(new VarInsnNode(ASTORE, cache));
            start.add(skip);
            draw.instructions.insertBefore(code[188], start);
            for (int i : new int[]{211, 240, 269, 298}) {
                // If the companion method could not be installed, every original segment stays
                // intact. The cached overload still obtains each vertex buffer independently.
                var call = new InsnList();
                var fallback = new LabelNode();
                var done = new LabelNode();
                call.add(new VarInsnNode(ALOAD, cache));
                call.add(new JumpInsnNode(IFNULL, fallback));
                call.add(new VarInsnNode(ALOAD, cache));
                call.add(new MethodInsnNode(INVOKESTATIC, BEAM, NAME, CACHED, false));
                call.add(new JumpInsnNode(GOTO, done));
                call.add(fallback);
                draw.instructions.insertBefore(code[i], call);
                draw.instructions.insert(code[i], done);
            }
            draw.maxStack++;
        }
        return true;
    };
}
