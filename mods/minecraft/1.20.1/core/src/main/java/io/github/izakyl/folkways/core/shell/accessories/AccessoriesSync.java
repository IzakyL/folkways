package io.github.izakyl.folkways.core.shell.accessories;

import io.wispforest.accessories.AccessoriesInternals;
import io.wispforest.accessories.endec.NbtMapCarrier;
import io.wispforest.accessories.impl.AccessoriesHolderImpl;
import io.wispforest.accessories.networking.client.SyncEntireContainer;
import io.wispforest.endec.SerializationContext;
import net.minecraft.world.entity.LivingEntity;

final class AccessoriesSync {
    private AccessoriesSync() {
    }

    static void send(LivingEntity wearer, AccessoriesHolderImpl holder) {
        var data = NbtMapCarrier.of();
        holder.write(data, SerializationContext.empty());
        AccessoriesInternals.getNetworkHandler().sendToTrackingAndSelf(wearer,
            new SyncEntireContainer(wearer.getId(), data));
    }
}
