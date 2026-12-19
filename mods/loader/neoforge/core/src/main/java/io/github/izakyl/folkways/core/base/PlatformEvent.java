package io.github.izakyl.folkways.core.base;

import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

public abstract class PlatformEvent extends Event {
    public final void post() {
        NeoForge.EVENT_BUS.post(this);
    }
}
