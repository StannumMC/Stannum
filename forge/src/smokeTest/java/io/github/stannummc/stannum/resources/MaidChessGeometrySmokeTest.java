package io.github.stannummc.stannum.resources;

import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockCubeBox;
import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Quaternionf;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

public final class MaidChessGeometrySmokeTest {
    public static void main(String[] args) {
        var root = new BedrockPart();
        var child = new BedrockPart();
        child.setPos(3.25F, -1.5F, 1);
        child.xRot = 0.22F;
        child.yRot = -0.52F;
        root.addChild(child);
        child.cubes.add(new BedrockCubeBox(0, 0, 0, 2, 4, 3, 0, 0, 0, false, 32, 32));

        float[] geometry = MaidChessGeometry.capture(root);
        var pose = new PoseStack();
        pose.m_85837_(0.5, 3.25, -2.7);
        pose.m_252781_(new Quaternionf().rotateY(0.7F));
        pose.m_85841_(-0.6F, -0.8F, 1.1F);
        List<Object[]> expected = new ArrayList<>();
        List<Object[]> actual = new ArrayList<>();
        root.render(pose, record(expected), 14, 9, 0.2F, 0.8F, 0.5F, 0.6F);
        PackedTacZGeometry.render(geometry, pose.m_85850_(), record(actual), 14, 9, 0.2F, 0.8F, 0.5F, 0.6F);
        if (expected.isEmpty() || expected.size() != actual.size()) {
            throw new AssertionError("Incorrect chess quad count " + expected.size() + "/" + actual.size());
        }
        for (int i = 0; i < expected.size(); i++) {
            for (int a = 0; a < expected.get(i).length; a++) {
                var first = (Number) expected.get(i)[a];
                var second = (Number) actual.get(i)[a];
                if (Math.abs(first.doubleValue() - second.doubleValue()) > 0.00001) {
                    throw new AssertionError("Chess vertex field changed at " + i + "/" + a + ": " + first + "/" + second);
                }
            }
        }
        child.illuminated = true;
        if (MaidChessGeometry.capture(root).length != 0) {
            throw new AssertionError("Illuminated vertex stream should use the original path");
        }
        System.out.println("PASS: chess positions, UVs, normals, tint, light and overlay match; dynamic light falls back.");
    }

    private static VertexConsumer record(List<Object[]> vertices) {
        var type = VertexConsumer.class;
        return (VertexConsumer) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
            if (method.getName().equals("m_5954_")) {
                vertices.add(args);
                return null;
            }
            throw new AssertionError("Unexpected vertex operation " + method);
        });
    }
}
