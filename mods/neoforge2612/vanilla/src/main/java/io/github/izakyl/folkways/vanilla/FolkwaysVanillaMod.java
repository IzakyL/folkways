package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.vanilla.upgrade.VanillaUpgrades;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

@Mod(FolkwaysVanillaMod.ID)
public final class FolkwaysVanillaMod extends VanillaLifecycle {
    public FolkwaysVanillaMod(IEventBus modBus, ModContainer container) {
        VanillaUpgrades.register();
        registerState(modBus, container);
        installWork(modBus, container);
    }
}
