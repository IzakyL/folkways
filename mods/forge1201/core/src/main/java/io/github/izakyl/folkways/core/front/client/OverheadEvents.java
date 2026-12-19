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

    /**
     * Mods whose every HUD layer only dresses those bars, and goes with them: AppleSkin draws saturation, exhaustion
     * and what a held food would restore over the food and health bars ({@code appleskin:saturation_level} and its
     * like), and would leave them hanging over the view from above when the bars were put away.
     */
    static final Set<String> BODY_HUD_DRESSING = Set.of("appleskin");

    // The game still draws for a player looking out of their own eyes: the hand, their HUD, the block in reach.

    @SubscribeEvent
    public static void onHand(RenderHandEvent event) {
        if (Overhead.on()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLayer(RenderGuiOverlayEvent.Pre event) {
        if (Overhead.on() && Overhead.bodyHud(event.getOverlay().id())) {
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
