package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderHighlightEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class OverheadEvents {
    private OverheadEvents() {
    }

    /** The game's own HUD of a body that is not being played from here. */
    static final Set<ResourceLocation> BODY_HUD = Set.of(VanillaGuiOverlay.CROSSHAIR.id(), VanillaGuiOverlay.HOTBAR.id(),
        VanillaGuiOverlay.EXPERIENCE_BAR.id(), VanillaGuiOverlay.PLAYER_HEALTH.id(),
        VanillaGuiOverlay.ARMOR_LEVEL.id(), VanillaGuiOverlay.FOOD_LEVEL.id(), VanillaGuiOverlay.AIR_LEVEL.id(),
        VanillaGuiOverlay.MOUNT_HEALTH.id(), VanillaGuiOverlay.JUMP_BAR.id(), VanillaGuiOverlay.ITEM_NAME.id());

    // The game still draws for a player looking out of their own eyes: the hand, their HUD, the block in reach.

    @SubscribeEvent
    public static void onHand(RenderHandEvent event) {
        if (Overhead.on()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLayer(RenderGuiOverlayEvent.Pre event) {
        if (Overhead.on() && Overhead.bodyHud(event.getOverlay().id(), BODY_HUD)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onOutline(RenderHighlightEvent.Block event) {
        if (Overhead.on()) {
            event.setCanceled(true);
        }
    }
}
