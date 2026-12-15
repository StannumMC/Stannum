package io.github.stannummc.stannum.engine.render;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.block.model.ItemModelGenerator;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.resources.metadata.animation.AnimationFrame;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class ItemModelSpanPatcherSmokeTest {
    private static final String GENERATOR = ItemModelGenerator.class.getName();
    private static final ResourceLocation SPRITE = new ResourceLocation("stannum_test", "item_edges");

    public static void main(String[] args) throws Exception {
        ClassNode changed = readGenerator(0);
        changed.methods.stream().filter(method -> method.name.equals("m_246249_")).findFirst().orElseThrow()
                .instructions.iterator().forEachRemaining(insn -> {
                    if (insn instanceof MethodInsnNode call && call.name.equals("m_111665_")) call.name = "anotherSpanMethod";
                });
        check(!ItemModelSpanPatcher.patch(changed), "A changed edge check must retain its existing scan");

        Generator vanilla = new Generator(ItemModelGenerator.class);
        Generator compact = new Generator(patchedGenerator(0));
        Generator expanded = new Generator(patchedGenerator(ClassReader.EXPAND_FRAMES));

        Random random = new Random(0x1201);
        for (int i = 0; i < 72; i++) {
            int width = 1 + random.nextInt(24);
            int height = 1 + random.nextInt(24);
            boolean animated = i % 2 == 0;
            int frames = animated ? 4 : 1;
            NativeImage image = new NativeImage(width * frames, height, true);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width * frames; x++) {
                    int alpha = i % 3 == 0 ? 0 : i % 3 == 1 ? 255 : random.nextInt(4) * 85;
                    image.m_84988_(x, y, alpha << 24 | 0xffffff);
                }
            }
            var metadata = animated ? new AnimationMetadataSection(List.of(new AnimationFrame(2),
                    new AnimationFrame(0), new AnimationFrame(2), new AnimationFrame(3)), width, height, 2, false)
                    : AnimationMetadataSection.f_119012_;
            try (SpriteContents sprite = new SpriteContents(SPRITE, new FrameSize(width, height), image, metadata)) {
                List<List<Object>> expected = vanilla.spans(sprite);
                check(compact.spans(sprite).equals(expected), "Span order or range changed for compact frames");
                check(expanded.spans(sprite).equals(expected), "Span order or range changed for expanded frames");
            }
        }

        try (var custom = new CountingSprite()) {
            List<List<Object>> expected = vanilla.spans(custom);
            int vanillaReads = custom.reads;
            custom.reads = 0;
            check(compact.spans(custom).equals(expected) && custom.reads == vanillaReads,
                    "Keep overridden transparency reads in their vanilla path");
        }
        System.out.println("PASS: item span order, directions and bounds match vanilla for 72 sprites and custom sprites");
    }

    private static ClassNode readGenerator(int flags) throws Exception {
        ClassNode node = new ClassNode();
        new ClassReader(classBytes(GENERATOR)).accept(node, flags);
        return node;
    }

    private static Class<?> patchedGenerator(int flags) throws Exception {
        ClassNode node = readGenerator(flags);
        check(ItemModelSpanPatcher.patch(node), "Expected the Forge 1.20.1 method to match");
        check(!ItemModelSpanPatcher.patch(node), "A patched frame scan should not match again");
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        byte[] patched = writer.toByteArray();
        return new ClassLoader(ItemModelSpanPatcherSmokeTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (!name.equals(GENERATOR) && !name.startsWith(GENERATOR + "$")) return super.loadClass(name, resolve);
                Class<?> type = findLoadedClass(name);
                if (type == null) {
                    try {
                        byte[] bytes = name.equals(GENERATOR) ? patched : classBytes(name);
                        type = defineClass(name, bytes, 0, bytes.length);
                    } catch (Exception failure) {
                        throw new ClassNotFoundException(name, failure);
                    }
                }
                if (resolve) resolveClass(type);
                return type;
            }
        }.loadClass(GENERATOR);
    }

    private static byte[] classBytes(String name) throws Exception {
        try (var stream = ItemModelGenerator.class.getResourceAsStream("/" + name.replace('.', '/') + ".class")) {
            return stream.readAllBytes();
        }
    }

    private static final class Generator {
        private final Object instance;
        private final Method scan;
        private final Method[] properties;

        Generator(Class<?> type) throws Exception {
            instance = type.getConstructor().newInstance();
            scan = type.getDeclaredMethod("m_247383_", SpriteContents.class);
            scan.setAccessible(true);
            Class<?> span = Class.forName(GENERATOR + "$Span", true, type.getClassLoader());
            properties = new Method[]{span.getMethod("m_111683_"), span.getMethod("m_111686_"),
                    span.getMethod("m_111687_"), span.getMethod("m_111688_")};
            for (Method method : properties) method.setAccessible(true);
        }

        List<List<Object>> spans(SpriteContents sprite) throws Exception {
            List<List<Object>> spans = new ArrayList<>();
            for (Object span : (List<?>) scan.invoke(instance, sprite)) {
                spans.add(List.of(((Enum<?>) properties[0].invoke(span)).name(), properties[1].invoke(span),
                        properties[2].invoke(span), properties[3].invoke(span)));
            }
            return spans;
        }
    }

    private static final class CountingSprite extends SpriteContents {
        int reads;

        CountingSprite() {
            super(SPRITE, new FrameSize(4, 4), new NativeImage(4, 4, true), AnimationMetadataSection.f_119012_);
        }

        @Override
        public boolean m_245970_(int frame, int x, int y) {
            reads++;
            return (x + y) % 2 == 0;
        }
    }

    private static void check(boolean condition, String details) {
        if (!condition) throw new AssertionError(details);
    }
}
