package io.github.izakyl.folkways.core.world.client;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** Installs the Rooms lens of the view from above: what it asks the server for, draws, and opens on a click. */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RoomsClient {
    public static final ResourceLocation ID = ClientRooms.ID;

    private RoomsClient() {
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(ClientRooms::install);
    }

    @EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static final class Events {
        private Events() {
        }

        @SubscribeEvent
        public static void tick(ClientTickEvent event) {
            if (event.phase == net.minecraftforge.event.TickEvent.Phase.END) ClientRooms.tick();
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
