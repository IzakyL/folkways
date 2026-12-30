package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.build.BlueprintCaptureOffer;
import io.github.izakyl.folkways.core.build.HeldBlueprints;
import io.github.izakyl.folkways.core.build.district.client.DistrictClient;
import io.github.izakyl.folkways.core.build.draft.client.DraftOffer;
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
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;

public final class ClientEvents implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        // Fabric metadata cannot require a dependency on just the client of a universal mod.
        FabricLoader loader = FabricLoader.getInstance();
        if (!loader.isModLoaded("elementa") || !loader.isModLoaded("universalcraft")
                || !loader.isModLoaded("fabric-language-kotlin")) {
            throw new IllegalStateException("Folkways screens require Elementa, UniversalCraft for this Minecraft"
                + " version and Fabric Language Kotlin on the client.");
        }
        KeyBindingHelper.registerKeyBinding(Overhead.KEY);
        KeyBindingHelper.registerKeyBinding(FolkwaysClientGameEvents.FIELD_KEY);
        WornGear.install();
        ClientSetup.install();
        DraftOffer.register();
        BlueprintCaptureOffer.register();
        HeldBlueprints.install();
        DistrictClient.install();
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            Pressed.clear();
            FolkwaysClientGameEvents.onLoggingOut();
        });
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
                DistrictClient.listen(screen);
            }
            ScreenKeyboardEvents.allowKeyPress(screen).register((target, key, scan, modifiers) ->
                !FolkwaysClientGameEvents.closeWindow(target, key, scan));
            ScreenEvents.afterRender(screen).register((target, graphics, x, y, delta) -> {
                KeyHints.onScreen(target, graphics);
                IconTooltips.render(target, graphics);
            });
            ScreenEvents.remove(screen).register(BookCards::closing);
            ScreenEvents.remove(screen).register(target -> Pressed.clear());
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
        OverlayTiming.install();
    }

    // A screen can consume movement keys before vanilla updates its key mappings.
    public static void onKey(int key, int scanCode, int action) {
        Pressed.onKey(key, action);
        FolkwaysClientGameEvents.onKey(key, scanCode, action);
    }

    public static boolean mouseButton(int button, int action) {
        Pressed.onButton(button, action);
        return FolkwaysClientGameEvents.mouseButton(button, action);
    }

    public static boolean mouseScroll(double delta) {
        Pressed.onWheel();
        return FolkwaysClientGameEvents.mouseScroll(delta);
    }

    public static boolean useBook(InteractionHand hand) {
        Minecraft minecraft = Minecraft.getInstance();
        var held = FolkwaysClientGameEvents.bookForUse(minecraft, hand);
        held.ifPresent(book -> FolkwaysClientGameEvents.useBook(minecraft, book.colonyId()));
        return held.isPresent();
    }

    // As on NeoForge, the shared desk handles every bound book. Only Forge has a separate bootstrap panel.
    static boolean panelHandles(Minecraft minecraft, boolean use) {
        return false;
    }
}
