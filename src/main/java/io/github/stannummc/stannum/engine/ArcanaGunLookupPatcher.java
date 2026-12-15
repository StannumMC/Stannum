package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

final class ArcanaGunLookupPatcher {
    static final String GUN_DATA = "group.taczexpands.dist.wDqHZ7qY";
    static final String ATTACHMENTS = "group.taczexpands.dist.NTXyKzz6";
    static final String GUN_SKILLS = "group.taczexpands.dist.YgNu7gPs";

    private static final String ITEM_STACK = "net/minecraft/world/item/ItemStack";
    private static final String TAG = "net/minecraft/nbt/CompoundTag";
    private static final String LOCATION = "net/minecraft/resources/ResourceLocation";
    private static final String LOCATION_TYPE = "L" + LOCATION + ";";
    private static final String STRING_TYPE = "Ljava/lang/String;";
    private static final String GUN_ID = "(L" + ITEM_STACK + ";)" + LOCATION_TYPE;
    private static final String ID_PARSER = "(" + STRING_TYPE + ")" + LOCATION_TYPE;
    private static final String LIST_LOOKUP = "(" + LOCATION_TYPE + ")Ljava/util/List;";
    private static final String KOTLIN = "kotlin/collections/CollectionsKt";
    private static final String KOTLIN_LIST = "(Ljava/lang/Iterable;)Ljava/util/List;";
    private static final String ID_CACHE = "io/github/stannummc/stannum/compat/tacz/TacZResourceIdCache";
    private static final String ATTACHMENT_LOOKUP = "io/github/stannummc/stannum/compat/arcana/ArcanaAttachmentLookup";

    private record GunIdSite(MethodNode method, MethodInsnNode parse) {}
    private record AttachmentSite(MethodNode method, MethodInsnNode flatten, MethodInsnNode distinct) {}

    private ArcanaGunLookupPatcher() {}

    static boolean matchesGunId(BytecodeProbe probe) {
        ClassNode owner = probe.findClass(GUN_DATA);
        return gunIdSite(owner, false) != null || gunIdSite(owner, true) != null;
    }

    static boolean matchesAttachments(BytecodeProbe probe) {
        return attachmentSite(probe.findClass(ATTACHMENTS)) != null;
    }

    static boolean matchesGunSkills(BytecodeProbe probe) {
        return attachmentSite(probe.findClass(GUN_SKILLS)) != null;
    }

    static int patchGunIds(ClassNode owner) {
        return patchGunId(gunIdSite(owner, false)) + patchGunId(gunIdSite(owner, true));
    }

    private static int patchGunId(GunIdSite site) {
        if (site == null) return 0;
        site.method.instructions.insertBefore(site.parse, new InsnNode(ACONST_NULL));
        site.method.instructions.set(site.parse, new MethodInsnNode(INVOKESTATIC, ID_CACHE, "parse",
                "(" + STRING_TYPE + LOCATION_TYPE + ")" + LOCATION_TYPE, false));
        site.method.maxStack = Math.max(site.method.maxStack, 2);
        return 1;
    }

    static boolean patchAttachments(ClassNode owner) {
        AttachmentSite site = attachmentSite(owner);
        if (site == null) return false;
        site.method.instructions.set(site.flatten, new MethodInsnNode(INVOKESTATIC, ATTACHMENT_LOOKUP,
                "distinctEntries", "(Ljava/lang/Iterable;)Ljava/util/Set;", false));
        // Kotlin still supplies the result, including its empty and singleton list implementations.
        site.distinct.name = "toList";
        return true;
    }

    private static GunIdSite gunIdSite(ClassNode owner, boolean display) {
        if (owner == null) return null;
        var nbtAccess = List.of(variable(ALOAD, 1), member(INVOKEVIRTUAL, ITEM_STACK, "m_41784_", "()L" + TAG + ";"),
                variable(ASTORE, 2));
        var parse = List.of(member(INVOKEVIRTUAL, TAG, "m_128461_", "(" + STRING_TYPE + ")" + STRING_TYPE),
                member(INVOKESTATIC, LOCATION, "m_135820_", ID_PARSER));
        var gunFallback = List.of(
                variable(ASTORE, 3), variable(ALOAD, 3),
                member(GETSTATIC, "com/tacz/guns/api/DefaultAssets", "EMPTY_GUN_ID", LOCATION_TYPE),
                member(INVOKESTATIC, "java/util/Objects", "requireNonNullElse",
                        "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"),
                n -> n instanceof TypeInsnNode type && type.getOpcode() == CHECKCAST && type.desc.equals(LOCATION),
                opcode(ARETURN));
        var displayFallback = List.of(opcode(POP),
                member(GETSTATIC, "com/tacz/guns/api/DefaultAssets", "DEFAULT_GUN_DISPLAY_ID", LOCATION_TYPE));
        GunIdSite site = null;
        for (MethodNode method : owner.methods) {
            if (!GUN_ID.equals(method.desc) || (method.access & ACC_STATIC) != 0) continue;
            var body = BytecodeInstructions.of(method);
            if (!body.matches(0, nbtAccess)) continue;
            for (int i = 0; i <= body.code().length - parse.size(); i++) {
                if (!body.matches(i, parse)) continue;
                boolean usesFallback = display
                        ? body.matches(i + 2, List.of(opcode(DUP), opcode(IFNONNULL)))
                        && body.matches(i + 4, displayFallback) && body.matches(i + 6, List.of(opcode(ARETURN)))
                        && body.jumpsTo(i + 3, i + 6)
                        : body.matches(i + 2, gunFallback);
                if (!usesFallback) continue;
                if (site != null) return null;
                site = new GunIdSite(method, (MethodInsnNode) body.code()[i + 1]);
            }
        }
        return site;
    }

    private static AttachmentSite attachmentSite(ClassNode owner) {
        if (owner == null) return null;
        AttachmentSite site = null;
        for (MethodNode method : owner.methods) {
            if (!LIST_LOOKUP.equals(method.desc) || (method.access & ACC_STATIC) != 0) continue;
            var body = BytecodeInstructions.of(method);
            if (!body.matches(0, List.of(
                    n -> n instanceof FieldInsnNode field && field.getOpcode() == GETSTATIC
                            && field.owner.equals(owner.name) && field.desc.equals("Ljava/util/HashMap;"),
                    member(INVOKEVIRTUAL, "java/util/HashMap", "values", "()Ljava/util/Collection;")))) continue;
            int end = body.code().length - 4;
            if (!body.matches(end, List.of(member(INVOKESTATIC, KOTLIN, "flatten", KOTLIN_LIST),
                    n -> n instanceof TypeInsnNode cast && cast.getOpcode() == CHECKCAST && cast.desc.equals("java/lang/Iterable"),
                    member(INVOKESTATIC, KOTLIN, "distinct", KOTLIN_LIST), opcode(ARETURN)))) continue;
            if (site != null) return null;
            site = new AttachmentSite(method, (MethodInsnNode) body.code()[end],
                    (MethodInsnNode) body.code()[end + 2]);
        }
        return site;
    }
}
