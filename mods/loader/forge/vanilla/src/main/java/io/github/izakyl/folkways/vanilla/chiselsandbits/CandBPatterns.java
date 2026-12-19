package io.github.izakyl.folkways.vanilla.chiselsandbits;

import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.event.AddPackFindersEvent;

public final class CandBPatterns {

    // The built-in data pack carrying the Chisels & Bits patterns that Vanilla ships.
    private static final String PACK_ID = "mod/folkways_vanilla:chiselsandbits";

    private CandBPatterns() {
    }

    public static void install(IEventBus bus, FMLJavaModLoadingContext context) {
        bus.addListener((AddPackFindersEvent event) -> register(event, context));
    }

    private static void register(AddPackFindersEvent event, FMLJavaModLoadingContext context) {
        if (event.getPackType() != PackType.SERVER_DATA) {
            return;
        }
        var mod = context.getContainer().getModInfo();
        var path = mod.getOwningFile().getFile().findResource("chiselsandbits");
        Pack pack = Pack.readMetaAndCreate(PACK_ID, Component.literal("Folkways Chisels & Bits patterns"), true,
            id -> new PathPackResources(id, path, true), PackType.SERVER_DATA, Pack.Position.TOP, PackSource.BUILT_IN);
        if (pack != null) {
            event.addRepositorySource(consumer -> consumer.accept(pack));
        }
    }
}
