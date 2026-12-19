package io.github.izakyl.folkways.core.equipment.internal;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import net.neoforged.bus.api.IEventBus;

/** One equipment profile per resident: slots worn and personal inventory supplied by Core. */
public final class EquipmentIntegration {

    private EquipmentIntegration() {
    }

    public static void install(IEventBus bus) {
        EquipmentContent.install();
        bus.addListener(Declaring.class, EquipmentContent::declare);
        bus.addListener(Registering.class, EquipmentContent::register);
        bus.addListener(RegisteringUi.class, EquipmentContent::ui);
    }
}
