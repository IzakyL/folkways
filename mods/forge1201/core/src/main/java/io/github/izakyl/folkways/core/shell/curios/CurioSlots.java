package io.github.izakyl.folkways.core.shell.curios;

import io.github.izakyl.folkways.core.resident.api.Body;
import java.util.Optional;
import net.minecraftforge.network.PacketDistributor;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.common.network.NetworkHandler;
import top.theillusivec4.curios.common.network.server.sync.SPacketSyncCurios;

final class CurioSlots {
    private CurioSlots() {
    }

    static Optional<ICuriosItemHandler> inventory(Body body) {
        return CuriosApi.getCuriosInventory(body.mob()).resolve();
    }

    static void sync(Body body, ICuriosItemHandler inventory) {
        var packet = new SPacketSyncCurios(body.mob().getId(), inventory.getCurios());
        NetworkHandler.INSTANCE.send(PacketDistributor.TRACKING_ENTITY.with(body::mob), packet);
    }
}
