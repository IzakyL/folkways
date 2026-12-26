package io.github.izakyl.folkways.core.shell.toms;

import com.tom.storagemod.tile.InventoryConnectorBlockEntity;
import com.tom.storagemod.util.FilteredInventoryHandler;
import com.tom.storagemod.util.IProxy;
import com.tom.storagemod.util.InfoHandler;
import com.tom.storagemod.util.MultiItemHandler;
import io.github.izakyl.folkways.core.facility.api.control.ItemPort;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Optional;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;

public final class TomsStorage implements TomsMembers.Access<LazyOptional<?>, IItemHandler> {
    private static final TomsMembers<LazyOptional<?>, IItemHandler> MEMBERS =
        new TomsMembers<>(new TomsStorage(), InfoHandler.INSTANCE);

    private TomsStorage() {
    }

    static Optional<ItemPort> connector(ServerLevel level, WorldPos home, InventoryConnectorBlockEntity connector) {
        return MEMBERS.port(level, home, connector.getInventory().orElse(null));
    }

    static Optional<ItemPort> attached(ServerLevel level, WorldPos home, BlockEntity target, Direction side) {
        return MEMBERS.port(level, home, target == null ? null : target.getCapability(ForgeCapabilities.ITEM_HANDLER, side).orElse(null));
    }

    public static void remember(LazyOptional<?> handle, BlockEntity block) {
        MEMBERS.remember(handle, block);
    }

    @Override
    public IItemHandler resolve(IItemHandler inventory) {
        return IProxy.resolve(inventory);
    }

    @Override
    public boolean filtered(IItemHandler inventory) {
        return inventory instanceof FilteredInventoryHandler;
    }

    @Override
    public Iterable<? extends LazyOptional<?>> children(IItemHandler inventory) {
        return inventory instanceof MultiItemHandler merged ? merged.getHandlers() : null;
    }

    @Override
    public IItemHandler inventory(LazyOptional<?> handle) {
        return (IItemHandler) handle.orElse(null);
    }
}
