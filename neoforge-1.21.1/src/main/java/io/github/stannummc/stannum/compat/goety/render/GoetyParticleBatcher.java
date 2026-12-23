package io.github.stannummc.stannum.compat.goety.render;

import com.Polarice3.Goety.utils.TrailEffect;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;

/**
 * Deferred {@code MultiBufferSource.BufferSource.endBatch()} coordinator for Goety custom particles
 * inside {@code ParticleEngine.render}, plus zero-allocation render-thread scratch math buffers for
 * {@code GroundCircleParticle}, {@code GeometricParticle}, {@code ArcaRenderer}, 32-segment radial
 * shockwave particles ({@code SmashParticle}, {@code SlamParticle}, {@code SphereExplodeParticle}),
 * and {@code TrailRenderer}.
 */
public final class GoetyParticleBatcher {
    public static final boolean BATCH_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.goetyParticleBatch", "true"));
    public static final boolean FAST_MATH_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.goetyFastParticleMath", "true"));

    public static final int CIRCLE_SAMPLES = 32;
    public static final int SPHERE_HEIGHT_SAMPLES = 25;
    private static final float CIRCLE_STEP = ((float) (Math.PI * 2.0D)) / CIRCLE_SAMPLES;

    public static final float[] COS_32 = new float[CIRCLE_SAMPLES];
    public static final float[] SIN_32 = new float[CIRCLE_SAMPLES];

    public static final float[] NEXT_COS_32 = new float[CIRCLE_SAMPLES];
    public static final float[] NEXT_SIN_32 = new float[CIRCLE_SAMPLES];

    // Pre-normalized (0.5, 1.0, 0.5) axis for ArcaRenderer
    public static final Vector3f ARCA_AXIS = new Vector3f(0.5F, 1.0F, 0.5F).normalize();

    private static boolean inParticleEngineRender;
    private static MultiBufferSource.BufferSource dirtyBufferSource;

    // Render-thread scratch objects
    private static final Quaternionf SCRATCH_QUAT = new Quaternionf();
    private static final Quaternionf ARCA_QUAT_CAGE = new Quaternionf();
    private static final Quaternionf ARCA_QUAT_CORE = new Quaternionf();
    private static final PoseStack PARTICLE_POSE_STACK = new PoseStack();
    private static final Vector3f[] GROUND_QUAD = createVec4Array();
    private static final Vector3f[] GEOMETRY_QUAD = createVec4Array();
    private static final float[] SPHERE_HEIGHTS = new float[SPHERE_HEIGHT_SAMPLES + 1];
    private static final float[] SPHERE_RADII = new float[SPHERE_HEIGHT_SAMPLES + 1];

    // Render-thread primitive trail scratch arrays (grown on demand if a custom TrailEffect exceeds 65 points)
    private static double[] trailTx = new double[96];
    private static double[] trailTy = new double[96];
    private static double[] trailTz = new double[96];
    private static double[] trailOx = new double[96];
    private static double[] trailOy = new double[96];
    private static double[] trailOz = new double[96];

    static {
        for (int i = 0; i < CIRCLE_SAMPLES; i++) {
            float angle = i * CIRCLE_STEP;
            COS_32[i] = Mth.cos(angle);
            SIN_32[i] = Mth.sin(angle);
            // Using (i + 1) * step here changes rounding and can select a different Mth table entry.
            NEXT_COS_32[i] = Mth.cos(angle + CIRCLE_STEP);
            NEXT_SIN_32[i] = Mth.sin(angle + CIRCLE_STEP);
        }
    }

    private GoetyParticleBatcher() {}

    private static Vector3f[] createVec4Array() {
        return new Vector3f[]{
                new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()
        };
    }

    public static boolean beginParticleEngineRender() {
        if (!BATCH_ENABLED || !RenderSystem.isOnRenderThread() || inParticleEngineRender) return false;
        inParticleEngineRender = true;
        dirtyBufferSource = null;
        return true;
    }

    public static void deferEndBatch(MultiBufferSource.BufferSource bufferSource) {
        if (bufferSource == null) {
            return;
        }
        if (BATCH_ENABLED && inParticleEngineRender && RenderSystem.isOnRenderThread()) {
            if (dirtyBufferSource != null && dirtyBufferSource != bufferSource) {
                dirtyBufferSource.endBatch();
            }
            dirtyBufferSource = bufferSource;
            return;
        }
        bufferSource.endBatch();
    }

