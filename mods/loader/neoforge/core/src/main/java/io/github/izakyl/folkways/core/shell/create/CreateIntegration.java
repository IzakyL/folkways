package io.github.izakyl.folkways.core.shell.create;

import io.github.izakyl.folkways.core.base.ModBootstrap;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.core.shell.create.build.CreateSchematicPlacement;
import io.github.izakyl.folkways.core.shell.create.control.ControlHub;
import io.github.izakyl.folkways.core.shell.create.control.CreateLinkages;
import io.github.izakyl.folkways.core.shell.create.firefighting.ResidentSprayVisuals;
import io.github.izakyl.folkways.core.shell.create.rail.RailCargo;
import io.github.izakyl.folkways.core.shell.create.rail.RailDrive;
import io.github.izakyl.folkways.core.shell.create.rail.domain.Trackways;
import io.github.izakyl.folkways.core.shell.create.rail.passage.RailPassage;
import io.github.izakyl.folkways.core.shell.create.rail.passage.Ridership;
import io.github.izakyl.folkways.core.work.api.SchematicPrinter;
import io.github.izakyl.folkways.core.world.api.Keepouts;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class CreateIntegration {
    public static final String CONFIG = "folkways_core-create-server.toml";

    private CreateIntegration() {
    }

    public static void install(IEventBus bus, ModContainer container) {
        RailCargo.install();
        RailDrive.install();
        container.registerConfig(ModConfig.Type.SERVER, FolkwaysCreateConfig.SPEC, CONFIG);
        CreateServices.installMachines();
        if (OptionalIntegrations.SIMULATED.enabled()) {
            ControlHub.install(bus);
        }
        CreateLinkages.install();
        SchematicPrinter.install(new CreateSchematicPlacement());
        bus.addListener(Declaring.class, event -> event.passage(new RailPassage()));
        bus.addListener(FMLCommonSetupEvent.class, event ->
            event.enqueueWork(() -> Keepouts.install(Trackways.class, new Trackways())));
        var services = new CreateServices();
        var events = NeoForge.EVENT_BUS;
        events.addListener((ServerTickEvent.Post event) -> services.tick(event.getServer()));
        events.addListener((EntityTickEvent.Post event) -> Ridership.recoverPassengers(event.getEntity()));
        events.addListener(ServerStoppedEvent.class, event -> services.stop());
        if (OptionalIntegrations.FIREFIGHTING.enabled() && ModBootstrap.client()) {
            ResidentSprayVisuals.install();
        }
    }
}
