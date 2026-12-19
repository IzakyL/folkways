package io.github.izakyl.folkways.core.forge.net;

import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.fml.event.IModBusEvent;

public final class RegisterPayloadHandlersEvent extends Event implements IModBusEvent {
    final PayloadRegistrar.Registry serverbound = new PayloadRegistrar.Registry();
    final PayloadRegistrar.Registry clientbound = new PayloadRegistrar.Registry();

    public PayloadRegistrar registrar(String version) {
        return new PayloadRegistrar(serverbound, clientbound, version);
    }
}
