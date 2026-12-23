package io.github.stannummc.stannum.resources;

import net.minecraft.resources.ResourceLocation;

import java.util.Map;

public record PreparedModels<T>(Map<ResourceLocation, T> values) {}
