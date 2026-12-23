package com.atsuishio.superbwarfare.tools;

import net.minecraft.world.entity.Entity;

import java.util.function.BiPredicate;
import java.util.function.Predicate;

public final class SeekTool {
    public static Predicate<Entity> BASIC_FILTER;
    public static Predicate<Entity> NOT_IN_SMOKE;
    public static BiPredicate<Entity, Double> NOT_IN_SMOKE_WITH_RANGE;
}
