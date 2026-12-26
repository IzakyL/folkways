package io.github.izakyl.folkways.core.command.client;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.front.client.Overhead;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** Installs local interaction for the server-authoritative RTS services. */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class RtsClient {
    private static final CombatController CONTROLLER = new CombatController();

    private RtsClient() {
    }

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        CombatKeys.ALL.forEach(event::register);
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(CONTROLLER::install);
    }

    @EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static final class Events {
        private Events() {
        }

        @SubscribeEvent
        public static void tick(ClientTickEvent event) {
            if (event.phase == TickEvent.Phase.END) {
                CONTROLLER.tick();
            }
        }

        @SubscribeEvent
        public static void movePlayer(MovementInputUpdateEvent event) {
            CONTROLLER.movePlayer(event.getInput());
        }

        @SubscribeEvent
        public static void screenInit(ScreenEvent.Init.Post event) {
            if (Overhead.activeScreen() && Minecraft.getInstance().screen == event.getScreen()) {
                CONTROLLER.window().attach(event.getScreen(), event::addListener);
            }
        }

        // The unit window takes presses that land on it before the overhead screen hands them to the RTS tool.
        @SubscribeEvent
        public static void mousePressed(ScreenEvent.MouseButtonPressed.Pre event) {
            if (CONTROLLER.window().attachedTo(event.getScreen())
                && CONTROLLER.window().pressed(event.getMouseX(), event.getMouseY(), event.getButton())) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void mouseDragged(ScreenEvent.MouseDragged.Pre event) {
            if (CONTROLLER.window().attachedTo(event.getScreen()) && CONTROLLER.window().dragged(event.getMouseX(),
                event.getMouseY(), event.getMouseButton(), event.getDragX(), event.getDragY())) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void mouseReleased(ScreenEvent.MouseButtonReleased.Pre event) {
            if (CONTROLLER.window().attachedTo(event.getScreen())
                && CONTROLLER.window().released(event.getMouseX(), event.getMouseY(), event.getButton())) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void mouseScrolled(ScreenEvent.MouseScrolled.Pre event) {
            if (CONTROLLER.window().attachedTo(event.getScreen()) && CONTROLLER.window().scrolled(event.getMouseX(),
                event.getMouseY(), 0, event.getScrollDelta())) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void unload(net.minecraftforge.event.level.LevelEvent.Unload event) {
            if (event.getLevel().isClientSide()) {
                CONTROLLER.disconnected();
            }
        }

        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
            CONTROLLER.disconnected();
        }
    }
}
