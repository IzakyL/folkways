package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.vanilla.carts.CartEvents;
import io.github.izakyl.folkways.vanilla.cookery.CookeryPlugin;
import io.github.izakyl.folkways.vanilla.create.CreateEvents;
import io.github.izakyl.folkways.vanilla.create.VanillaCreateConfig;
import io.github.izakyl.folkways.vanilla.create.VaultReadings;
import io.github.izakyl.folkways.vanilla.create.firefighting.FirefightingIntegration;
import io.github.izakyl.folkways.vanilla.create.rail.domain.RailPackets;
import io.github.izakyl.folkways.vanilla.droppod.DropPodContent;
import io.github.izakyl.folkways.vanilla.epicfight.ResidentEpicFightIntegration;
import io.github.izakyl.folkways.vanilla.tacz.TaczResidentIntegration;
import io.github.izakyl.folkways.vanilla.upgrade.VanillaUpgrades;
import io.github.izakyl.folkways.vanilla.warfare.WarfareResidentIntegration;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;

@Mod(FolkwaysVanillaMod.ID)
public final class FolkwaysVanillaMod extends VanillaLifecycle {
    public FolkwaysVanillaMod(IEventBus modBus, ModContainer container) {
        VanillaUpgrades.register();
        registerState(modBus, container);
        if (ModList.get().isLoaded("create")) {
            PlayChannel.listen(modBus, RailPackets::register);
        }
        if (OptionalIntegrations.CREATE.enabled()) {
            VanillaCreateConfig.register(container);
            VaultReadings.install();
            CreateEvents.install(modBus);
        }
        if (OptionalIntegrations.FIREFIGHTING.enabled()) {
            FirefightingIntegration.install(modBus);
        }
        installWork(modBus, container);
        DropPodContent.install(modBus);
        if (OptionalIntegrations.TACZ.enabled()) {
            TaczResidentIntegration.install(modBus, container);
        }
        if (OptionalIntegrations.SUPERB_WARFARE.enabled()) {
            WarfareResidentIntegration.install(modBus);
        }
        if (OptionalIntegrations.COOKERY.enabled()) {
            CookeryPlugin.install(modBus);
        }
        if (OptionalIntegrations.CARTS.enabled()) {
            CartEvents.install(modBus);
        }
        if (OptionalIntegrations.EPIC_FIGHT.enabled()) {
            ResidentEpicFightIntegration.install(modBus);
        }
    }
}
