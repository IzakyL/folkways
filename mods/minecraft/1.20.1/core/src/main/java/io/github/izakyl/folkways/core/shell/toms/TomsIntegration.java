package io.github.izakyl.folkways.core.shell.toms;

import com.tom.storagemod.block.AbstractStorageTerminalBlock;
import com.tom.storagemod.gui.StorageTerminalMenu;
import com.tom.storagemod.tile.InventoryCableConnectorBlockEntity;
import com.tom.storagemod.tile.InventoryConnectorBlockEntity;
import com.tom.storagemod.tile.StorageTerminalBlockEntity;
import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.facility.api.control.ItemPort;
import io.github.izakyl.folkways.core.shell.mixin.toms.TomsMenuAccessor;
import io.github.izakyl.folkways.core.shell.storage.NativeCells;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.AbstractContainerMenu;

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
        if (entity instanceof InventoryConnectorBlockEntity connector) {
            return TomsStorage.connector(level, home, connector);
        } else if (entity instanceof InventoryCableConnectorBlockEntity cable) {
            if (cable.isRemote() || cable.getBeaconLevel() > 0) {
                return Optional.of(NativeCells.refused(home, "remote"));
            }
            return TomsStorage.attached(level, home, cable, null);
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
            return TomsStorage.attached(level, home, target, facing.getOpposite());
        }
        return Optional.empty();
    }
}
