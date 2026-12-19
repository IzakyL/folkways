package io.github.izakyl.folkways.core.equipment.internal;

import net.minecraftforge.eventbus.api.IEventBus;

/** One equipment profile per resident: slots worn and personal inventory supplied by Core. */
public final class EquipmentIntegration {

    private EquipmentIntegration() {
    }

    public static void install(IEventBus bus) {
        EquipmentContent.install();
        bus.addListener(EquipmentContent::declare);
        bus.addListener(EquipmentContent::register);
        bus.addListener(EquipmentContent::ui);
    }
}
