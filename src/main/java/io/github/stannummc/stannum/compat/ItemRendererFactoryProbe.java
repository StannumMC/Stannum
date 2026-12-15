package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

/** Recognizes fresh BEWLR factories and renderer bodies that are independent of their instance. */
final class ItemRendererFactoryProbe {
    private static final String BASE = "net/minecraft/client/renderer/BlockEntityWithoutLevelRenderer";
    private static final String MINECRAFT = "net/minecraft/client/Minecraft";
    private static final String FACTORY = "getCustomRenderer";
    private static final String FACTORY_DESC = "()L" + BASE + ";";
    private static final String DISPATCHER = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderDispatcher;";
    private static final String MODEL_SET = "Lnet/minecraft/client/model/geom/EntityModelSet;";
    private static final String ITEM_RENDERER = "Lnet/minecraft/client/renderer/entity/ItemRenderer;";
    private static final String BASE_CTOR = "(" + DISPATCHER + MODEL_SET + ")V";
    private static final String RENDER_DESC = "(Lnet/minecraft/world/item/ItemStack;"
            + "Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V";

    record Factory(String renderer, String constructor) {}

    private ItemRendererFactoryProbe() {}

    static Factory find(BytecodeProbe probe, String owner) {
        ClassNode node = probe.findClass(owner);
        while (node != null && !node.name.equals("java/lang/Object")) {
            MethodNode factory = method(node, FACTORY, FACTORY_DESC);
            if (factory != null) {
                if ((factory.access & Opcodes.ACC_BRIDGE) != 0) {
                    AbstractInsnNode[] bridge = code(factory);
                    if (bridge.length != 3 || !local(bridge[0], Opcodes.ALOAD, 0)
                            || !(bridge[1] instanceof MethodInsnNode body)
                            || !call(body, Opcodes.INVOKEVIRTUAL, node.name, FACTORY, body.desc)
                            || !body.desc.startsWith("()L") || body.desc.equals(FACTORY_DESC)
                            || bridge[2].getOpcode() != Opcodes.ARETURN) {
                        return null;
                    }
                    factory = virtualMethod(probe, owner, FACTORY, body.desc);
                }
                return freshFactory(code(factory));
            }
            node = probe.findClass(node.superName);
        }
        return null;
    }

    private static MethodNode virtualMethod(BytecodeProbe probe, String owner, String name, String descriptor) {
        for (ClassNode node = probe.findClass(owner); node != null; node = probe.findClass(node.superName)) {
            MethodNode method = method(node, name, descriptor);
            if (method != null) {
                return method;
            }
        }
        return null;
    }

    private static Factory freshFactory(AbstractInsnNode[] code) {
        int start = code.length >= 2 && minecraft(code[0]) && local(code[1], Opcodes.ASTORE, 1) ? 2 : 0;
        if (code.length < start + 4 || !(code[start] instanceof TypeInsnNode allocation)
                || allocation.getOpcode() != Opcodes.NEW || code[start + 1].getOpcode() != Opcodes.DUP
                || !(code[code.length - 2] instanceof MethodInsnNode init)
                || !call(init, Opcodes.INVOKESPECIAL, allocation.desc, "<init>", init.desc)
                || code[code.length - 1].getOpcode() != Opcodes.ARETURN) {
            return null;
        }
        int index = start + 2;
        for (Type argument : Type.getArgumentTypes(init.desc)) {
            if (index >= code.length - 2) {
                return null;
            }
            String type = argument.getDescriptor();
            if (index + 1 < code.length - 2 && (minecraft(code[index])
                    || start == 2 && local(code[index], Opcodes.ALOAD, 1))
                    && minecraftComponent(code[index + 1], type)) {
                index += 2;
            } else if ("Ljava/lang/String;".equals(type) && code[index] instanceof LdcInsnNode constant
                    && constant.cst instanceof String) {
                index++;
            } else {
                return null;
            }
        }
        return index == code.length - 2 ? new Factory(allocation.desc, init.desc) : null;
    }

    static boolean canShare(BytecodeProbe probe, Factory factory) {
        ClassNode renderer = probe.findClass(factory.renderer());
        if (renderer == null || !BASE.equals(renderer.superName)
                || renderer.fields.stream().anyMatch(field -> (field.access & Opcodes.ACC_STATIC) == 0)) {
            return false;
        }
        AbstractInsnNode[] constructor = code(method(renderer, "<init>", factory.constructor()));
        if (!plainConstructor(constructor, factory.constructor())) {
            return false;
        }
        MethodNode render = method(renderer, "m_108829_", RENDER_DESC);
        if (render == null || (render.access & Opcodes.ACC_PUBLIC) == 0
                || (render.access & (Opcodes.ACC_STATIC | Opcodes.ACC_NATIVE | Opcodes.ACC_ABSTRACT
                        | Opcodes.ACC_SYNCHRONIZED)) != 0) {
            return false;
        }
        // Rendering must never observe the reusable receiver, including inherited vanilla fields.
        for (AbstractInsnNode instruction : render.instructions) {
            if (local(instruction, Opcodes.ALOAD, 0)) {
                return false;
            }
        }
        return true;
    }

    private static boolean plainConstructor(AbstractInsnNode[] code, String descriptor) {
        if (code.length < 3 || !local(code[0], Opcodes.ALOAD, 0)
                || !call(code[code.length - 2], Opcodes.INVOKESPECIAL, BASE, "<init>", BASE_CTOR)
                || code[code.length - 1].getOpcode() != Opcodes.RETURN) {
            return false;
        }
        return BASE_CTOR.equals(descriptor) && code.length == 5
                && local(code[1], Opcodes.ALOAD, 1) && local(code[2], Opcodes.ALOAD, 2)
                || "()V".equals(descriptor) && code.length == 7
                && minecraft(code[1]) && minecraftComponent(code[2], DISPATCHER)
                && minecraft(code[3]) && minecraftComponent(code[4], MODEL_SET);
    }

    private static MethodNode method(ClassNode owner, String name, String descriptor) {
        for (MethodNode method : owner.methods) {
            if (method.name.equals(name) && method.desc.equals(descriptor)) {
                return method;
            }
        }
        return null;
    }

    private static AbstractInsnNode[] code(MethodNode method) {
        if (method == null || (method.access & Opcodes.ACC_SYNCHRONIZED) != 0
                || method.tryCatchBlocks != null && !method.tryCatchBlocks.isEmpty()) {
            return new AbstractInsnNode[0];
        }
        return BytecodeInstructions.of(method).code();
    }

    private static boolean minecraft(AbstractInsnNode node) {
        return call(node, Opcodes.INVOKESTATIC, MINECRAFT, "m_91087_", "()L" + MINECRAFT + ";");
    }

    private static boolean minecraftComponent(AbstractInsnNode node, String descriptor) {
        String method = switch (descriptor) {
            case DISPATCHER -> "m_167982_";
            case MODEL_SET -> "m_167973_";
            case ITEM_RENDERER -> "m_91291_";
            default -> null;
        };
        return method != null && call(node, Opcodes.INVOKEVIRTUAL, MINECRAFT, method, "()" + descriptor);
    }

    private static boolean local(AbstractInsnNode node, int opcode, int slot) {
        return node instanceof VarInsnNode variable && variable.getOpcode() == opcode && variable.var == slot;
    }

    private static boolean call(AbstractInsnNode node, int opcode, String owner, String name, String desc) {
        return node instanceof MethodInsnNode call && call.getOpcode() == opcode && owner.equals(call.owner)
                && name.equals(call.name) && desc.equals(call.desc);
    }
}
