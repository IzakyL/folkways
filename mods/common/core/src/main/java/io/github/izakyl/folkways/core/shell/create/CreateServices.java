package io.github.izakyl.folkways.core.shell.create;

import io.github.izakyl.folkways.core.shell.create.actuator.CreateActuators;
import io.github.izakyl.folkways.core.shell.create.build.CreateTrack;
import io.github.izakyl.folkways.core.shell.create.dispatch.CreatePackageNetwork;
import io.github.izakyl.folkways.core.shell.create.dispatch.PackageNetworks;
import io.github.izakyl.folkways.core.shell.create.elevator.ElevatorShafts;
import io.github.izakyl.folkways.core.shell.create.kinetic.CreateCranks;
import io.github.izakyl.folkways.core.shell.create.kinetic.CreateFans;
import io.github.izakyl.folkways.core.shell.create.kinetic.CreateMechanisms;
import io.github.izakyl.folkways.core.shell.create.rail.domain.CreateTransitNetwork;
import io.github.izakyl.folkways.core.shell.create.rail.domain.Departures;
import io.github.izakyl.folkways.core.shell.create.rail.domain.TransitNetworks;
import io.github.izakyl.folkways.core.work.api.BlockSeats;
import io.github.izakyl.folkways.core.world.api.WorldEvents;
import net.minecraft.server.MinecraftServer;

/** One network per registration, with server-bound state cleared on shutdown. */
final class CreateServices {
    private final CreateTransitNetwork transit = new CreateTransitNetwork();
    private final CreatePackageNetwork packages = new CreatePackageNetwork();

    CreateServices() {
        TransitNetworks.install(transit);
        PackageNetworks.install(packages);
        BlockSeats.install(PackageNetworks::get);
    }

    static void installMachines() {
        CreateTrack.install();
        WorldEvents.onJoin(ElevatorShafts::joined);
        WorldEvents.onLeave(ElevatorShafts::left);
        WorldEvents.afterTick(ElevatorShafts::tick);
        WorldEvents.onUnload(ElevatorShafts::unload);
        CreateActuators.install();
        CreateCranks.install();
        CreateMechanisms.install();
        CreateVaults.install();
        CreateFans.install();
    }

    void tick(MinecraftServer server) {
        transit.tick(server);
        packages.tick(server);
    }

    void stop() {
        transit.forgetServer();
        CreateCranks.forgetServer();
        Departures.forgetServer();
        packages.forgetServer();
    }
}
