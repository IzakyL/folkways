package io.github.izakyl.folkways.core.build.district.client;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.front.api.ui.Dock;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.client.Overhead;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** Installs the district tool's handler, its windows over the view from above and what it draws on the ground. */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class DistrictClient {

    private DistrictClient() {
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            OverheadTools.registerLens(new OverheadTools.Lens(DistrictTool.ID, "folkways.district.tool",
                "folkways.overhead.lens.districts.tip", OverheadTools.Lens.DISTRICTS));
            OverheadTools.toolLens(DistrictTool.ID, DistrictTool.ID);
            OverheadTools.registerHandler(DistrictTool.ID, DistrictTool.TOOL);
            // A click from above on a district's ground the server holds nothing on opens the district's card.
            Dock.register(hit -> DistrictOverlay.shown()
                ? DistrictCard.at(new SurfaceCell(hit.getBlockPos(), hit.getDirection())) : java.util.Optional.empty());
        });
    }

    @EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class Events {
        private Events() {
        }

        @SubscribeEvent
        public static void tick(ClientTickEvent.Post event) {
            ClientDistricts.tick();
            DistrictTool.TOOL.tick();
            DistrictWindow.WINDOW.tick();
        }

        @SubscribeEvent
        public static void render(RenderLevelStageEvent event) {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
                DistrictOverlay.render(event.getPoseStack(), event.getCamera().getPosition());
            }
        }

        @SubscribeEvent
        public static void screenInit(ScreenEvent.Init.Post event) {
            if (Overhead.activeScreen() && Minecraft.getInstance().screen == event.getScreen()) {
                DistrictWindow.WINDOW.attach(event.getScreen(), event::addListener);
            }
        }

        // The windows take presses that land on them before the overhead screen hands them to the tool.
        @SubscribeEvent
        public static void mousePressed(ScreenEvent.MouseButtonPressed.Pre event) {
            if (DistrictWindow.WINDOW.attachedTo(event.getScreen())
                && DistrictWindow.WINDOW.pressed(event.getMouseX(), event.getMouseY(), event.getButton())) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void mouseDragged(ScreenEvent.MouseDragged.Pre event) {
            if (DistrictWindow.WINDOW.attachedTo(event.getScreen()) && DistrictWindow.WINDOW.dragged(
                event.getMouseX(), event.getMouseY(), event.getMouseButton(), event.getDragX(), event.getDragY())) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void mouseReleased(ScreenEvent.MouseButtonReleased.Pre event) {
            if (DistrictWindow.WINDOW.attachedTo(event.getScreen())
                && DistrictWindow.WINDOW.released(event.getMouseX(), event.getMouseY(), event.getButton())) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void mouseScrolled(ScreenEvent.MouseScrolled.Pre event) {
            if (DistrictWindow.WINDOW.attachedTo(event.getScreen()) && DistrictWindow.WINDOW.scrolled(
                event.getMouseX(), event.getMouseY(), event.getScrollDeltaX(), event.getScrollDeltaY())) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void keyPressed(ScreenEvent.KeyPressed.Pre event) {
            if (DistrictWindow.WINDOW.attachedTo(event.getScreen()) && DistrictWindow.WINDOW.keyed(
                event.getKeyCode(), event.getScanCode(), event.getModifiers())) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
            ClientDistricts.reset();
            DistrictTool.TOOL.reset();
            DistrictWindow.WINDOW.reset();
        }
    }
}
