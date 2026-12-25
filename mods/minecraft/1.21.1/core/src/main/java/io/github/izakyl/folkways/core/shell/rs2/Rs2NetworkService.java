package io.github.izakyl.folkways.core.shell.rs2;

import io.github.izakyl.folkways.core.colony.api.PackPlans;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Enrollment;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.shell.crafting.NetworkExtensions;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

final class Rs2NetworkService {

    private static final ResourceLocation OWNER =
        ResourceLocation.fromNamespaceAndPath("folkways_core", "rs2_network_service");

    private Rs2NetworkService() {
    }

    static void install() {
        Rs2Integration.ACCESS.register(Providers::new);
        NetworkExtensions.externalProvider(ColonyProvider.class);
    }

    static void declare(Declaring event) {
        PackPlans.add((colony, body) -> Rs2Integration.attachment(colony, Providers.class)
            .map(providers -> providers.planned(body.id())).orElse(List.of()));
    }

    static void register(Registering event) {
        event.enrollment(OWNER, new Enrollment(List.of(), Schema.none()));
        event.panel(OWNER, colony ->
            Rs2Integration.attachment(colony, Providers.class).map(providers -> providers));
    }
}
