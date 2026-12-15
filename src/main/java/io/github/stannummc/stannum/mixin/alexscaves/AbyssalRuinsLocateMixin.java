package io.github.stannummc.stannum.mixin.alexscaves;

import net.minecraft.core.QuartPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Optional;

@Mixin(value = StructureCheck.class, remap = false)
abstract class AbyssalRuinsLocateMixin {
    @Redirect(method = "m_226755_(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/levelgen/structure/Structure;)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/structure/Structure;"
                    + "m_262864_(Lnet/minecraft/world/level/levelgen/structure/Structure$GenerationContext;)Ljava/util/Optional;"),
            require = 0)
    private Optional<Structure.GenerationStub> stannum$rejectWrongAbyssalBiome(
            Structure structure, Structure.GenerationContext context) {
        if (structure.getClass().getName().equals(
                "com.github.alexmodguy.alexscaves.server.level.structure.AbyssalRuinsStructure")) {
            var generator = context.f_226622_();
            var chunk = context.f_226628_();
            int y = generator.m_142062_() + 15;
            var biome = generator.m_62218_().m_203407_(
                    QuartPos.m_175400_(chunk.m_45604_()),
                    QuartPos.m_175400_(y),
                    QuartPos.m_175400_(chunk.m_45605_()),
                    context.f_226624_().m_224579_());
            if (!context.f_226630_().test(biome)) {
                return Optional.empty();
            }
        }
        return structure.m_262864_(context);
    }
}
