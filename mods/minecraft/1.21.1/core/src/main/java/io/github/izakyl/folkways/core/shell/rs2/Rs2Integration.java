package io.github.izakyl.folkways.core.shell.rs2;

import com.refinedmods.refinedstorage.api.network.Network;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.facility.api.ExternalAttachments;
import io.github.izakyl.folkways.core.inventory.api.port.StoreAccess;
import io.github.izakyl.folkways.core.shell.crafting.NetworkExtensions;
import io.github.izakyl.folkways.core.shell.crafting.NetworkPanel;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

public final class Rs2Integration {

    static final ResourceLocation OWNER = ResourceLocation.fromNamespaceAndPath("folkways_core", "rs2_network");

    static final NetworkExtensions<NetworkPort, Network> ACCESS = new NetworkExtensions<>();

    public static <T extends NetworkExtensions.Attachment<NetworkPort, Network>> Optional<T> attachment(
            Colony colony, Class<T> type) {
        return colony.service(OWNER, NetworkPresence.class).flatMap(presence -> presence.crafting.attachment)
            .filter(type::isInstance).map(type::cast);
    }

    private Rs2Integration() {
    }

    static void install() {
        Rs2NetworkService.install();
        NetworkPanel.side(colony -> colony.service(OWNER, NetworkPresence.class).map(NetworkPresence::panel));
    }

    static void declare(Declaring event) {
        Rs2NetworkService.declare(event);
        Ports.registerItem(OWNER, Ports.SPECIFIC, (level, pos) -> Rs2Devices.at(level, pos).map(port -> port));
        ExternalAttachments.register(new ExternalStorage());
        StoreAccess.registerLocalRules((level, pos) -> Rs2Devices.at(level, pos).isPresent());
        event.colony(OWNER, scope -> {
            scope.activeWhileStores();
            NetworkPresence presence = new NetworkPresence(scope.colony());
            scope.share(presence);
            scope.tick(presence::tick);
            scope.closed(why -> presence.close());
        });
    }
}
