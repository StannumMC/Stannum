package io.github.stannummc.stannum.compat.iris;

import com.mojang.blaze3d.vertex.VertexSorting;
import org.joml.Vector3f;

public interface IrisQuadSortingAccess {
    void stannum$prepareSegmentSort(VertexSorting sorting);

    Vector3f[] stannum$buildQuadCenters();

    Vector3f[] stannum$quadCenters(int count);

    Vector3f[] stannum$detachQuadCenters(Vector3f[] centers);

    int[] stannum$sortQuadCenters(VertexSorting sorting, Vector3f[] centers);
}
