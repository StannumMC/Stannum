package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageColonyPatches {
    private StorageColonyPatches() {}

    private static final String BASE = "com.minecolonies.core.";
    private static final String COLONY = BASE + "colony.Colony";
    private static final String CITIZENS = BASE + "colony.managers.CitizenManager";
    private static final String HAPPINESS = BASE + "entity.citizen.citizenhandlers.CitizenHappinessHandler";
    private static final String LOOKUP = BASE + "entity.pathfinding.world.CachingBlockLookup";
    private static final String BRIDGE = "io/github/stannummc/stannum/compat/storage/ColonyPopulation";
    private static final String GUARD = "stannum$canCountCitizens";
    private static final String SERVER = "net/minecraft/server/MinecraftServer";

    static MixinModule module() {
        return MixinModule.forMod("minecolonies", "minecolonies", "MineColonies", "minecolonies")
                .anchors(COLONY, LOOKUP)
                .serverPatch("PopulationSourceMixin", "stannum.colonyPopulation",
                        p -> source(p) && (OVERALL.matches(p, COLONY) || SOCIAL.matches(p, HAPPINESS)),
                        n -> SOURCE.edit(n, true))
                .serverPatch("ColonyPopulationMixin", "stannum.colonyPopulation",
                        p -> source(p) && OVERALL.matches(p, COLONY), n -> OVERALL.edit(n, true))
                .serverPatch("SocialPopulationMixin", "stannum.colonyPopulation",
                        p -> source(p) && SOCIAL.matches(p, HAPPINESS), n -> SOCIAL.edit(n, true))
                .serverPatch("PathCacheShiftMixin", "stannum.colonyPathCache",
                        p -> SHIFT.matches(p, LOOKUP), n -> SHIFT.edit(n, true)).build();
    }

    static String hooks(boolean neo) {
        return (neo ? "net/neoforged/neoforge" : "net/minecraftforge") + "/server/ServerLifecycleHooks";
    }

    private static boolean source(BytecodeProbe p) {
        if (!SOURCE.matches(p, CITIZENS)) return false;
        boolean neo = p.findClass(CITIZENS).version >= V21;
        return p.hasMethod(hooks(neo).replace('/', '.'), "getCurrentServer", "()L" + SERVER + ";")
                && p.hasMethod("net.minecraft.util.thread.BlockableEventLoop", neo ? "isSameThread" : "m_18695_", "()Z")
                && p.hasMethod("com.minecolonies.api.colony.managers.interfaces.ICitizenManager",
                        "getCurrentCitizenCount", "()I");
    }

    static final Edit SOURCE = (target, apply) -> {
        if (!original(method(target, "getCitizens", "()Ljava/util/List;"), "cc8098b99e9965c078852ee3")
                || !original(method(target, "getCurrentCitizenCount", "()I"), "ae0239898f9e1688f3abc9f6")
                || !original(method(target, "<init>", "(Lcom/minecolonies/core/colony/Colony;)V"),
                        "932addf763235c6b4c34f035")
                || method(target, GUARD, "()Z") != null || target.interfaces.contains(BRIDGE)
                || target.fields.stream().noneMatch(f -> f.name.equals("citizens") && f.desc.equals("Ljava/util/Map;")
                && (f.access & (ACC_PRIVATE | ACC_STATIC | ACC_FINAL)) == (ACC_PRIVATE | ACC_FINAL))) return false;
        if (apply) {
            boolean neo = target.version >= V21;
            var guard = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, GUARD, "()Z", null, null);
            var check = guard.instructions;
            var unavailable = new LabelNode();
            check.add(new VarInsnNode(ALOAD, 0));
            check.add(new FieldInsnNode(GETFIELD, target.name, "citizens", "Ljava/util/Map;"));
            check.add(new VarInsnNode(ASTORE, 1));
            check.add(new VarInsnNode(ALOAD, 1));
            check.add(new JumpInsnNode(IFNULL, unavailable));
            check.add(new VarInsnNode(ALOAD, 1));
            check.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
            check.add(new LdcInsnNode(Type.getType("Ljava/util/HashMap;")));
            check.add(new JumpInsnNode(IF_ACMPNE, unavailable));
            check.add(new MethodInsnNode(INVOKESTATIC, hooks(neo), "getCurrentServer", "()L" + SERVER + ";", false));
            check.add(new VarInsnNode(ASTORE, 1));
            check.add(new VarInsnNode(ALOAD, 1));
            check.add(new JumpInsnNode(IFNULL, unavailable));
            check.add(new VarInsnNode(ALOAD, 1));
            check.add(new MethodInsnNode(INVOKEVIRTUAL, SERVER, neo ? "isSameThread" : "m_18695_", "()Z", false));
            check.add(new InsnNode(IRETURN));
            check.add(unavailable);
            check.add(new InsnNode(ICONST_0));
            check.add(new InsnNode(IRETURN));
            guard.visitMaxs(2, 2);
            target.methods.add(guard);
            target.interfaces.add(BRIDGE);
        }
        return true;
    };

    static final Edit OVERALL = (target, apply) -> {
        var overall = method(target, "getOverallHappiness", "()D");
        if (!original(overall, "a29fafcba36496e979247011")) return false;
        if (apply) {
            // Re-read after all happiness callbacks. The roster may have changed during iteration.
            count(overall, 34);
            count(overall, 2);
        }
        return true;
    };

    static final Edit SOCIAL = (target, apply) -> {
        var social = method(target, "getSocialModifier", "(Lcom/minecolonies/api/colony/IColony;)D");
        if (!original(social, "7d1db70a2973a5d64d7f4fb1")) return false;
        if (apply) count(social, 2);
        return true;
    };

    private static void count(MethodNode method, int offset) {
        var code = BytecodeInstructions.of(method).code();
        var original = new LabelNode();
        var measured = new LabelNode();
        var fast = new InsnList();
        fast.add(new InsnNode(DUP));
        fast.add(new TypeInsnNode(INSTANCEOF, BRIDGE));
        fast.add(new JumpInsnNode(IFEQ, original));
        fast.add(new InsnNode(DUP));
        fast.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
        fast.add(new LdcInsnNode(Type.getObjectType(CITIZENS.replace('.', '/'))));
        fast.add(new JumpInsnNode(IF_ACMPNE, original));
        fast.add(new InsnNode(DUP));
        fast.add(new TypeInsnNode(CHECKCAST, BRIDGE));
        fast.add(new MethodInsnNode(INVOKEINTERFACE, BRIDGE, GUARD, "()Z", true));
        fast.add(new JumpInsnNode(IFEQ, original));
        fast.add(new MethodInsnNode(INVOKEINTERFACE, ((MethodInsnNode) code[offset]).owner,
                "getCurrentCitizenCount", "()I", true));
        fast.add(new JumpInsnNode(GOTO, measured));
        fast.add(original);
        method.instructions.insertBefore(code[offset], fast);
        method.instructions.insert(code[offset + 1], measured);
        method.maxStack = Math.max(5, method.maxStack);
    }

    static final Edit SHIFT = (target, apply) -> {
        var reset = method(target, "resetToNextPos", "(III)V");
        if (!original(reset, "fdce408b2246f32bb4c8119c")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(reset).code();
            var original = new LabelNode();
            var fast = new InsnList();
            fast.add(new VarInsnNode(ALOAD, 0));
            fast.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
            fast.add(new LdcInsnNode(Type.getObjectType(target.name)));
            fast.add(new JumpInsnNode(IF_ACMPNE, original));
            for (int i : new int[]{51, 52, 133, 134}) fast.add(code[i].clone(null));
            for (int i = 4; i <= 6; i++) fast.add(new VarInsnNode(ILOAD, i));
            fast.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/storage/PathCacheShift",
                    "move", "([Ljava/lang/Object;[Ljava/lang/Object;III)Z", false));
            fast.add(new JumpInsnNode(IFNE, ((JumpInsnNode) code[54]).label));
            fast.add(original);
            // Enter only the near-move branch. Original swaps and center updates remain shared.
            reset.instructions.insertBefore(code[48], fast);
            reset.maxStack = Math.max(5, reset.maxStack);
        }
        return true;
    };
}
