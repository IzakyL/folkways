package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.effect.perk.PerkPool;
import io.github.izakyl.folkways.core.resident.api.PathProbes;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.vanilla.chiselsandbits.CandBPatterns;
import io.github.izakyl.folkways.vanilla.combat.FacilityEngagements;
import io.github.izakyl.folkways.vanilla.golems.GolemWork;
import io.github.izakyl.folkways.vanilla.person.walk.ResidentPathNavigation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;

/** Built-in resident work is independent of optional mod integrations. */
public abstract class VanillaLifecycle {
    public static final String ID = "folkways_vanilla";

    protected final void registerState(IEventBus modBus, ModContainer container) {
        PathProbes.install(ResidentPathNavigation::new);
        FacilityEngagements.install();
        if (OptionalIntegrations.MODULAR_GOLEMS.enabled()) {
            modBus.addListener(GolemWork::relate);
        }
        if (OptionalIntegrations.CHISELS_AND_BITS.enabled()) {
            CandBPatterns.install(modBus, container);
        }
    }

    protected final void installWork(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, FolkwaysVanillaConfig.SPEC);
        // The quick hands read their ladders from this config, so its loading grants them again.
        modBus.addListener(ModConfigEvent.Loading.class, event -> {
            if (event.getConfig().getSpec() == FolkwaysVanillaConfig.SPEC) {
                PerkPool.regrant();
            }
        });
        modBus.addListener(ModConfigEvent.Reloading.class, event -> {
            if (event.getConfig().getSpec() == FolkwaysVanillaConfig.SPEC) {
                PerkPool.regrant();
            }
        });
        BuiltinPlugins.install(modBus);
        io.github.izakyl.folkways.vanilla.toms.TomsOrdersPlugin.install(modBus);
    }
}
