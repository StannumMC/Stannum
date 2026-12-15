package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.core.Cursor3D;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = Cursor3D.class, remap = false)
abstract class CollisionCursorMixin {
    @Shadow @Final private int f_122289_;
    @Shadow @Final private int f_122290_;
    @Shadow @Final private int f_122292_;
    @Shadow private int f_122293_;
    @Shadow private int f_122294_;
    @Shadow private int f_122295_;
    @Shadow private int f_122296_;

    @Unique
    private int stannum$advanceCollisionCursor() {
        if (f_122289_ <= 0 || f_122290_ <= 0 || f_122292_ < 0) return -1;
        if (f_122293_ == f_122292_) return 0;
        if (f_122293_++ != 0 && ++f_122294_ == f_122289_) {
            f_122294_ = 0;
            if (++f_122295_ == f_122290_) {
                f_122295_ = 0;
                ++f_122296_;
            }
        }
        return 1;
    }
}
