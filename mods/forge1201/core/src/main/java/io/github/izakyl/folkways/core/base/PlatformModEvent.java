package io.github.izakyl.folkways.core.base;

import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.fml.ModLoader;
import net.minecraftforge.fml.event.IModBusEvent;

public abstract class PlatformModEvent extends Event implements IModBusEvent {
    public final void post() {
        ModLoader.get().postEventWrapContainerInModOrder(this);
    }
}