    public static void flushBeforeDraw() {
        if (!RenderSystem.isOnRenderThread()) {
            return;
        }
        MultiBufferSource.BufferSource pending = dirtyBufferSource;
        dirtyBufferSource = null;
        if (pending != null) {
            pending.endBatch();
        }
    }

    public static void endParticleEngineRender(boolean completed) {
        if (RenderSystem.isOnRenderThread()) {
            MultiBufferSource.BufferSource pending = dirtyBufferSource;
            dirtyBufferSource = null;
            inParticleEngineRender = false;
            if (completed && pending != null) {
                pending.endBatch();
            }
        }
    }

    public static Quaternionf borrowScratchQuaternion() {
        return RenderSystem.isOnRenderThread() ? SCRATCH_QUAT : new Quaternionf();
    }

    public static PoseStack borrowParticlePoseStack() {
        if (RenderSystem.isOnRenderThread()) {
            PARTICLE_POSE_STACK.setIdentity();
            return PARTICLE_POSE_STACK;
        }
        return new PoseStack();
    }

    public static Quaternionf arcaCageRotation(float radians) {
        Quaternionf q = RenderSystem.isOnRenderThread() ? ARCA_QUAT_CAGE : new Quaternionf();
        return q.rotationAxis(radians, ARCA_AXIS.x, ARCA_AXIS.y, ARCA_AXIS.z);
    }

    public static Quaternionf arcaCoreRotationDegreesY(float degrees) {
        Quaternionf q = RenderSystem.isOnRenderThread() ? ARCA_QUAT_CORE : new Quaternionf();
        return q.rotationY(degrees * ((float) Math.PI / 180.0F));
    }

    public static Vector3f[] borrowGroundCircleQuad() {
        Vector3f[] v = RenderSystem.isOnRenderThread() ? GROUND_QUAD : createVec4Array();
        v[0].set(-1.0F, -1.0F, 0.0F);
        v[1].set(-1.0F, 1.0F, 0.0F);
        v[2].set(1.0F, 1.0F, 0.0F);
        v[3].set(1.0F, -1.0F, 0.0F);
        return v;
    }

    public static Vector3f[] borrowBillboardQuad() {
        Vector3f[] v = RenderSystem.isOnRenderThread() ? GEOMETRY_QUAD : createVec4Array();
        v[0].set(-1.0F, -1.0F, 0.0F);
        v[1].set(-1.0F, 1.0F, 0.0F);
        v[2].set(1.0F, 1.0F, 0.0F);
        v[3].set(1.0F, -1.0F, 0.0F);
        return v;
    }

    public static Vector3f[] borrowFlatQuad() {
        Vector3f[] v = RenderSystem.isOnRenderThread() ? GEOMETRY_QUAD : createVec4Array();
        v[0].set(-1.0F, 0.0F, -1.0F);
        v[1].set(-1.0F, 0.0F, 1.0F);
        v[2].set(1.0F, 0.0F, 1.0F);
        v[3].set(1.0F, 0.0F, -1.0F);
        return v;
    }

    public static float[] computeSphereHeights(float sphereRadius) {
        float[] h = RenderSystem.isOnRenderThread() ? SPHERE_HEIGHTS : new float[SPHERE_HEIGHT_SAMPLES + 1];
        for (int j = 0; j <= SPHERE_HEIGHT_SAMPLES; j++) {
            h[j] = sphereRadius * j / SPHERE_HEIGHT_SAMPLES;
        }
        return h;
    }

    public static float[] computeSphereRadii(float sphereRadius, float[] heights) {
        float[] r = RenderSystem.isOnRenderThread() ? SPHERE_RADII : new float[SPHERE_HEIGHT_SAMPLES + 1];
        float rSq = sphereRadius * sphereRadius;
        for (int j = 0; j <= SPHERE_HEIGHT_SAMPLES; j++) {
            float hj = heights[j];
            r[j] = Mth.sqrt(Math.max(rSq - hj * hj, 0.0F));
        }
        return r;
    }

    private static void ensureTrailCapacity(int size) {
        if (trailTx.length < size) {
            int nextCap = Math.max(size, trailTx.length * 2);
            trailTx = new double[nextCap];
            trailTy = new double[nextCap];
            trailTz = new double[nextCap];
            trailOx = new double[nextCap];
            trailOy = new double[nextCap];
            trailOz = new double[nextCap];
        }
    }

