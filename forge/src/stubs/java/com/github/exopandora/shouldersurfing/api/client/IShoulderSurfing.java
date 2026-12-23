package com.github.exopandora.shouldersurfing.api.client;

import com.github.exopandora.shouldersurfing.api.client.world.phys.IObjectPicker;

public interface IShoulderSurfing {
    IObjectPicker getObjectPicker();

    boolean isShoulderSurfing();

    boolean isAiming();

    static IShoulderSurfing getInstance() {
        return null;
    }
}
