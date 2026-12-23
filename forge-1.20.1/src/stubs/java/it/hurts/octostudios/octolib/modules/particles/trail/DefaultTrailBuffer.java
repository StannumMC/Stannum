package it.hurts.octostudios.octolib.modules.particles.trail;

import net.minecraft.world.phys.Vec3;

import java.util.Deque;
import java.util.Iterator;

public class DefaultTrailBuffer implements TrailBuffer {
    Deque<Vec3> points;

    public DefaultTrailBuffer(int maxSize) {
        throw new AssertionError();
    }

    @Override
    public void write(Vec3 point) {
        throw new AssertionError();
    }

    @Override
    public int size() {
        throw new AssertionError();
    }

    @Override
    public void remove() {
        throw new AssertionError();
    }

    @Override
    public Iterator<Vec3> iterator() {
        throw new AssertionError();
    }

    @Override
    public void tick(TrailProvider provider) {
        throw new AssertionError();
    }
}
