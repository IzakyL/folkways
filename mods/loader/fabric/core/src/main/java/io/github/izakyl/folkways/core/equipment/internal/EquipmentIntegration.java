package io.github.izakyl.folkways.core.equipment.internal;

import io.github.izakyl.folkways.core.base.PlatformModEvent;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;

/** One equipment profile per resident: slots worn and personal inventory supplied by Core. */
public final class EquipmentIntegration {

    private EquipmentIntegration() {
    }

    public static void install() {
        EquipmentContent.install();
        PlatformModEvent.listen(Declaring.class, EquipmentContent::declare);
        PlatformModEvent.listen(Registering.class, EquipmentContent::register);
        PlatformModEvent.listen(RegisteringUi.class, EquipmentContent::ui);
    }
}
