package io.github.izakyl.folkways.vanilla.chiselsandbits;

import io.github.izakyl.folkways.core.base.PlatformIds;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.event.AddPackFindersEvent;

public final class CandBPatterns {
    private CandBPatterns() {
    }

    public static void install(IEventBus bus, ModContainer container) {
        var location = PlatformIds.of(container.getModId(), "chiselsandbits");
        bus.addListener(AddPackFindersEvent.class, event -> event.addPackFinders(location, PackType.SERVER_DATA,
            Component.literal("Folkways Chisels & Bits patterns"), PackSource.BUILT_IN, true, Pack.Position.TOP));
    }
}
