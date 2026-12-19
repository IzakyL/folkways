package io.github.izakyl.folkways.core.front.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.front.ui.screen.BookCards;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class ClientEvents {
    private ClientEvents() {
    }

    @SubscribeEvent
    public static void onKey(InputEvent.Key event) {
        FolkwaysClientGameEvents.onKey(event.getKey(), event.getScanCode(), event.getAction());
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
    public static void onClientTick(ClientTickEvent.Post event) {
        FolkwaysClientGameEvents.onClientTick();
    }

    static boolean panelHandles(Minecraft minecraft, boolean use) {
        return false;
    }

    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen != null || minecraft.player == null
            || event.getAction() != InputConstants.PRESS
            || event.getButton() != InputConstants.MOUSE_BUTTON_LEFT) {
            return;
        }
        if (FolkwaysClientGameEvents.click(minecraft)) {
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
            FolkwaysClientGameEvents.useBook(minecraft, book);
        });
    }

    @SubscribeEvent
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        if (FolkwaysClientGameEvents.mouseScroll(event.getScrollDeltaY())) {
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
                event.getPartialTick().getGameTimeDeltaPartialTick(false));
            FolkwaysClientGameEvents.render(frame, event.getFrustum(), event.getModelViewMatrix(),
                event.getProjectionMatrix(), () -> WorldText.collect(event));
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            ZoneSelection.render(new OverlayFrame(event.getPoseStack(), event.getCamera().getPosition(),
                event.getPartialTick().getGameTimeDeltaPartialTick(false)));
        }
    }
}
