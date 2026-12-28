package io.github.izakyl.folkways.core.shell.rs2;

import io.github.izakyl.folkways.core.colony.api.PackPlans;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.front.api.Enrollment;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.inventory.api.port.StoreAccess;
import io.github.izakyl.folkways.core.shell.crafting.NetworkPanel;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.IEventBus;

public final class Rs2Integration {
    static final ResourceLocation OWNER = new ResourceLocation("folkways_core", "rs2_network");

    private Rs2Integration() {
    }

    public static void install(IEventBus bus) {
        NetworkPanel.side(colony -> colony.service(OWNER, NetworkPresence.class).map(NetworkPresence::panel));
        MinecraftForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> Tally.stopped(event.getServer()));
        bus.addListener((Registering event) -> {
            event.enrollment(WorkshopService.OWNER, Enrollment.none());
            event.panel(WorkshopService.OWNER, colony ->
                colony.service(OWNER, NetworkPresence.class).map(presence -> presence.crafting.service));
        });
        bus.addListener((Declaring event) -> {
            PackPlans.add((colony, body) -> colony.service(OWNER, NetworkPresence.class)
                .map(presence -> presence.crafting.service.planned(body.id())).orElse(List.of()));
            Ports.registerItem(OWNER, Ports.SPECIFIC, (level, pos) -> Rs2Devices.at(level, pos).map(port -> port));
            StoreAccess.registerLocalRules((level, pos) -> Rs2Devices.at(level, pos).isPresent());
            event.colony(OWNER, scope -> {
                scope.activeWhileStores();
                NetworkPresence presence = new NetworkPresence(scope.colony());
                scope.share(presence);
                scope.tick(presence::tick);
                scope.closed(why -> presence.close());
            });
        });
    }
}
