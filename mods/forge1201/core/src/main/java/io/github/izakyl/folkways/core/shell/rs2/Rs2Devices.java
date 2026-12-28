package io.github.izakyl.folkways.core.shell.rs2;

import com.refinedmods.refinedstorage.api.network.INetwork;
import com.refinedmods.refinedstorage.blockentity.DiskManipulatorBlockEntity;
import com.refinedmods.refinedstorage.blockentity.InterfaceBlockEntity;
import com.refinedmods.refinedstorage.blockentity.NetworkNodeBlockEntity;
import com.refinedmods.refinedstorage.blockentity.StorageMonitorBlockEntity;
import com.refinedmods.refinedstorage.blockentity.grid.GridBlockEntity;
import io.github.izakyl.folkways.core.facility.api.control.Port;
import io.github.izakyl.folkways.core.shell.crafting.CraftRefusals;
import io.github.izakyl.folkways.core.shell.crafting.TakeNode;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

/** Access to Refined Storage network devices. */
public final class Rs2Devices {

    static final TagKey<Block> TAKE = tag("take");
    static final TagKey<Block> PUT = tag("put");
    static final TagKey<Block> CRAFT = tag("craft");

    static final TakeNode.Source<NetworkPort> COLLECTION = new TakeNode.Source<>(
        Rs2Integration.OWNER, Rs2Devices::at, CraftRefusals.RS2.noDevice(), CraftRefusals.RS2.noStock());

    private Rs2Devices() {
    }

    private static TagKey<Block> tag(String name) {
        return TagKey.create(Registries.BLOCK,
            new ResourceLocation("folkways_core", "network_access/" + name));
    }

    static Optional<NetworkPort> at(ServerLevel level, BlockPos pos) {
        var entity = level.getBlockEntity(pos);
        // These buffers replenish, drain or transform their own contents. Never expose their item handlers.
        if (entity instanceof InterfaceBlockEntity || entity instanceof DiskManipulatorBlockEntity) {
            return Optional.of(new NetworkPort(level, pos, null, Set.of(), false, true));
        }
        var state = level.getBlockState(pos);
        if ((!state.is(TAKE) && !state.is(PUT) && !state.is(CRAFT))
                || !(entity instanceof GridBlockEntity || entity instanceof StorageMonitorBlockEntity)) {
            return Optional.empty();
        }
        var node = ((NetworkNodeBlockEntity<?>) entity).getNode();
        EnumSet<Port.Operation> operations = EnumSet.noneOf(Port.Operation.class);
        if (state.is(TAKE)) {
            operations.add(Port.Operation.TAKE);
        }
        if (state.is(PUT)) {
            operations.add(Port.Operation.PUT);
        }
        return Optional.of(new NetworkPort(level, pos, node, operations, state.is(CRAFT), false));
    }

    // Both sides of a split must change identity, even when RS retains the old Network on one side.
    public record NetworkKey(UUID network, Set<UUID> members) {
        public NetworkKey {
            members = Set.copyOf(members);
        }
    }

    private static final Map<Object, UUID> IDENTITIES = new WeakHashMap<>();

    static NetworkKey key(INetwork network) {
        Set<UUID> members = new HashSet<>();
        for (var entry : network.getNodeGraph().all()) {
            members.add(IDENTITIES.computeIfAbsent(entry.getNode(), ignored -> UUID.randomUUID()));
        }
        return new NetworkKey(IDENTITIES.computeIfAbsent(network, ignored -> UUID.randomUUID()), members);
    }

    static Component reason(String name) {
        return Component.translatable("folkways.rs2." + name);
    }
}
