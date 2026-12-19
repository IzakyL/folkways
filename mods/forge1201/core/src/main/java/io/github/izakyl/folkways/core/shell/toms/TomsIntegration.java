package io.github.izakyl.folkways.core.shell.toms;

import com.tom.storagemod.block.AbstractStorageTerminalBlock;
import com.tom.storagemod.gui.StorageTerminalMenu;
import com.tom.storagemod.tile.InventoryCableConnectorBlockEntity;
import com.tom.storagemod.tile.InventoryConnectorBlockEntity;
import com.tom.storagemod.tile.StorageTerminalBlockEntity;
import com.tom.storagemod.util.FilteredInventoryHandler;
import com.tom.storagemod.util.IProxy;
import com.tom.storagemod.util.InfoHandler;
import com.tom.storagemod.util.MultiItemHandler;
import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.facility.api.control.ItemPort;
import io.github.izakyl.folkways.core.shell.mixin.toms.TomsMenuAccessor;
import io.github.izakyl.folkways.core.shell.storage.NativeCells;
import io.github.izakyl.folkways.core.shell.storage.ProxyPort;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;

public final class TomsIntegration {

    private static final Set<String> REFUSED = Set.of("ts.inventory_proxy", "ts.level_emitter",
        "ts.inventory_hopper_basic", "ts.open_crate");

    private TomsIntegration() {
    }

    public static void install() {
        Ports.registerItem(new ResourceLocation("folkways_core", "toms_storage"),
            Ports.SPECIFIC, TomsIntegration::at);
    }

    /** Whether a menu shows a storage or crafting terminal; true on either side. */
    public static boolean terminal(AbstractContainerMenu menu) {
        return menu instanceof StorageTerminalMenu;
    }

    public static List<StorageTerminalMenu.SlotStorage> slots(StorageTerminalMenu menu) {
        return ((TomsMenuAccessor) menu).folkways$slots();
    }

    /** The terminal block a server-side terminal menu shows, wireless terminals included. */
    public static Optional<WorldPos> terminalAt(AbstractContainerMenu menu) {
        if (!(menu instanceof StorageTerminalMenu shown)) {
            return Optional.empty();
        }
        StorageTerminalBlockEntity terminal = shown.getTerminal();
        if (terminal == null || !(terminal.getLevel() instanceof ServerLevel level) || terminal.isRemoved()) {
            return Optional.empty();
        }
        return Optional.of(WorldPos.of(level, terminal.getBlockPos()));
    }

    private static Optional<ItemPort> at(ServerLevel level, BlockPos pos) {
        WorldPos home = WorldPos.of(level, pos);
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock());
        if (!id.getNamespace().equals("toms_storage")) {
            return Optional.empty();
        }
        if (REFUSED.contains(id.getPath())) {
            return Optional.of(NativeCells.refused(home, "buffer"));
        }
        if (id.getPath().equals("ts.inventory_cable_connector_filtered")) {
            return Optional.of(NativeCells.refused(home, "filtered"));
        }
        var entity = level.getBlockEntity(pos);
        IItemHandler access;
        if (entity instanceof InventoryConnectorBlockEntity connector) {
            access = connector.getInventory().orElse(null);
        } else if (entity instanceof InventoryCableConnectorBlockEntity cable) {
            if (cable.isRemote() || cable.getBeaconLevel() > 0) {
                return Optional.of(NativeCells.refused(home, "remote"));
            }
            access = cable.getCapability(ForgeCapabilities.ITEM_HANDLER).orElse(null);
        } else if (entity instanceof StorageTerminalBlockEntity terminal) {
            // The terminal refreshes its item cache only while someone has the menu open.
            // Probe the same facing capability so residents can also work at a closed terminal.
            var state = terminal.getBlockState();
            Direction facing = switch (state.getValue(AbstractStorageTerminalBlock.TERMINAL_POS)) {
                case UP -> Direction.UP;
                case DOWN -> Direction.DOWN;
                default -> state.getValue(AbstractStorageTerminalBlock.FACING);
            };
            BlockPos attached = pos.relative(facing);
            var target = level.hasChunkAt(attached) ? level.getBlockEntity(attached) : null;
            if (target instanceof InventoryCableConnectorBlockEntity cable
                    && (cable.isRemote() || cable.getBeaconLevel() > 0)) {
                return Optional.of(NativeCells.refused(home, "remote"));
            }
            access = target == null ? null
                : target.getCapability(ForgeCapabilities.ITEM_HANDLER, facing.getOpposite()).orElse(null);
        } else {
            return Optional.empty();
        }
        access = IProxy.resolve(access);
        if (access instanceof FilteredInventoryHandler) {
            return Optional.of(NativeCells.refused(home, "filtered"));
        }
        if (!(access instanceof MultiItemHandler merged)) {
            return Optional.of(NativeCells.refused(home, "disconnected"));
        }
        List<WorldPos> members = new ArrayList<>();
        String refusal = collect(level, merged, members, new HashSet<>());
        return Optional.of(refusal == null ? new ProxyPort(home, members, !members.isEmpty())
            : NativeCells.refused(home, refusal));
    }

    // Both sides must be weak since a block entity usually owns its capability.
    private static final Map<LazyOptional<?>, WeakReference<BlockEntity>> OWNERS = new WeakHashMap<>();

    public static synchronized void remember(LazyOptional<?> handler, BlockEntity block) {
        if (block.getLevel() instanceof ServerLevel) {
            OWNERS.put(handler, new WeakReference<>(block));
        }
    }

    private static synchronized String collect(ServerLevel level, MultiItemHandler network, List<WorldPos> members,
                                               Set<MultiItemHandler> seen) {
        if (!seen.add(network)) {
            return null;
        }
        for (var handle : network.getHandlers()) {
            if (handle == InfoHandler.INSTANCE) {
                continue;
            }
            IItemHandler handler = handle.orElse(null);
            if (handler == null) {
                return "disconnected";
            }
            handler = IProxy.resolve(handler);
            if (handler instanceof FilteredInventoryHandler) {
                return "filtered";
            }
            if (handler instanceof MultiItemHandler next) {
                String refusal = collect(level, next, members, seen);
                if (refusal != null) {
                    return refusal;
                }
                continue;
            }
            var reference = OWNERS.get(handle);
            BlockEntity block = reference == null ? null : reference.get();
            if (block == null || block.isRemoved()) {
                return "unmapped";
            }
            if (block.getLevel() != level) {
                return "remote";
            }
            members.add(WorldPos.of(level, block.getBlockPos()));
        }
        return null;
    }
}
