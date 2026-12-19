package io.github.izakyl.folkways.core.base;

import net.neoforged.bus.api.Event;
import net.neoforged.fml.ModLoader;
import net.neoforged.fml.event.IModBusEvent;

public abstract class PlatformModEvent extends Event implements IModBusEvent {
    public final void post() {
        ModLoader.postEventWrapContainerInModOrder(this);
    }
}
