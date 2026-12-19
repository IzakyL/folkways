package io.github.izakyl.folkways.vanilla.wares;

import io.github.izakyl.folkways.core.base.PlatformEvent;
import io.github.izakyl.folkways.core.base.PlatformModEvent;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

public final class WaresPlugin {
    static final SoundEvent CRAFTING_SOUND = SoundEvents.CRAFTER_CRAFT;

    private WaresPlugin() {
    }

    public static void install() {
        PlatformEvent.listen(DefinedFacilities.CoverageChanged.class, WaresContent::coverageChanged);
        PlatformModEvent.listen(Declaring.class, WaresContent::declare);
        PlatformModEvent.listen(Registering.class, WaresContent::enroll);
        PlatformModEvent.listen(RegisteringUi.class, event -> event.outline(WaresContent::otherHalf));
    }
}
