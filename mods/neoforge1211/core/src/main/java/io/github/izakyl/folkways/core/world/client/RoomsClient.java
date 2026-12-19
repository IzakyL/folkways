package io.github.izakyl.folkways.core.world.client;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.front.api.ui.Dock;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** Installs the Rooms lens of the view from above: what it asks the server for, draws, and opens on a click. */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RoomsClient {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("folkways_core", "rooms");

    private RoomsClient() {
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            OverheadTools.registerLens(new OverheadTools.Lens(ID, "folkways.overhead.lens.rooms",
                "folkways.overhead.lens.rooms.tip", OverheadTools.Lens.ROOMS));
            // A click from above on a room or open space, or the roof over it, opens its card, even where the
            // colony holds a zone or facility; the General lens opens that one's card.
            Dock.claim(hit -> ClientRooms.showing() ? RoomCard.at(hit.getBlockPos()) : Optional.empty());
        });
    }

    @EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class Events {
        private Events() {
        }

        @SubscribeEvent
        public static void tick(ClientTickEvent.Post event) {
            ClientRooms.tick();
        }

        @SubscribeEvent
        public static void render(RenderLevelStageEvent event) {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
                RoomOverlay.render(event.getPoseStack(), event.getCamera().getPosition());
            }
        }

        @SubscribeEvent
        public static void screen(ScreenEvent.Render.Post event) {
            RoomOverlay.tooltip(event.getGuiGraphics(), event.getMouseX(), event.getMouseY());
        }

        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
            ClientRooms.reset();
        }
    }
}
