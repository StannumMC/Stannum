package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Map;

public final class ItemRendererFactoryProbeSmokeTest {
    private static final String BASE = "net/minecraft/client/renderer/BlockEntityWithoutLevelRenderer";
    private static final String FACTORY_DESC = "()L" + BASE + ";";
    private static final String RENDER = "sample/render/Renderer";
    private static final String RENDER_DESC = "(Lnet/minecraft/world/item/ItemStack;"
            + "Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V";
    private static final String DISPATCHER = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderDispatcher;";
    private static final String MODEL_SET = "Lnet/minecraft/client/model/geom/EntityModelSet;";
    private static final String BASE_CTOR = "(" + DISPATCHER + MODEL_SET + ")V";
    private static final String MINECRAFT = "net/minecraft/client/Minecraft";

    private ItemRendererFactoryProbeSmokeTest() {}

    public static void main(String[] args) throws Exception {
        testFactoryAndRendererShapes();
        if (args.length > 0) {
            testInstalledMods(Path.of(args[0]));
        }
        if (args.length > 1) {
            testFactory(Path.of(args[1]),
                    "io.redspace.ironsspellbooks.item.weapons.pyrium_staff.PyriumStaffClientExtensions", false);
        }
        System.out.println("PASS: structural BEWLR detection, shared renderer eligibility, and fallback paths.");
    }

