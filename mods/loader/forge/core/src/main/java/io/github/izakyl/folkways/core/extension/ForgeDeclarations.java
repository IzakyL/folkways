package io.github.izakyl.folkways.core.extension;

import io.github.izakyl.folkways.core.base.persist.upgrade.Upgrades;
import io.github.izakyl.folkways.core.colony.charter.CharterCommands;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.colony.charter.FtbTeams;
import io.github.izakyl.folkways.core.colony.charter.PlayerChoice;
import io.github.izakyl.folkways.core.colony.charter.Teams;
import io.github.izakyl.folkways.core.colony.internal.Contributions;
import io.github.izakyl.folkways.core.effect.perk.PerkPool;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.extension.api.Relating;
import io.github.izakyl.folkways.core.plan.internal.Refinements;
import io.github.izakyl.folkways.core.resident.api.Participations;
import io.github.izakyl.folkways.core.resident.api.ResidentKinds;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.travel.api.Passages;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.ModLoader;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

public final class ForgeDeclarations {
    private ForgeDeclarations() {
    }

    public static void install(IEventBus bus) {
        bus.addListener(ForgeDeclarations::setup);
        PlayerChoice.install();
        MinecraftForge.EVENT_BUS.addListener(CharterCommands::register);
        MinecraftForge.EVENT_BUS.addListener(ForgeDeclarations::tick);
    }

    private static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            Charters.tick(event.getServer());
        }
    }

    private static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            if (ModList.get().isLoaded(FtbTeams.MOD_ID)) {
                Teams.install(new FtbTeams());
            }
            Upgrades.freeze();
            ModLoader loader = ModLoader.get();
            loader.postEventWrapContainerInModOrder(new Declaring(Refinements::register,
                Contributions::urges, Contributions::colony));
            Relating relating = new Relating();
            try {
                loader.postEventWrapContainerInModOrder(relating);
            } finally {
                relating.close();
            }
            PerkPool.verify(Vocations.ids());
            var declared = Stream.of(
                    Contributions.ids().stream().map(Stake::urge),
                    Vocations.ids().stream().map(Stake::vocation),
                    Passages.ids().stream().map(Stake::passage))
                .flatMap(stakes -> stakes)
                .collect(Collectors.toSet());
            Participations.verify(ResidentKinds.ids(), declared);
            ResidentKinds.verify();
        });
    }
}
