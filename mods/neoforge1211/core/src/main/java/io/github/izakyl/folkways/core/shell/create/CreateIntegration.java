package io.github.izakyl.folkways.core.shell.create;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.core.shell.create.actuator.CreateActuators;
import io.github.izakyl.folkways.core.shell.create.build.CreateSchematicPlacement;
import io.github.izakyl.folkways.core.shell.create.build.CreateTrack;
import io.github.izakyl.folkways.core.shell.create.control.ControlHub;
import io.github.izakyl.folkways.core.shell.create.dispatch.CreatePackageNetwork;
import io.github.izakyl.folkways.core.shell.create.dispatch.PackageNetworks;
import io.github.izakyl.folkways.core.shell.create.elevator.ElevatorShafts;
import io.github.izakyl.folkways.core.shell.create.firefighting.ResidentSprayVisuals;
import io.github.izakyl.folkways.core.shell.create.kinetic.CreateCranks;
import io.github.izakyl.folkways.core.shell.create.kinetic.CreateFans;
import io.github.izakyl.folkways.core.shell.create.kinetic.CreateMechanisms;
import io.github.izakyl.folkways.core.shell.create.rail.RailCargo;
import io.github.izakyl.folkways.core.shell.create.rail.RailDrive;
import io.github.izakyl.folkways.core.shell.create.rail.domain.CreateTransitNetwork;
import io.github.izakyl.folkways.core.shell.create.rail.domain.Departures;
import io.github.izakyl.folkways.core.shell.create.rail.domain.Trackways;
import io.github.izakyl.folkways.core.shell.create.rail.domain.TransitNetworks;
import io.github.izakyl.folkways.core.shell.create.rail.passage.RailPassage;
import io.github.izakyl.folkways.core.shell.create.rail.passage.Ridership;
import io.github.izakyl.folkways.core.work.api.BlockSeats;
import io.github.izakyl.folkways.core.work.api.SchematicPrinter;
import io.github.izakyl.folkways.core.world.api.Keepouts;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class CreateIntegration {
    public static final String CONFIG = "folkways_core-create-server.toml";

    private CreateIntegration() {
    }

    public static void install(IEventBus bus, ModContainer container) {
        RailCargo.install();
        RailDrive.install();
        container.registerConfig(ModConfig.Type.SERVER, FolkwaysCreateConfig.SPEC, CONFIG);
        CreateTrack.install();
        var events = NeoForge.EVENT_BUS;
        events.addListener((EntityJoinLevelEvent event) -> ElevatorShafts.joined(event.getLevel(), event.getEntity()));
        events.addListener((EntityLeaveLevelEvent event) -> ElevatorShafts.left(event.getLevel(), event.getEntity()));
        events.addListener((LevelTickEvent.Post event) -> ElevatorShafts.tick(event.getLevel()));
        events.addListener((LevelEvent.Unload event) -> ElevatorShafts.unload(event.getLevel()));
        CreateActuators.install();
        CreateCranks.install();
        CreateMechanisms.install();
        CreateFans.install();
        if (OptionalIntegrations.SIMULATED.enabled()) {
            ControlHub.install(bus);
        }
        SchematicPrinter.install(new CreateSchematicPlacement());
        bus.addListener(Declaring.class, event -> event.passage(new RailPassage()));
        bus.addListener(FMLCommonSetupEvent.class, event ->
            event.enqueueWork(() -> Keepouts.install(Trackways.class, new Trackways())));
        CreateTransitNetwork transit = new CreateTransitNetwork();
        TransitNetworks.install(transit);
        events.addListener((ServerTickEvent.Post event) -> transit.tick(event.getServer()));
        events.addListener((EntityTickEvent.Post event) -> Ridership.recoverPassengers(event.getEntity()));
        events.addListener(ServerStoppedEvent.class, event -> {
            transit.forgetServer();
            CreateCranks.forgetServer();
            Departures.forgetServer();
        });
        CreatePackageNetwork packages = new CreatePackageNetwork();
        PackageNetworks.install(packages);
        BlockSeats.install(PackageNetworks::get);
        events.addListener((ServerTickEvent.Post event) -> packages.tick(event.getServer()));
        events.addListener(ServerStoppedEvent.class, event -> packages.forgetServer());
        if (OptionalIntegrations.FIREFIGHTING.enabled() && FMLEnvironment.dist.isClient()) {
            ResidentSprayVisuals.install();
        }
    }
}
