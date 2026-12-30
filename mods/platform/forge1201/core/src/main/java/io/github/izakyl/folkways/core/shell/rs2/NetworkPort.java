package io.github.izakyl.folkways.core.shell.rs2;

import com.refinedmods.refinedstorage.api.network.INetwork;
import com.refinedmods.refinedstorage.api.network.node.INetworkNode;
import com.refinedmods.refinedstorage.api.storage.AccessType;
import com.refinedmods.refinedstorage.api.storage.disk.IStorageDisk;
import com.refinedmods.refinedstorage.api.util.Action;
import com.refinedmods.refinedstorage.api.util.IComparer;
import com.refinedmods.refinedstorage.apiimpl.network.node.StorageMonitorNetworkNode;
import io.github.izakyl.folkways.core.facility.api.control.ItemPort;
import io.github.izakyl.folkways.core.facility.api.control.PortIdentity;
import io.github.izakyl.folkways.core.facility.api.control.PortReader;
import io.github.izakyl.folkways.core.facility.api.control.Pull;
import io.github.izakyl.folkways.core.facility.api.control.Room;
import io.github.izakyl.folkways.core.facility.api.control.SlotWindow;
import io.github.izakyl.folkways.core.facility.api.control.TransferResult;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

public final class NetworkPort implements ItemPort {

    private final ServerLevel level;
    private final BlockPos pos;
    private final INetworkNode node;
    private final Set<Operation> operations;
    private final boolean craft;
    private final boolean buffer;

    NetworkPort(ServerLevel level, BlockPos pos, INetworkNode node, Set<Operation> operations,
                boolean craft, boolean buffer) {
        this.level = level;
        this.pos = pos.immutable();
        this.node = node;
        this.operations = Set.copyOf(operations);
        this.craft = craft;
        this.buffer = buffer;
    }

    public INetworkNode node() {
        return node;
    }

    boolean crafts() {
        return craft;
    }

    boolean buffer() {
        return buffer;
    }

    INetwork storage() {
        return node.getNetwork();
    }

    Optional<ItemStack> filter() {
        if (node instanceof StorageMonitorNetworkNode monitor) {
            return Optional.of(monitor.getItemFilters().getStackInSlot(0)).filter(stack -> !stack.isEmpty());
        }
        return Optional.empty();
    }

    boolean fuzzy() {
        return node instanceof StorageMonitorNetworkNode monitor
            && (monitor.getCompare() & IComparer.COMPARE_NBT) == 0;
    }

    boolean allowsCraft(ItemStack stack) {
        return filter().map(item -> ItemStack.isSameItemSameTags(item, stack)).orElse(true);
    }

    boolean allows(ItemStack stack) {
        return allowsCraft(stack) || fuzzy() && filter().filter(item -> item.is(stack.getItem())).isPresent();
    }

    @Override
    public WorldPos anchor() {
        return identity().home();
    }

    @Override
    public PortIdentity identity() {
        WorldPos at = WorldPos.of(level, pos);
        return node == null || node.getNetwork() == null ? PortIdentity.block(at)
            : new PortIdentity(Rs2Devices.key(node.getNetwork()), at);
    }

    @Override
    public Optional<Component> unavailable(ServerLevel level) {
        if (buffer) {
            return Optional.of(Rs2Devices.reason("buffer"));
        }
        if (node == null || node.getNetwork() == null) {
            return Optional.of(Rs2Devices.reason("disconnected"));
        }
        if (!node.isActive() || !storage().canRun()) {
            return Optional.of(Rs2Devices.reason("unpowered"));
        }
        if (node instanceof StorageMonitorNetworkNode monitor
                && (monitor.getType() != com.refinedmods.refinedstorage.blockentity.config.IType.ITEMS || filter().isEmpty())) {
            return Optional.of(Rs2Devices.reason("unconfigured"));
        }
        return Optional.empty();
    }

    @Override
    public Set<Operation> operations() {
        return operations;
    }

    List<PortReader.Entry> stock() {
        return Transfers.snapshot(storage()).entrySet().stream()
            .map(entry -> new PortReader.Entry(Goods.display(entry.getKey()), entry.getValue())).toList();
    }

    @Override
    public PortReader reader(ServerLevel world, Optional<SlotWindow> window) {
        if (window.isPresent()) {
            return PortReader.EMPTY;
        }
        boolean usable = valid(world);
        var cursor = (usable ? stock() : List.<PortReader.Entry>of()).iterator();
        return new PortReader() {
            private final List<Entry> entries = new ArrayList<>();
            private boolean finished;

            @Override
            public boolean step(int budget) {
                for (int work = 0; work < budget && cursor.hasNext(); work++) {
                    entries.add(cursor.next());
                }
                finished = !cursor.hasNext();
                return finished;
            }

            @Override
            public PortReading result() {
                if (!finished) {
                    throw new IllegalStateException("network reading is not finished");
                }
                return new PortReading(entries, Optional.empty(), usable ? room() : Room.NONE, Set.of(), true);
            }
        };
    }

    Room.Pool room() {
        long free = 0;
        for (var store : storage().getItemStorageCache().getStorages()) {
            if (store.getAccessType() != AccessType.EXTRACT && store instanceof IStorageDisk<?> disk) {
                long capacity = disk.getCapacity();
                free += capacity < 0 ? Integer.MAX_VALUE : Math.max(0, capacity - disk.getStored());
            }
        }
        return new Room.Pool(free, free);
    }

    @Override
    public TransferResult take(ServerLevel world, List<Pull> requested, Optional<SlotWindow> window, boolean simulate) {
        if (!valid(world)) {
            return new TransferResult.Refused(TransferResult.Why.UNUSABLE);
        }
        if (!operations.contains(Operation.TAKE)
                || window.isPresent()) {
            return new TransferResult.Refused(TransferResult.Why.NOT_ALLOWED);
        }
        return Transfers.take(level, pos, storage(), requested, this::allows, simulate);
    }

    @Override
    public TransferResult put(ServerLevel world, List<ItemStack> goods, Optional<SlotWindow> window, boolean simulate) {
        if (!valid(world)) {
            return new TransferResult.Refused(TransferResult.Why.UNUSABLE);
        }
        if (!operations.contains(Operation.PUT) || window.isPresent()
                || goods.stream().anyMatch(stack -> !stack.isEmpty() && !allowsCraft(stack))) {
            return new TransferResult.Refused(TransferResult.Why.NOT_ALLOWED);
        }
        return Transfers.put(level, pos, storage(), goods, room(), simulate);
    }


    long returnStack(ItemStack stack) {
        return Transfers.insert(storage(), Goods.specOf(stack), stack.getCount(), Action.PERFORM);
    }

    Optional<ItemSpec> filterSpec() {
        return filter().map(Goods::specOf);
    }
}
