package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.front.ForgePanel;
import io.github.izakyl.folkways.core.front.ui.screen.BookCards;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ClientEvents {
    private ClientEvents() {
    }

    @SubscribeEvent
    public static void onKey(InputEvent.Key event) {
        FolkwaysClientGameEvents.onKey(event.getKey(), event.getScanCode(), event.getAction());
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onScreenKey(ScreenEvent.KeyPressed.Pre event) {
        if (FolkwaysClientGameEvents.closeWindow(event.getScreen(), event.getKeyCode(), event.getScanCode())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onOpening(ScreenEvent.Opening event) {
        if (FolkwaysClientGameEvents.dropBeforePause(event.getNewScreen())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        FolkwaysClientGameEvents.onLoggingOut();
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent event) {
        if (event.phase == net.minecraftforge.event.TickEvent.Phase.END) {
            FolkwaysClientGameEvents.onClientTick();
        }
    }

    static boolean panelHandles(Minecraft minecraft, boolean use) {
        return ForgePanel.handles(minecraft.player, minecraft.hitResult, use);
    }

    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        if (FolkwaysClientGameEvents.mouseButton(event.getButton(), event.getAction())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        FolkwaysClientGameEvents.bookForUse(minecraft, event.getHand()).ifPresent(book -> {
            event.setCanceled(true);
            event.setSwingHand(false);
            FolkwaysClientGameEvents.useBook(minecraft, book.colonyId());
        });
    }

    @SubscribeEvent
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        if (FolkwaysClientGameEvents.mouseScroll(event.getScrollDelta())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onHud(RenderGuiEvent.Post event) {
        ColonyDebugState.onHud(event.getGuiGraphics());
        KeyHints.onHud(event.getGuiGraphics());
    }

    @SubscribeEvent
    public static void onScreen(ScreenEvent.Render.Post event) {
        KeyHints.onScreen(event.getScreen(), event.getGuiGraphics());
        IconTooltips.render(event.getScreen(), event.getGuiGraphics());
    }

    @SubscribeEvent
    public static void onChat(ClientChatReceivedEvent.System event) {
        if (event.isOverlay()) {
            ActionBarRoom.said(event.getMessage());
        }
    }

    @SubscribeEvent
    public static void onGather(RenderTooltipEvent.GatherComponents event) {
        DeskTooltips.gather(event.getItemStack().isEmpty(), event.getTooltipElements());
    }

    @SubscribeEvent
    public static void onColor(RenderTooltipEvent.Color event) {
        if (DeskTooltips.plate(event.getItemStack().isEmpty(), event.getComponents())) {
            event.setBackground(DeskTooltips.PLATE);
            event.setBorderStart(0);
            event.setBorderEnd(0);
        }
    }

    @SubscribeEvent
    public static void onClosing(ScreenEvent.Closing event) {
        BookCards.closing(event.getScreen());
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (ShadowPass.active()) {
            return;
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            OverlayFrame frame = new OverlayFrame(event.getPoseStack(), event.getCamera().getPosition(),
                event.getPartialTick());
            FolkwaysClientGameEvents.render(frame, event.getFrustum(), event.getPoseStack().last().pose(),
                event.getProjectionMatrix());
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            ZoneSelection.render(new OverlayFrame(event.getPoseStack(), event.getCamera().getPosition(),
                event.getPartialTick()));
        }
    }
}
