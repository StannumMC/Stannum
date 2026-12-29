package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import java.util.ArrayList;
import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static io.github.stannummc.stannum.engine.GameplayMixinModules.method;
import static io.github.stannummc.stannum.engine.GameplayMixinModules.type;
import static org.objectweb.asm.Opcodes.*;

/** Keeps only constant item tag keys, never a stack, holder, or test result. */
final class ItemTagPatcher {
    static final String MUGGING = "net.gamesandsuch.muggingvillagersmod.procedures.RaycastMugProcedure";
    static final String WEIGHT = "net.mcreator.butcher.procedures.ItemcarryweightProcedure";
    private static final String[] WEAPON_SUFFIXES = {"_gunswithoutroses", "_ava", "_tacz", "",
            "_shotgun_deluxe", "_createloveandwar", "_scguns", "_musketmod", "_custom"};
    private static final String[] WEIGHT_TAGS = {"forge:corpseitem", "butcher:blocks"};
    private static final String TAG = "net/minecraft/tags/TagKey";
    private static final String TAG_DESC = "L" + TAG + ";";
    private static final String ITEM_TAGS = "net/minecraft/tags/ItemTags";
    private static final String ID = "net/minecraft/resources/ResourceLocation";
    private static final String STACK = "net/minecraft/world/item/ItemStack";
    private static final String LIVING = "net/minecraft/world/entity/LivingEntity";
    private static final String REGISTRY = "Lnet/minecraft/resources/ResourceKey;";
    private static final String CREATE = "(L" + ID + ";)" + TAG_DESC;
    private static final String GET_STACK = "()L" + STACK + ";";
    private static final String EXECUTE = "(Lnet/minecraftforge/eventbus/api/Event;Lnet/minecraft/world/level/LevelAccessor;";
    private static final String FIELD = "stannum$weaponTag";

    private ItemTagPatcher() {}

    static boolean compatible(BytecodeProbe p, String name) {
        if (scan(p.findClass(name)) == null) return false;
        var create = method(p.findClass(ITEM_TAGS), "create", CREATE);
        String args = "(" + REGISTRY + "L" + ID + ";)";
        var intern = method(p.findClass(TAG), "m_203882_", args + TAG_DESC);
        if (create == null || intern == null || (create.access & ACC_STATIC) == 0 || (intern.access & ACC_STATIC) == 0) {
            return false;
        }
        var c = of(create);
        var i = of(intern);
        return c.code().length == 4 && c.matches(0, List.of(
                member(GETSTATIC, "net/minecraft/core/registries/Registries", "f_256913_", REGISTRY),
                variable(ALOAD, 0), member(INVOKESTATIC, TAG, "m_203882_", args + TAG_DESC), opcode(ARETURN)))
                && i.code().length == 9 && i.matches(0, List.of(
                member(GETSTATIC, TAG, "f_203869_", "Lcom/google/common/collect/Interner;"),
                type(NEW, TAG), opcode(DUP), variable(ALOAD, 0), variable(ALOAD, 1),
                member(INVOKESPECIAL, TAG, "<init>", args + "V"),
                member(INVOKEINTERFACE, "com/google/common/collect/Interner", "intern",
                        "(Ljava/lang/Object;)Ljava/lang/Object;"), type(CHECKCAST, TAG), opcode(ARETURN)));
    }

    private record Sites(MethodNode method, AbstractInsnNode[] code, List<Integer> starts, boolean weapons) {}