    /**
     * Zero-allocation scalar equivalent of {@code TrailRenderer.render} preserving 100% identical
     * tangent, camera/Z-rot offset, sign-continuity dot check, and vertex emission order.
     */
    public static void renderTrailFast(
            TrailEffect effect,
            VertexConsumer consumer,
            PoseStack stack,
            TrailEffect.TrailOffsetFunction function,
            boolean solid,
            boolean particleFormat,
            float r, float g, float b, float a,
            float u0, float u1, float v0, float v1,
            int light) {
        ArrayList<TrailEffect.TrailPoint> points = effect.renderPoints;
        int size = points.size();
        if (size < 2) {
            return;
        }

        boolean onRenderThread = RenderSystem.isOnRenderThread();
        double[] tx;
        double[] ty;
        double[] tz;
        double[] ox;
        double[] oy;
        double[] oz;
        if (onRenderThread) {
            ensureTrailCapacity(size);
            tx = trailTx;
            ty = trailTy;
            tz = trailTz;
            ox = trailOx;
            oy = trailOy;
            oz = trailOz;
        } else {
            tx = new double[size];
            ty = new double[size];
            tz = new double[size];
            ox = new double[size];
            oy = new double[size];
            oz = new double[size];
        }

        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vec3 camPos = camera.getPosition();
        double camX = camPos.x;
        double camY = camPos.y;
        double camZ = camPos.z;
        float camXRot = camera.getXRot();
        float camYRot = camera.getYRot();
        double halfWidth = effect.getWidth() / 2.0F;

        // Pass 1: tangents
        for (int i = 0; i < size; i++) {
            Vec3 pA;
            Vec3 pB;
            if (i == 0) {
                pA = points.get(0).pos();
                pB = points.get(1).pos();
            } else if (i == size - 1) {
                pA = points.get(size - 2).pos();
                pB = points.get(size - 1).pos();
            } else {
                pA = points.get(i - 1).pos();
                pB = points.get(i + 1).pos();
            }
            double dx = pB.x - pA.x;
            double dy = pB.y - pA.y;
            double dz = pB.z - pA.z;
            double lenSqr = dx * dx + dy * dy + dz * dz;
            if (lenSqr < 1.0E-8D) {
                if (i == 0) {
                    tx[0] = 0.0D;
                    ty[0] = 0.0D;
                    tz[0] = 1.0D;
                } else {
                    tx[i] = tx[i - 1];
                    ty[i] = ty[i - 1];
                    tz[i] = tz[i - 1];
                }
            } else {
                double len = Math.sqrt(lenSqr);
                if (len < 1.0E-4D) {
                    tx[i] = 0.0D;
                    ty[i] = 0.0D;
                    tz[i] = 0.0D;
                } else {
                    tx[i] = dx / len;
                    ty[i] = dy / len;
                    tz[i] = dz / len;
                }
            }
        }

        // Pass 2: upperOffsets (lowerOffsets is simply -upperOffsets!)
        boolean isFaceCam = (function == TrailEffect.TrailOffsetFunction.FACE_CAMERA);
        boolean isZRot = !isFaceCam && (function == TrailEffect.TrailOffsetFunction.Z_ROT);
        double zRotX = 0.0D;
        double zRotY = 0.0D;
        if (isZRot) {
            float angle = camXRot * -((float) Math.PI / 180.0F);
            zRotX = Mth.sin(angle);
            zRotY = Mth.cos(angle);
        }

        double prevNormX = 0.0D;
        double prevNormY = 0.0D;
        double prevNormZ = 0.0D;

        for (int i = 0; i < size; i++) {
            double tanX = tx[i];
            double tanY = ty[i];
            double tanZ = tz[i];
            if (tanX * tanX + tanY * tanY + tanZ * tanZ < 0.5D) {
                tanX = 0.0D;
                tanY = 1.0D;
                tanZ = 0.0D;
            }

            Vec3 ptPos = points.get(i).pos();
            double lookX = ptPos.x - camX;
            double lookY = ptPos.y - camY;
            double lookZ = ptPos.z - camZ;

            double rawX;
            double rawY;
            double rawZ;
            if (isFaceCam) {
                rawX = tanY * lookZ - tanZ * lookY;
                rawY = tanZ * lookX - tanX * lookZ;
                rawZ = tanX * lookY - tanY * lookX;
            } else if (isZRot) {
                rawX = zRotX;
                rawY = zRotY;
                rawZ = 0.0D;
            } else {
                Vec3 custom = function.calculateTrailOffset(
                        new Vec3(lookX, lookY, lookZ), camXRot, camYRot, new Vec3(tanX, tanY, tanZ));
                rawX = custom.x;
                rawY = custom.y;
                rawZ = custom.z;
            }

            double rawLen = Math.sqrt(rawX * rawX + rawY * rawY + rawZ * rawZ);
            double dirX;
            double dirY;
            double dirZ;
            if (rawLen < 1.0E-4D) {
                dirX = 0.0D;
                dirY = 0.0D;
                dirZ = 0.0D;
            } else {
                dirX = rawX / rawLen;
                dirY = rawY / rawLen;
                dirZ = rawZ / rawLen;
            }
            if (dirX * dirX + dirY * dirY + dirZ * dirZ < 0.5D) {
                dirX = 0.0D;
                dirY = 1.0D;
                dirZ = 0.0D;
            }

            double upX = dirX * halfWidth;
            double upY = dirY * halfWidth;
            double upZ = dirZ * halfWidth;

            double upLen = Math.sqrt(upX * upX + upY * upY + upZ * upZ);
            double normX = upLen < 1.0E-4D ? 0.0D : upX / upLen;
            double normY = upLen < 1.0E-4D ? 0.0D : upY / upLen;
            double normZ = upLen < 1.0E-4D ? 0.0D : upZ / upLen;

            if (i > 0 && (normX * prevNormX + normY * prevNormY + normZ * prevNormZ) < 0.0D) {
                upX = -upX;
                upY = -upY;
                upZ = -upZ;
                normX = -normX;
                normY = -normY;
                normZ = -normZ;
            }

            ox[i] = upX;
            oy[i] = upY;
            oz[i] = upZ;
            prevNormX = normX;
            prevNormY = normY;
            prevNormZ = normZ;
        }

        // Pass 3: emit vertices
        PoseStack.Pose pose = stack.last();
        Matrix4f mat4 = pose.pose();

        TrailEffect.TrailPoint from = points.get(0);
        for (int i = 0; i < size - 1; i++) {
            TrailEffect.TrailPoint to = points.get(i + 1);
            Vec3 fromPos = from.pos();
            Vec3 toPos = to.pos();
            float fromProg = from.progressFactor();
            float toProg = to.progressFactor();

            float fromAlpha = solid ? 1.0F : Mth.clamp(a * fromProg, 0.0F, 1.0F);
            float toAlpha = solid ? 1.0F : Mth.clamp(a * toProg, 0.0F, 1.0F);
            float fromU = Mth.lerp(fromProg, u0, u1);
            float toU = Mth.lerp(toProg, u0, u1);

            double fUx = fromPos.x + ox[i];
            double fUy = fromPos.y + oy[i];
            double fUz = fromPos.z + oz[i];

            double tUx = toPos.x + ox[i + 1];
            double tUy = toPos.y + oy[i + 1];
            double tUz = toPos.z + oz[i + 1];

            double tLx = toPos.x - ox[i + 1];
            double tLy = toPos.y - oy[i + 1];
            double tLz = toPos.z - oz[i + 1];

            double fLx = fromPos.x - ox[i];
            double fLy = fromPos.y - oy[i];
            double fLz = fromPos.z - oz[i];

            emitTrailVertex(consumer, mat4, (float) fUx, (float) fUy, (float) fUz, fromU, v0, r, g, b, fromAlpha, light, particleFormat);
            emitTrailVertex(consumer, mat4, (float) tUx, (float) tUy, (float) tUz, toU, v0, r, g, b, toAlpha, light, particleFormat);
            emitTrailVertex(consumer, mat4, (float) tLx, (float) tLy, (float) tLz, toU, v1, r, g, b, toAlpha, light, particleFormat);
            emitTrailVertex(consumer, mat4, (float) fLx, (float) fLy, (float) fLz, fromU, v1, r, g, b, fromAlpha, light, particleFormat);

            from = to;
        }
    }

    private static void emitTrailVertex(
            VertexConsumer consumer,
            Matrix4f mat4,
            float x, float y, float z,
            float u, float v,
            float r, float g, float b, float alpha,
            int light,
            boolean particleFormat) {
        if (particleFormat) {
            consumer.addVertex(mat4, x, y, z)
                    .setUv(u, v)
                    .setColor(r, g, b, alpha)
                    .setLight(light);
        } else {
            consumer.addVertex(mat4, x, y, z)
                    .setColor(r, g, b, alpha)
                    .setUv(u, v)
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light)
                    .setNormal(0.0F, 1.0F, 0.0F);
        }
    }
}
