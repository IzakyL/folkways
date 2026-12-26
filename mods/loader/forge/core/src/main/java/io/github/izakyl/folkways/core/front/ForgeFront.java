package io.github.izakyl.folkways.core.front;

import io.github.izakyl.folkways.core.front.engine.Enrollments;
import io.github.izakyl.folkways.core.front.engine.FrontLifecycle;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.net.ColonyOverviews;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.minecraftforge.network.NetworkRegistry;

public final class ForgeFront {
    private ForgeFront() {
    }

    public static void install(IEventBus modBus) {
        FrontLifecycle.install();
        modBus.addListener(FrontLifecycle::declare);
        modBus.addListener((FMLLoadCompleteEvent event) -> event.enqueueWork(ForgeFront::checkVocationOrder));
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(Enrollments::gather));
        MinecraftForge.EVENT_BUS.addListener((TagsUpdatedEvent event) -> ColonyFront.toolsReloaded());
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            ColonyOverviews.forgetServer();
            ColonyFront.forgetAll();
        });
    }

    // Forge checks the ordered declaration fingerprint in the login handshake, before binding UI indices.
    private static void checkVocationOrder() {
        byte[] order = Vocations.ids().toString().getBytes(StandardCharsets.UTF_8);
        String fingerprint = UUID.nameUUIDFromBytes(order).toString();
        NetworkRegistry.newSimpleChannel(new ResourceLocation("folkways_core", "vocation_order"),
            () -> fingerprint, fingerprint::equals, fingerprint::equals);
    }
}
