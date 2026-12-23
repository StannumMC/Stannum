package io.github.stannummc.stannum.compat.tacz;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tacz.guns.client.model.FunctionalBedrockPart;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import io.github.stannummc.stannum.compat.PoseStackPool;
import it.unimi.dsi.fastutil.objects.ObjectIterators;
import it.unimi.dsi.fastutil.objects.ObjectList;
import it.unimi.dsi.fastutil.objects.ObjectListIterator;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.NoSuchElementException;

public final class TacZLeafPoseReuse {
    private static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.taczLeafPoseReuse", "true"));
    public static final boolean FAST_BONE_TRANSFORM = Boolean.parseBoolean(
            System.getProperty("stannum.taczFastBoneTransform", "true"));
    private static final int MAX_ITERATOR_POOL = 16;

    private static final Quaternionf RENDER_ROTATION = new Quaternionf();
    private static final ThreadLocal<Quaternionf> WORKER_ROTATION = ThreadLocal.withInitial(Quaternionf::new);
    private static final ArrayList<ChildIterator> ITER_POOL = new ArrayList<>(MAX_ITERATOR_POOL);

    private TacZLeafPoseReuse() {}

    public static boolean tryPush(PoseStack poses) {
        if (!ENABLED) {
            return false;
        }
        return PoseStackPool.tryPush(poses);
    }

    public static boolean tryPush(PoseStack poses, BedrockPart part, VertexConsumer consumer) {
        if (part == null) {
            return false;
        }
        Class<?> type = part.getClass();
        if (type != BedrockPart.class && type != FunctionalBedrockPart.class) {
            return false;
        }
        return tryPush(poses);
    }

    public static void pop(PoseStack poses) {
        PoseStackPool.pop(poses);
    }

    public static void translateAndRotateAndScale(BedrockPart part, PoseStack poseStack) {
        if (!FAST_BONE_TRANSFORM || (part.getClass() != BedrockPart.class
                && part.getClass() != FunctionalBedrockPart.class)) {
            part.translateAndRotateAndScale(poseStack);
            return;
        }
        if (part.offsetX != 0.0F || part.offsetY != 0.0F || part.offsetZ != 0.0F) {
            poseStack.translate(part.offsetX, part.offsetY, part.offsetZ);
        }
        if (part.x != 0.0F || part.y != 0.0F || part.z != 0.0F) {
            poseStack.translate(part.x / 16.0F, part.y / 16.0F, part.z / 16.0F);
        }
        if (part.zRot != 0.0F || part.yRot != 0.0F || part.xRot != 0.0F) {
            Quaternionf scratch = RenderSystem.isOnRenderThread() ? RENDER_ROTATION : WORKER_ROTATION.get();
            if (part.zRot != 0.0F) {
                poseStack.mulPose(scratch.rotationZ(part.zRot));
            }
            if (part.yRot != 0.0F) {
                poseStack.mulPose(scratch.rotationY(part.yRot));
            }
            if (part.xRot != 0.0F) {
                poseStack.mulPose(scratch.rotationX(part.xRot));
            }
        }
        Quaternionf q = part.additionalQuaternion;
        if (q != null && (q.x != 0.0F || q.y != 0.0F || q.z != 0.0F || q.w != 1.0F)) {
            poseStack.mulPose(q);
        }
        if (part.xScale != 1.0F || part.yScale != 1.0F || part.zScale != 1.0F) {
            poseStack.scale(part.xScale, part.yScale, part.zScale);
        }
    }

    @SuppressWarnings("unchecked")
    public static ObjectListIterator<BedrockPart> childrenIterator(ObjectList<BedrockPart> children) {
        if (children.isEmpty()) {
            return ObjectIterators.EMPTY_ITERATOR;
        }
        if (!RenderSystem.isOnRenderThread()) {
            return children.iterator();
        }
        int poolSize = ITER_POOL.size();
        for (int i = 0; i < poolSize; i++) {
            ChildIterator candidate = ITER_POOL.get(i);
            if (!candidate.active) {
                candidate.reset(children);
                return candidate;
            }
        }
        if (poolSize < MAX_ITERATOR_POOL) {
            ChildIterator created = new ChildIterator();
            created.reset(children);
            ITER_POOL.add(created);
            return created;
        }
        return children.iterator();
    }

    public static void finishDraw() {
        if (!RenderSystem.isOnRenderThread()) return;
        PoseStackPool.finishDraw();
        for (int i = 0, n = ITER_POOL.size(); i < n; i++) {
            ITER_POOL.get(i).release();
        }
    }

    private static final class ChildIterator implements ObjectListIterator<BedrockPart> {
        private ObjectList<BedrockPart> list;
        private int index;
        private boolean active;

        void reset(ObjectList<BedrockPart> children) {
            this.list = children;
            this.index = 0;
            this.active = true;
        }

        void release() {
            this.list = null;
            this.index = 0;
            this.active = false;
        }

        @Override
        public boolean hasNext() {
            ObjectList<BedrockPart> l = this.list;
            if (l != null && this.index < l.size()) {
                return true;
            }
            release();
            return false;
        }

        @Override
        public BedrockPart next() {
            ObjectList<BedrockPart> l = this.list;
            int idx = this.index;
            if (l == null || idx >= l.size()) {
                release();
                throw new NoSuchElementException();
            }
            this.index = idx + 1;
            return l.get(idx);
        }

        @Override
        public boolean hasPrevious() {
            return this.list != null && this.index > 0;
        }

        @Override
        public BedrockPart previous() {
            ObjectList<BedrockPart> l = this.list;
            if (l == null || this.index <= 0) {
                throw new NoSuchElementException();
            }
            return l.get(--this.index);
        }

        @Override
        public int nextIndex() {
            return this.index;
        }

        @Override
        public int previousIndex() {
            return this.index - 1;
        }
    }
}
