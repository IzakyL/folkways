package io.github.izakyl.folkways.core.shell.create;

import io.github.izakyl.folkways.core.base.PlatformModEvent;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.core.shell.cbc.CbcIntegration;
import io.github.izakyl.folkways.core.shell.create.build.CreateSchematicPlacement;
import io.github.izakyl.folkways.core.shell.create.control.CreateLinkages;
import io.github.izakyl.folkways.core.shell.create.rail.RailCargo;
import io.github.izakyl.folkways.core.shell.create.rail.RailDrive;
import io.github.izakyl.folkways.core.shell.create.rail.domain.Trackways;
import io.github.izakyl.folkways.core.shell.create.rail.passage.RailPassage;
import io.github.izakyl.folkways.core.shell.create.rail.passage.Ridership;
import io.github.izakyl.folkways.core.shell.structure.CreateObstacles;
import io.github.izakyl.folkways.core.work.api.SchematicPrinter;
import io.github.izakyl.folkways.core.world.api.Keepouts;
import io.github.izakyl.folkways.core.world.api.Structures;
import io.github.izakyl.folkways.core.world.api.WorldEvents;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

public final class CreateIntegration implements ModInitializer {
    @Override
    public void onInitialize() {
        if (!OptionalIntegrations.CREATE.enabled()) {
            return;
        }
        RailCargo.install();
        RailDrive.install();
        CreateServices.installMachines();
        CreateLinkages.install();
        SchematicPrinter.install(new CreateSchematicPlacement());
        PlatformModEvent.listen(Declaring.class, event -> event.passage(new RailPassage()));
        Keepouts.install(Trackways.class, new Trackways());
        Structures.install(CreateObstacles.class, new CreateObstacles());
        var services = new CreateServices();
        WorldEvents.afterEntityTick((level, entity) -> Ridership.recoverPassengers(entity));
        ServerTickEvents.END_SERVER_TICK.register(services::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> services.stop());
        if (OptionalIntegrations.CBC.enabled()) {
            CbcIntegration.install();
        }
    }
}
