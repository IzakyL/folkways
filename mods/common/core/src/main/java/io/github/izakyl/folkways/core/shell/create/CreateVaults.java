package io.github.izakyl.folkways.core.shell.create;

import com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.facility.api.Ports;
import io.github.izakyl.folkways.core.facility.api.control.PortIdentity;
import io.github.izakyl.folkways.core.shell.storage.CellPort;
import io.github.izakyl.folkways.core.shell.storage.StorageTraits;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Optional;

/**
 * A whole item vault as one store at its controller. Create offers the vault's inventory only as a sided capability,
 * which leaves no default item part; the controller answers once for the combined inventory.
 */
final class CreateVaults {

    private CreateVaults() {
    }

    static void install() {
        Ports.registerItem(PlatformIds.of("folkways_core", "create/item_vault"), Ports.SPECIFIC,
            (level, cell) -> {
                if (!(level.getBlockEntity(cell) instanceof ItemVaultBlockEntity vault) || !vault.isController()) {
                    return Optional.empty();
                }
                var slots = VaultSlots.of(level, cell);
                if (slots.isEmpty()) {
                    return Optional.empty();
                }
                return Optional.of(new CellPort(PortIdentity.block(WorldPos.of(level, cell)), slots,
                    () -> StorageTraits.PLAIN, true));
            });
    }
}
