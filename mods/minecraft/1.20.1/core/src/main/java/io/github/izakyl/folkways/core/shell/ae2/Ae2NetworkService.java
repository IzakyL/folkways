package io.github.izakyl.folkways.core.shell.ae2;

import appeng.api.crafting.IPatternDetails;
import io.github.izakyl.folkways.core.colony.api.PackPlans;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Enrollment;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.shell.crafting.NetworkExtensions;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

final class Ae2NetworkService {

    private static final ResourceLocation OWNER =
        new ResourceLocation("folkways_core", "ae2_network_service");

    private Ae2NetworkService() {
    }

    static void install() {
        Ae2Integration.ACCESS.register(Providers::new);
        NetworkExtensions.externalProvider(ColonyProvider.class);
        NetworkExtensions.externalPattern(IPatternDetails.class, ColonyPattern::isColonyPattern);
    }

    static void declare(Declaring event) {
        PackPlans.add((colony, body) -> Ae2Integration.attachment(colony, Providers.class)
            .map(providers -> providers.planned(body.id())).orElse(List.of()));
    }

    static void register(Registering event) {
        event.enrollment(OWNER, new Enrollment(List.of(), Schema.none()));
        event.panel(OWNER, colony ->
            Ae2Integration.attachment(colony, Providers.class).map(providers -> providers));
    }
}
