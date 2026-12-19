package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class OverheadEvents {
    private OverheadEvents() {
    }

    /** The game's own HUD of a body that is not being played from here. */
    static final Set<ResourceLocation> BODY_HUD = Set.of(VanillaGuiLayers.CROSSHAIR, VanillaGuiLayers.HOTBAR,
        VanillaGuiLayers.EXPERIENCE_BAR, VanillaGuiLayers.EXPERIENCE_LEVEL, VanillaGuiLayers.PLAYER_HEALTH,
        VanillaGuiLayers.ARMOR_LEVEL, VanillaGuiLayers.FOOD_LEVEL, VanillaGuiLayers.AIR_LEVEL,
        VanillaGuiLayers.VEHICLE_HEALTH, VanillaGuiLayers.JUMP_METER, VanillaGuiLayers.SELECTED_ITEM_NAME);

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
    public static void onLayer(RenderGuiLayerEvent.Pre event) {
        if (Overhead.on() && Overhead.bodyHud(event.getName())) {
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
