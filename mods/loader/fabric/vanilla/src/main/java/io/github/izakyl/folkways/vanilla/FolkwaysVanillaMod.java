package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.base.PlatformEvent;
import io.github.izakyl.folkways.core.base.PlatformModEvent;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.resident.api.PathProbes;
import io.github.izakyl.folkways.vanilla.combat.FacilityEngagements;
import io.github.izakyl.folkways.vanilla.compost.CompostContent;
import io.github.izakyl.folkways.vanilla.damagecontrol.DamageControlPlugin;
import io.github.izakyl.folkways.vanilla.farming.FarmPlatform;
import io.github.izakyl.folkways.vanilla.farming.FarmingContent;
import io.github.izakyl.folkways.vanilla.fishing.FishingContent;
import io.github.izakyl.folkways.vanilla.groundwork.GroundworkContent;
import io.github.izakyl.folkways.vanilla.orders.OrdersContent;
import io.github.izakyl.folkways.vanilla.pasture.PastureContent;
import io.github.izakyl.folkways.vanilla.patrol.PatrolPlugin;
import io.github.izakyl.folkways.vanilla.person.PersonPlugin;
import io.github.izakyl.folkways.vanilla.person.walk.ResidentPathNavigation;
import io.github.izakyl.folkways.vanilla.upgrade.VanillaUpgrades;
import io.github.izakyl.folkways.vanilla.wares.WaresPlugin;
import net.fabricmc.api.ModInitializer;

public final class FolkwaysVanillaMod implements ModInitializer {
    public static final String ID = "folkways_vanilla";

    @Override
    public void onInitialize() {
        VanillaUpgrades.register();
        PathProbes.install(ResidentPathNavigation::new);
        FacilityEngagements.install();
        PersonPlugin.install();
        WaresPlugin.install();
        PlatformModEvent.listen(Declaring.class, FarmingContent::declare);
        PlatformModEvent.listen(Registering.class, FarmingContent::enroll);
        FarmPlatform.install();
        PlatformEvent.listen(DefinedFacilities.CoverageChanged.class, CompostContent::coverageChanged);
        PlatformModEvent.listen(Declaring.class, CompostContent::declare);
        PlatformModEvent.listen(Registering.class, CompostContent::enroll);
        PlatformModEvent.listen(Declaring.class, PastureContent::declare);
        PlatformModEvent.listen(Registering.class, PastureContent::enroll);
        PlatformModEvent.listen(Declaring.class, FishingContent::declare);
        PlatformModEvent.listen(Registering.class, FishingContent::enroll);
        PlatformModEvent.listen(Declaring.class, GroundworkContent::declare);
        PlatformModEvent.listen(Registering.class, GroundworkContent::enroll);
        PatrolPlugin.install();
        DamageControlPlugin.install();
        PlatformModEvent.listen(Declaring.class, OrdersContent::declare);
        PlatformModEvent.listen(Registering.class, OrdersContent::enroll);
    }
}
