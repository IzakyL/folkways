package io.github.izakyl.folkways.core.front;

import io.github.izakyl.folkways.core.colony.api.KitRules;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Fronts;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.engine.Enrollments;
import io.github.izakyl.folkways.core.front.engine.FrontLifecycle;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyScopes;
import io.github.izakyl.folkways.core.front.engine.colony.HeldFacilities;
import io.github.izakyl.folkways.core.front.engine.colony.PanelFacilities;
import io.github.izakyl.folkways.core.front.engine.item.BookGestures;
import io.github.izakyl.folkways.core.front.engine.item.BookLookup;
import io.github.izakyl.folkways.core.front.engine.net.ColonyOverviews;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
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
        Fronts.install(ColonyFront::of);
        BookLookup.install();
        FrontLifecycle.install();
        KitRules.install(colony -> ColonyFront.of(colony).toolRules());
        HeldFacilities.install();
        ColonyScopes.install();
        PanelFacilities.install();
        modBus.addListener(ForgeFront::declare);
        modBus.addListener((FMLLoadCompleteEvent event) -> event.enqueueWork(ForgeFront::checkVocationOrder));
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(Enrollments::gather));
        MinecraftForge.EVENT_BUS.addListener((TagsUpdatedEvent event) -> ColonyFront.toolsReloaded());
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            ColonyOverviews.forgetServer();
            ColonyFront.forgetAll();
        });
    }

    public static Shape.Gesture gesture(ItemStack stack) {
        if (stack.hasTag()) {
            String name = stack.getTag().getString("folkways_core:gesture");
            for (Shape.Gesture gesture : Shape.Gesture.values()) {
                if (gesture.getSerializedName().equals(name)) {
                    return gesture;
                }
            }
        }
        return BookGestures.DEFAULT;
    }

    // Forge checks the ordered declaration fingerprint in the login handshake, before binding UI indices.
    private static void checkVocationOrder() {
        byte[] order = Vocations.ids().toString().getBytes(StandardCharsets.UTF_8);
        String fingerprint = UUID.nameUUIDFromBytes(order).toString();
        NetworkRegistry.newSimpleChannel(new ResourceLocation("folkways_core", "vocation_order"),
            () -> fingerprint, fingerprint::equals, fingerprint::equals);
    }

    private static void declare(Declaring event) {
        event.colony(Fronts.OWNER, scope -> {
            ColonyFront.refresh(scope.colony());
            var held = new LinkedHashMap<HeldFacilities.Held, Runnable>();
            scope.tick(server -> HeldFacilities.refresh(scope.colony(), server, held));
            scope.closed(why -> held.values().forEach(Runnable::run));
            scope.closed(why -> ColonyFront.forget(scope.colony().id()));
        });
    }
}
