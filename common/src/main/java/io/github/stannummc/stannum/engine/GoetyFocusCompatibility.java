package io.github.stannummc.stannum.engine;

final class GoetyFocusCompatibility {
    private GoetyFocusCompatibility() {}

    static boolean canCacheHands(BytecodeProbe probe) {
        // Newer Soulslike Weaponry resolves abilities on every slot read, including offhand effects.
        var player = probe.findClass("net.soulsweaponry.mixin.PlayerEntityMixin");
        if (player == null) return !probe.hasClass("net.soulsweaponry.items.abilities.posthit.UltraHeavy");
        return probe.hasClass("net.soulsweaponry.items.IUltraHeavy")
                && BytecodeMatch.original(BytecodeMatch.method(player, "interceptGetEquippedStackHead",
                        "(Lnet/minecraft/world/entity/EquipmentSlot;"
                                + "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V"),
                        "44adb52e117a56f92d9591ae");
    }
}
