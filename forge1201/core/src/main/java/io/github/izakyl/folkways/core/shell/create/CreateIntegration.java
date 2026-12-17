package io.github.izakyl.folkways.core.shell.create;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.shell.create.build.CreateSchematicPlacement;
import io.github.izakyl.folkways.core.shell.create.build.CreateTrack;
import io.github.izakyl.folkways.core.shell.create.dispatch.CreatePackageNetwork;
import io.github.izakyl.folkways.core.shell.create.dispatch.PackageNetworks;
import io.github.izakyl.folkways.core.shell.create.elevator.ElevatorShafts;
import io.github.izakyl.folkways.core.shell.create.actuator.CreateActuators;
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
import io.github.izakyl.folkways.core.work.api.BlockSeats;
import io.github.izakyl.folkways.core.work.api.SchematicPrinter;
import io.github.izakyl.folkways.core.world.api.Keepouts;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStoppedEvent;

public final class CreateIntegration {
    public static final String CONFIG = "folkways_core-create-server.toml";

    private CreateIntegration() {
    }

    public static void install(IEventBus bus, FMLJavaModLoadingContext container) {
        RailCargo.install();
        RailDrive.install();
        container.registerConfig(ModConfig.Type.SERVER, FolkwaysCreateConfig.SPEC, CONFIG);
        CreateTrack.install();
        ElevatorShafts.install();
        CreateActuators.install();
        CreateCranks.install();
        CreateMechanisms.install();
        CreateFans.install();
        SchematicPrinter.install(new CreateSchematicPlacement());
        bus.addListener((Declaring event) -> event.passage(new RailPassage()));
        bus.addListener((FMLCommonSetupEvent event) ->
            event.enqueueWork(() -> Keepouts.install(Trackways.class, new Trackways())));
        var events = MinecraftForge.EVENT_BUS;
        CreateTransitNetwork transit = new CreateTransitNetwork();
        TransitNetworks.install(transit);
        events.addListener(transit::tick);
        events.addListener((ServerStoppedEvent event) -> {
            transit.forgetServer();
            Departures.forgetServer();
        });
        CreatePackageNetwork packages = new CreatePackageNetwork();
        PackageNetworks.install(packages);
        BlockSeats.install(PackageNetworks::get);
        events.addListener(packages::tick);
        events.addListener((ServerStoppedEvent event) -> packages.forgetServer());
    }
}
