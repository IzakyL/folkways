package io.github.izakyl.folkways.core.shell.ae2;

import appeng.api.crafting.PatternDetailsHelper;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import java.util.function.Supplier;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;

public final class Ae2Bindings {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "folkways_core");

    private Ae2Bindings() {
    }

    static Supplier<Item> pattern() {
        return ITEMS.register("network_pattern", () -> new Item(new Item.Properties().stacksTo(1)));
    }

    public static void install(IEventBus bus) {
        Ae2Integration.install();
        ITEMS.register(bus);
        bus.addListener((FMLCommonSetupEvent event) ->
            event.enqueueWork(() -> PatternDetailsHelper.registerDecoder(ColonyPattern.DECODER)));
        bus.addListener(Ae2Integration::declare);
        bus.addListener(Ae2NetworkService::register);
        MinecraftForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> Tally.stopped(event.getServer()));
    }
}
