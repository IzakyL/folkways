package io.github.izakyl.folkways.core.shell.toms;

import com.tom.storagemod.tile.InventoryConnectorBlockEntity;
import com.tom.storagemod.util.FilteredStorage;
import com.tom.storagemod.util.IProxy;
import com.tom.storagemod.util.InfoHandler;
import com.tom.storagemod.util.MergedStorage;
import io.github.izakyl.folkways.core.facility.api.control.ItemPort;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Optional;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;

public final class TomsStorage implements TomsMembers.Access<Storage<ItemVariant>, Storage<ItemVariant>> {
    private static final TomsMembers<Storage<ItemVariant>, Storage<ItemVariant>> MEMBERS =
        new TomsMembers<>(new TomsStorage(), InfoHandler.INSTANCE);

    private TomsStorage() {
    }

    static Optional<ItemPort> connector(ServerLevel level, WorldPos home, InventoryConnectorBlockEntity connector) {
        return MEMBERS.port(level, home, connector.getInventory());
    }

    static Optional<ItemPort> attached(ServerLevel level, WorldPos home, BlockEntity target, Direction side) {
        return MEMBERS.port(level, home, target == null ? null :
            ItemStorage.SIDED.find(level, target.getBlockPos(), side));
    }

    public static void remember(Storage<ItemVariant> handle, BlockEntity block) {
        MEMBERS.remember(handle, block);
    }

    @Override
    public Storage<ItemVariant> resolve(Storage<ItemVariant> inventory) {
        return IProxy.resolve(inventory);
    }

    @Override
    public boolean filtered(Storage<ItemVariant> inventory) {
        return inventory instanceof FilteredStorage;
    }

    @Override
    public Iterable<? extends Storage<ItemVariant>> children(Storage<ItemVariant> inventory) {
        return inventory instanceof MergedStorage merged ? merged.getStorages() : null;
    }

    @Override
    public Storage<ItemVariant> inventory(Storage<ItemVariant> handle) {
        return handle;
    }
}
