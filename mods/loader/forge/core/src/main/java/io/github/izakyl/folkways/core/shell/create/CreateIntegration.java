package io.github.izakyl.folkways.core.shell.create;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.shell.create.actuator.CreateActuators;
import io.github.izakyl.folkways.core.shell.create.build.CreateSchematicPlacement;
import io.github.izakyl.folkways.core.shell.create.build.CreateTrack;
import io.github.izakyl.folkways.core.shell.create.dispatch.CreatePackageNetwork;
import io.github.izakyl.folkways.core.shell.create.dispatch.PackageNetworks;
import io.github.izakyl.folkways.core.shell.create.elevator.ElevatorShafts;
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
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent.ServerTickEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

public final class CreateIntegration {
    public static final String CONFIG = "folkways_core-create-server.toml";

    private CreateIntegration() {
    }

    public static void install(IEventBus bus, FMLJavaModLoadingContext container) {
        RailCargo.install();
        RailDrive.install();
        container.registerConfig(ModConfig.Type.SERVER, FolkwaysCreateConfig.SPEC, CONFIG);
        CreateTrack.install();
        var events = MinecraftForge.EVENT_BUS;
        events.addListener((EntityJoinLevelEvent event) -> ElevatorShafts.joined(event.getLevel(), event.getEntity()));
        events.addListener((EntityLeaveLevelEvent event) -> ElevatorShafts.left(event.getLevel(), event.getEntity()));
        events.addListener((TickEvent.LevelTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) {
                ElevatorShafts.tick(event.level);
            }
        });
        events.addListener((LevelEvent.Unload event) -> ElevatorShafts.unload(event.getLevel()));
        CreateActuators.install();
        CreateCranks.install();
        CreateMechanisms.install();
        CreateFans.install();
        SchematicPrinter.install(new CreateSchematicPlacement());
        bus.addListener((Declaring event) -> event.passage(new RailPassage()));
        bus.addListener((FMLCommonSetupEvent event) ->
            event.enqueueWork(() -> Keepouts.install(Trackways.class, new Trackways())));
        CreateTransitNetwork transit = new CreateTransitNetwork();
        TransitNetworks.install(transit);
        events.addListener((ServerTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) {
                transit.tick(event.getServer());
            }
        });
        events.addListener((ServerStoppedEvent event) -> {
            transit.forgetServer();
            CreateCranks.forgetServer();
            Departures.forgetServer();
        });
        CreatePackageNetwork packages = new CreatePackageNetwork();
        PackageNetworks.install(packages);
        BlockSeats.install(PackageNetworks::get);
        events.addListener((ServerTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) {
                packages.tick(event.getServer());
            }
        });
        events.addListener((ServerStoppedEvent event) -> packages.forgetServer());
    }
}
