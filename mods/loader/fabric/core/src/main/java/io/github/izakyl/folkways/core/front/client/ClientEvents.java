package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.build.district.client.DistrictClient;
import io.github.izakyl.folkways.core.command.client.mixin.ScreenChildren;
import io.github.izakyl.folkways.core.front.api.ui.Cues;
import io.github.izakyl.folkways.core.front.ui.screen.BookCards;
import io.github.izakyl.folkways.core.shell.WornGear;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.TooltipComponentCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;

public final class ClientEvents implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        KeyBindingHelper.registerKeyBinding(Overhead.KEY);
        KeyBindingHelper.registerKeyBinding(FolkwaysClientGameEvents.FIELD_KEY);
        WornGear.install();
        ClientSetup.install();
        DistrictClient.install();
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> FolkwaysClientGameEvents.onLoggingOut());
        ClientTickEvents.END_CLIENT_TICK.register(client -> FolkwaysClientGameEvents.onClientTick());
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay) {
                ActionBarRoom.said(message);
            }
        });
        HudRenderCallback.EVENT.register((graphics, delta) -> {
            ColonyDebugState.onHud(graphics);
            KeyHints.onHud(graphics);
        });
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (Overhead.activeScreen() && client.screen == screen) {
                DistrictClient.attach(screen, ((ScreenChildren) screen).folkways$children()::add);
            }
            ScreenKeyboardEvents.allowKeyPress(screen).register((target, key, scan, modifiers) ->
                !FolkwaysClientGameEvents.closeWindow(target, key));
            ScreenEvents.afterRender(screen).register((target, graphics, x, y, delta) -> {
                KeyHints.onScreen(target, graphics);
                IconTooltips.render(target, graphics);
            });
            ScreenEvents.remove(screen).register(BookCards::closing);
        });
        TooltipComponentCallback.EVENT.register(component -> {
            if (component instanceof Cues cues) {
                return new CueLines(cues);
            }
            if (component instanceof DeskTooltips.Line line) {
                return DeskTooltips.lines(line);
            }
            if (component instanceof DeskTooltips.Inked inked) {
                return new CueLines(inked.cues(), true);
            }
            return null;
        });
        WorldRenderEvents.BEFORE_BLOCK_OUTLINE.register((context, hit) -> !Overhead.on());
        WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> {
            if (!ShadowPass.active()) {
                var frame = new OverlayFrame(context.matrixStack(), context.camera().getPosition(),
                    OverlayTiming.partialTick(context));
                FolkwaysClientGameEvents.render(frame, context.frustum(), OverlayTiming.view(context),
                    context.projectionMatrix());
            }
        });
        WorldRenderEvents.AFTER_ENTITIES.register(context -> {
            if (!ShadowPass.active()) {
                ZoneSelection.render(new OverlayFrame(context.matrixStack(), context.camera().getPosition(),
                    OverlayTiming.partialTick(context)));
            }
        });
    }

    public static boolean useBook(InteractionHand hand) {
        Minecraft minecraft = Minecraft.getInstance();
        var held = FolkwaysClientGameEvents.bookForUse(minecraft, hand);
        held.ifPresent(book -> FolkwaysClientGameEvents.useBook(minecraft, book));
        return held.isPresent();
    }

    // As on NeoForge, the shared desk handles every bound book. Only Forge has a separate bootstrap panel.
    static boolean panelHandles(Minecraft minecraft, boolean use) {
        return false;
    }
}