    private static Sites scan(ClassNode node) {
        if (node == null) return null;
        String name = node.name.replace('/', '.');
        boolean weapons = MUGGING.equals(name);
        if (!weapons && !WEIGHT.equals(name)) return null;
        var m = method(node, "execute", EXECUTE + (weapons ? "DDD" : "") + "Lnet/minecraft/world/entity/Entity;)V");
        if (m == null || (m.access & (ACC_PRIVATE | ACC_STATIC)) != (ACC_PRIVATE | ACC_STATIC)
                || !m.tryCatchBlocks.isEmpty() || m.maxLocals > 65533) return null;
        var body = of(m);
        var code = body.code();
        List<Integer> starts = new ArrayList<>();
        for (int at = 0; at < code.length; at++) {
            if (!member(INVOKESTATIC, ITEM_TAGS, "create", CREATE).test(code[at])) continue;
            int k = starts.size(), start = at - 4;
            if (weapons ? k >= WEAPON_SUFFIXES.length * 2 : k >= WEIGHT_TAGS.length) return null;
            String key = weapons ? "mugging_villagers_mod:muggables" + WEAPON_SUFFIXES[k / 2] : WEIGHT_TAGS[k];
            if (!body.matches(start, List.of(type(NEW, ID), opcode(DUP),
                    n -> n instanceof LdcInsnNode literal && key.equals(literal.cst),
                    member(INVOKESPECIAL, ID, "<init>", "(Ljava/lang/String;)V"),
                    member(INVOKESTATIC, ITEM_TAGS, "create", CREATE),
                    member(INVOKEVIRTUAL, STACK, "m_204117_", "(" + TAG_DESC + ")Z")))) return null;
            if (weapons) {
                if (start != 13 + 17 * k || start + 6 >= code.length
                        || !body.matches(start - 10, List.of(variable(ALOAD, 8), type(INSTANCEOF, LIVING), opcode(IFEQ)))
                        || !body.jumpsTo(start - 8, start - 1)
                        || !body.matches(start - 7, List.of(variable(ALOAD, 8), type(CHECKCAST, LIVING),
                        variable(ASTORE, 9 + k), variable(ALOAD, 9 + k),
                        member(INVOKEVIRTUAL, LIVING, k % 2 == 0 ? "m_21205_" : "m_21206_", GET_STACK), opcode(GOTO)))
                        || !body.jumpsTo(start - 2, start)
                        || !member(GETSTATIC, STACK, "f_41583_", "L" + STACK + ";").test(code[start - 1])) return null;
            } else if (!body.matches(start - 4, List.of(
                    member(INVOKEINTERFACE, "net/minecraftforge/items/IItemHandler", "getStackInSlot", "(I)L" + STACK + ";"),
                    member(INVOKEVIRTUAL, STACK, "m_41777_", GET_STACK), variable(ASTORE, 6), variable(ALOAD, 6)))) {
                return null;
            }
            starts.add(start);
        }
        if (weapons) {
            int count = starts.size();
            if (count < 14 || count % 2 != 0 || node.fields.stream().anyMatch(f -> f.name.startsWith(FIELD))
                    || node.methods.stream().anyMatch(t -> t.name.startsWith(FIELD))) return null;
            for (int k = 0; k < count; k++) {
                int branch = starts.get(k) + 6;
                if (k == count - 1 ? code[branch].getOpcode() != IFEQ
                        : code[branch].getOpcode() != IFNE || !body.jumpsTo(branch, 3 + count * 17)) return null;
            }
        } else if (starts.size() != 2) return null;
        return new Sites(m, code, starts, weapons);
    }

    static boolean patch(ClassNode node) {
        Sites sites = scan(node);
        if (sites == null) return false;
        for (int k = 0; k < sites.starts.size(); k++) {
            int start = sites.starts.get(k);
            if (sites.weapons) {
                String getter = FIELD + k / 2;
                if (k % 2 == 0) addGetter(node, getter, sites.code, start);
                sites.method.instructions.set(sites.code[start],
                        new MethodInsnNode(INVOKESTATIC, node.name, getter, "()" + TAG_DESC, false));
                for (int j = 1; j < 5; j++) sites.method.instructions.remove(sites.code[start + j]);
            } else {
                cacheInLoop(sites.method, sites.code[start], sites.code[start + 4]);
            }
        }
        return true;
    }

    // Two concurrent first reads may both enter the same interner. The returned key is immutable.
    private static void addGetter(ClassNode node, String name, AbstractInsnNode[] code, int start) {
        node.fields.add(new FieldNode(ACC_PRIVATE | ACC_STATIC | ACC_VOLATILE | ACC_SYNTHETIC, name, TAG_DESC, null, null));
        var m = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, name, "()" + TAG_DESC, null, null);
        LabelNode done = new LabelNode();
        m.instructions.add(new FieldInsnNode(GETSTATIC, node.name, name, TAG_DESC));
        m.instructions.add(new InsnNode(DUP));
        m.instructions.add(new JumpInsnNode(IFNONNULL, done));
        m.instructions.add(new InsnNode(POP));
        for (int j = 0; j < 5; j++) m.instructions.add(code[start + j].clone(null));
        m.instructions.add(new InsnNode(DUP));
        m.instructions.add(new FieldInsnNode(PUTSTATIC, node.name, name, TAG_DESC));
        m.instructions.add(done);
        m.instructions.add(new FrameNode(F_SAME1, 0, null, 1, new Object[]{TAG}));
        m.instructions.add(new InsnNode(ARETURN));
        m.maxStack = 3;
        node.methods.add(m);
    }

    // Distinct locals keep the two loops independent even when both config options are enabled.
    private static void cacheInLoop(MethodNode m, AbstractInsnNode first, AbstractInsnNode last) {
        int slot = m.maxLocals++;
        InsnList init = new InsnList();
        init.add(new InsnNode(ACONST_NULL));
        init.add(new VarInsnNode(ASTORE, slot));
        m.instructions.insert(init);
        var done = new LabelNode();
        var head = new InsnList();
        head.add(new VarInsnNode(ALOAD, slot));
        head.add(new InsnNode(DUP));
        head.add(new JumpInsnNode(IFNONNULL, done));
        head.add(new InsnNode(POP));
        m.instructions.insertBefore(first, head);
        var save = new InsnList();
        save.add(new InsnNode(DUP));
        save.add(new VarInsnNode(ASTORE, slot));
        save.add(done);
        m.instructions.insert(last, save);
    }
}
