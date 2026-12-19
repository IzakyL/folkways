package io.github.izakyl.folkways.core;

import io.github.izakyl.folkways.core.upgrade.CoreUpgrades;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

@Mod(FolkwaysCoreMod.CORE_ID)
public final class FolkwaysCoreMod extends CoreLifecycle {
    public FolkwaysCoreMod(IEventBus modBus, ModContainer container) {
        CoreBootstrap.registerState();
        CoreUpgrades.register();
        registerState(modBus);
        installWork(container);
        CoreBootstrap.installWorld();
        listen(modBus);
    }
}
