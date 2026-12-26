package io.github.izakyl.folkways.core.shell.curios;

import io.github.izakyl.folkways.core.resident.api.Body;
import java.util.Optional;
import net.neoforged.neoforge.network.PacketDistributor;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.common.network.server.sync.SPacketSyncCurios;

final class CurioSlots {
    private CurioSlots() {
    }

    static Optional<ICuriosItemHandler> inventory(Body body) {
        return CuriosApi.getCuriosInventory(body.mob());
    }

    static void sync(Body body, ICuriosItemHandler inventory) {
        var packet = new SPacketSyncCurios(body.mob().getId(), inventory.getCurios());
        PacketDistributor.sendToPlayersTrackingEntity(body.mob(), packet);
    }
}
