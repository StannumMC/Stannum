package net.exmo.meteor_shower.content.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import it.hurts.octostudios.octolib.modules.particles.trail.TrailBuffer;
import net.exmo.meteor_shower.config.data.TrailConfigData;
import net.exmo.meteor_shower.trail.ITrailConfigProvider;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class FallenStarEntity extends Entity implements ITrailConfigProvider {
    private int cachedFadeInColor;
    private int cachedFadeOutColor;

    public FallenStarEntity(EntityType<? extends Entity> type, Level level) {
        super(type, level);
        throw new AssertionError();
    }

    @Override
    protected void m_8097_() {
        throw new AssertionError();
    }

    @Override
    protected void m_7378_(CompoundTag tag) {
        throw new AssertionError();
    }

    @Override
    protected void m_7380_(CompoundTag tag) {
        throw new AssertionError();
    }

    @Override
    public TrailConfigData getTrailConfigData() {
        throw new AssertionError();
    }

    @Override
    public void setTrailConfigData(TrailConfigData data) {
        throw new AssertionError();
    }

    @Override
    public Vec3 getTrailPosition(float partialTicks) {
        throw new AssertionError();
    }

    @Override
    public Vec3 getRenderPosition(float partialTicks) {
        throw new AssertionError();
    }

    @Override
    public void render(float partialTicks, PoseStack poseStack, MultiBufferSource bufferSource) {
        throw new AssertionError();
    }

    @Override
    public double getRenderDistance() {
        throw new AssertionError();
    }

    @Override
    public double getTrailRenderDistance() {
        throw new AssertionError();
    }

    @Override
    public boolean shouldRender(TrailBuffer buffer) {
        throw new AssertionError();
    }

    @Override
    public int getUpdateFrequency() {
        throw new AssertionError();
    }

    @Override
    public int getTrailUpdateFrequency() {
        throw new AssertionError();
    }

    @Override
    public TrailBuffer createBuffer() {
        throw new AssertionError();
    }

    @Override
    public boolean isTrailAlive() {
        throw new AssertionError();
    }

    @Override
    public boolean isTrailGrowing() {
        throw new AssertionError();
    }

    @Override
    public int getTrailMaxLength() {
        throw new AssertionError();
    }

    @Override
    public int getTrailFadeInColor() {
        throw new AssertionError();
    }

    @Override
    public int getTrailFadeOutColor() {
        throw new AssertionError();
    }

    @Override
    public double getTrailScale() {
        throw new AssertionError();
    }

    @Override
    public int getTrailInterpolationPoints() {
        throw new AssertionError();
    }

    @Override
    public void renderTrail(float partialTicks, PoseStack poseStack, MultiBufferSource bufferSource) {
        throw new AssertionError();
    }

    @Override
    public void draw3dTrail(List<Vec3> points, PoseStack poseStack, MultiBufferSource bufferSource) {
        throw new AssertionError();
    }

    private double getViewerDistanceSq() {
        throw new AssertionError();
    }
}