    private static void testFactoryAndRendererShapes() {
        ClassNode direct = type("sample/ext/Direct", "java/lang/Object");
        direct.methods.add(allocation(FACTORY_DESC));
        ClassNode covariant = type("sample/ext/Covariant", "java/lang/Object");
        String concreteDesc = "()L" + RENDER + ";";
        covariant.methods.add(allocation(concreteDesc));
        MethodNode bridge = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_BRIDGE | Opcodes.ACC_SYNTHETIC,
                "getCustomRenderer", FACTORY_DESC, null, null);
        bridge.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        bridge.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, covariant.name,
                "getCustomRenderer", concreteDesc, false));
        bridge.instructions.add(new InsnNode(Opcodes.ARETURN));
        covariant.methods.add(bridge);

        ClassNode override = type("sample/ext/Override", covariant.name);
        MethodNode overrideGetter = getter(override.name, concreteDesc);
        override.methods.add(overrideGetter);
        ClassNode stored = type("sample/ext/Stored", "java/lang/Object");
        stored.methods.add(getter(stored.name, FACTORY_DESC));

        ClassNode renderer = type(RENDER, BASE);
        MethodNode constructor = new MethodNode(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        addMinecraftGetter(constructor, "m_167982_", DISPATCHER);
        addMinecraftGetter(constructor, "m_167973_", MODEL_SET);
        constructor.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, BASE, "<init>", BASE_CTOR, false));
        constructor.instructions.add(new InsnNode(Opcodes.RETURN));
        renderer.methods.add(constructor);
        MethodNode render = new MethodNode(Opcodes.ACC_PUBLIC, "m_108829_", RENDER_DESC, null, null);
        render.instructions.add(new InsnNode(Opcodes.RETURN));
        renderer.methods.add(render);

        Map<String, ClassNode> fixtures = Map.of(direct.name, direct, covariant.name, covariant,
                override.name, override, stored.name, stored, renderer.name, renderer);
        BytecodeProbe probe = new BytecodeProbe(name -> fixtures.get(name.replace('.', '/')));
        ItemRendererFactoryProbe.Factory factory = ItemRendererFactoryProbe.find(probe, direct.name);
        check(factory != null && ItemRendererFactoryProbe.canShare(probe, factory),
                "A renderer outside the known packages is eligible by structure");
        check(factory.equals(ItemRendererFactoryProbe.find(probe, covariant.name)),
                "A covariant factory of a different class resolves to the same renderer");
        check(ItemRendererFactoryProbe.find(probe, override.name) == null,
                "Inherited bridge must dispatch to the concrete override");
        check(ItemRendererFactoryProbe.find(probe, stored.name) == null,
                "An existing instance getter must remain authoritative");

        FieldNode field = new FieldNode(Opcodes.ACC_PRIVATE, "value", "I", null, null);
        renderer.fields.add(field);
        check(!ItemRendererFactoryProbe.canShare(probe, factory), "An instance field prevents sharing");
        renderer.fields.remove(field);
        render.instructions.insert(new InsnNode(Opcodes.POP));
        render.instructions.insert(new VarInsnNode(Opcodes.ALOAD, 0));
        check(!ItemRendererFactoryProbe.canShare(probe, factory), "A renderer using its receiver prevents sharing");
    }

    private static void testInstalledMods(Path mods) throws Exception {
        testFactory(mods.resolve("goety_cataclysm-1.20-1.6.4.jar"),
                "com.Polarice3.goety_cataclysm.common.items.GCItems$1$1", true);
        testFactory(mods.resolve("goety-2.5.49.3.jar"),
                "com.Polarice3.Goety.common.items.block.BlockISTERItem$1", false);
        testFactory(mods.resolve("ModernUI-Forge-1.20.1-3.11.1.6-universal.jar"),
                "icyllis.modernui.mc.forge.ProjectBuilderItem$1", true);
        testFactory(mods.resolve("netmusic-1.1.8-forge+mc1.20.1.jar"),
                "com.github.tartaricacid.netmusic.item.ItemMusicPlayer$1", true);
        try (URLClassLoader loader = new URLClassLoader(new URL[]{
                mods.resolve("butcher-2.7.5-forge-1.20.1.jar").toUri().toURL()}, null)) {
            check(ItemRendererFactoryProbe.find(BytecodeProbe.fromClassLoader(loader),
                    "net.mcreator.butcher.block.display.BeefMeatGrinderDisplayItem$1") == null,
                    "Butchery already returns its own stored renderer");
        }
    }

    private static void testFactory(Path jar, String extension, boolean shared) throws Exception {
        try (URLClassLoader loader = new URLClassLoader(new URL[]{jar.toUri().toURL()}, null)) {
            BytecodeProbe probe = BytecodeProbe.fromClassLoader(loader);
            ItemRendererFactoryProbe.Factory factory = ItemRendererFactoryProbe.find(probe, extension);
            check(factory != null, "Fresh factory was not recognized: " + extension);
            check(ItemRendererFactoryProbe.canShare(probe, factory) == shared,
                    "Unexpected shared decision for " + extension);
        }
    }

    private static ClassNode type(String name, String parent) {
        ClassNode type = new ClassNode();
        type.name = name;
        type.superName = parent;
        return type;
    }

    private static MethodNode getter(String owner, String descriptor) {
        MethodNode method = new MethodNode(Opcodes.ACC_PUBLIC, "getCustomRenderer", descriptor, null, null);
        method.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        method.instructions.add(new FieldInsnNode(Opcodes.GETFIELD, owner, "renderer", descriptor.substring(2)));
        method.instructions.add(new InsnNode(Opcodes.ARETURN));
        return method;
    }

    private static MethodNode allocation(String descriptor) {
        MethodNode factory = new MethodNode(Opcodes.ACC_PUBLIC, "getCustomRenderer", descriptor, null, null);
        factory.instructions.add(new TypeInsnNode(Opcodes.NEW, RENDER));
        factory.instructions.add(new InsnNode(Opcodes.DUP));
        factory.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, RENDER, "<init>", "()V", false));
        factory.instructions.add(new InsnNode(Opcodes.ARETURN));
        return factory;
    }

    private static void addMinecraftGetter(MethodNode method, String name, String descriptor) {
        method.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, MINECRAFT, "m_91087_",
                "()L" + MINECRAFT + ";", false));
        method.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, MINECRAFT, name, "()" + descriptor, false));
    }

    private static void check(boolean value, String message) {
        if (!value) {
            throw new AssertionError(message);
        }
    }
}
