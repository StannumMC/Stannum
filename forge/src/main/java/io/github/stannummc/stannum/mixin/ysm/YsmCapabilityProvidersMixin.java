package io.github.stannummc.stannum.mixin.ysm;

import com.elfmcys.yesstevemodel.O0OooOo0oOOoOoOoOooO000o;
import com.elfmcys.yesstevemodel.O0o00oO0O0ooOOOo0oo0Oo00;
import com.elfmcys.yesstevemodel.OO0O00oO0OOO00oOO0OoO0OO;
import com.elfmcys.yesstevemodel.OO0ooO00OoO00o0OO0OOooO0;
import com.elfmcys.yesstevemodel.OOOOo0O0oO0OOo0O0O0Oo0O0;
import com.elfmcys.yesstevemodel.Oo00o0OooOOo0ooOoo0oO0o0;
import com.elfmcys.yesstevemodel.oOo0o0000OOOO0OooooO00oo;
import com.elfmcys.yesstevemodel.oo0OoO00oOoo000O0000o0oo;
import com.elfmcys.yesstevemodel.ooooO0o00oO0Oo0OOo0O0O0o;
import io.github.stannummc.stannum.compat.CapabilityProviderMemoizer;
import net.minecraftforge.common.util.LazyOptional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Memoizes per-instance {@link LazyOptional} wrappers across YesSteveModel {@code 2.6.5}'s
 * entity, player, and projectile capability providers while preserving lazy initialization
 * and nullable-animatable semantics. Guarded by {@code BytecodeProbe} so future YSM obfuscation
 * changes cleanly skip this Mixin.
 */
@Mixin(
        value = {
                OO0O00oO0OOO00oOO0OoO0OO.class,
                OO0ooO00OoO00o0OO0OOooO0.class,
                OOOOo0O0oO0OOo0O0O0Oo0O0.class,
                ooooO0o00oO0Oo0OOo0O0O0o.class,
                Oo00o0OooOOo0ooOoo0oO0o0.class,
                oo0OoO00oOoo000O0000o0oo.class,
                O0OooOo0oOOoOoOoOooO000o.class,
                O0o00oO0O0ooOOOo0oo0Oo00.class,
                oOo0o0000OOOO0OooooO00oo.class
        },
        remap = false
)
public abstract class YsmCapabilityProvidersMixin implements CapabilityProviderMemoizer.Slot {
    @Unique
    private CapabilityProviderMemoizer.Adapter stannum$adapter;

    @Unique
    private Object stannum$cachedBackend;

    @Unique
    private LazyOptional<?> stannum$cachedOptional;

    @Override
    public CapabilityProviderMemoizer.Adapter stannum$adapter() {
        return this.stannum$adapter;
    }

    @Override
    public void stannum$setAdapter(CapabilityProviderMemoizer.Adapter adapter) {
        this.stannum$adapter = adapter;
    }

    @Override
    public Object stannum$cachedBackend() {
        return this.stannum$cachedBackend;
    }

    @Override
    public void stannum$setCachedBackend(Object backend) {
        this.stannum$cachedBackend = backend;
    }

    @Override
    public LazyOptional<?> stannum$cachedOptional() {
        return this.stannum$cachedOptional;
    }

    @Override
    public void stannum$setCachedOptional(LazyOptional<?> optional) {
        this.stannum$cachedOptional = optional;
    }
}
