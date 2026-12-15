package io.github.stannummc.stannum.compat.superbwarfare;

import org.joml.Quaterniond;
import org.joml.Vector3d;

/**
 * Duck interface implemented on {@code com.atsuishio.superbwarfare.tools.OBB} across 0.8.8 and 0.8.9.2+.
 */
public interface ObbAccess {
    Vector3d stannum$center();
    Vector3d stannum$extents();
    Quaterniond stannum$rotation();
}
