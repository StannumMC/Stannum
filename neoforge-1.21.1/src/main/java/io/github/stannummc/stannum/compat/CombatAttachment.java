package io.github.stannummc.stannum.compat;

import java.util.Optional;

/** The wrapper dies with the attachment, including when the player is cloned. */
public interface CombatAttachment {
    Optional<?> stannum$asOptional();
}
