package io.github.izakyl.folkways.core.base;

import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.common.MinecraftForge;

public abstract class PlatformEvent extends Event {
    public final void post() {
        MinecraftForge.EVENT_BUS.post(this);
    }
}
