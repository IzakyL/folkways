package io.github.izakyl.folkways.core;

import io.github.izakyl.folkways.core.base.ModBootstrap;
import io.github.izakyl.folkways.core.shell.WornGear;
import io.github.izakyl.folkways.core.shell.chiselsandbits.upgrade.CarvingUpgrades;
import io.github.izakyl.folkways.core.shell.golems.upgrade.GolemsUpgrades;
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
        GolemsUpgrades.register();
        CarvingUpgrades.register();
        registerCarvingConfigs();
        installGolems(modBus);
        installCarving(modBus, container);
        installWork(container);
        installCurios();
        installTerminals();
        installNetworks(modBus);
        if (ModBootstrap.client()) {
            WornGear.install();
        }
        CoreBootstrap.installWorld();
        listen(modBus);
    }
}
