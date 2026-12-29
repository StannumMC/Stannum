package io.github.stannummc.stannum.compat.oculus;

import net.irisshaders.iris.gl.state.StateUpdateNotifiers;
import net.irisshaders.iris.gl.state.ValueUpdateNotifier;
import net.irisshaders.iris.layer.GbufferPrograms;

public final class UniformListenerOwner {
    private UniformListenerOwner() {}

    public static boolean internal(ValueUpdateNotifier notifier) {
        return notifier != null && notifier.getClass().isHidden() && notifier.getClass().getNestHost() == GbufferPrograms.class
                && (notifier == StateUpdateNotifiers.phaseChangeNotifier || notifier == StateUpdateNotifiers.fallbackEntityNotifier);
    }
}
