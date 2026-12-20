package io.github.izakyl.folkways.core.build.ship.client;

import io.github.izakyl.folkways.core.build.draft.Face;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.front.api.Schema;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** The editor's colours and words for rooms and ports. */
@OnlyIn(Dist.CLIENT)
final class ShipLook {

    static final String TOKEN = "folkways.ship_editor";

    static final int LACK = 0xFF8F7A;
    static final int GOOD = 0x9BDB7F;
    static final int PICKED = 0xF2C45A;
    static final int CLASH = 0xFF4A3A;

    static final int BALANCE = 0xFFD23C;

    /** The port types in the order the legend lists them, each with the colour its markers wear. */
    static final List<String> TYPE_ORDER = List.of("walk", "shaft", "chain", "ae2", "rs2", "mount", "hoist");
    private static final Map<String, Integer> TYPES = Map.of("walk", 0xF4F1E6, "shaft", 0xF08A2E,
        "chain", 0x6FA8FF, "ae2", 0xC184FF, "rs2", 0xFF5A5A, "mount", 0x52D6C2, "hoist", 0xEBC65B);

    // Rooms of the stock style wear what they hold; any other wears paper.
    private static final Map<String, Item> ICONS = Map.ofEntries(Map.entry("ship_cockpit", Items.COMPASS),
        Map.entry("ship_corridor", Items.SPRUCE_DOOR), Map.entry("ship_power", Items.BLAST_FURNACE),
        Map.entry("ship_engine", Items.PISTON), Map.entry("ship_lift", Items.ELYTRA),
        Map.entry("ship_keel", Items.SPRUCE_BOAT), Map.entry("ship_envelope", Items.WHITE_WOOL),
        Map.entry("ship_tail", Items.CYAN_WOOL), Map.entry("ship_nacelle", Items.COPPER_BLOCK),
        Map.entry("ship_cabin", Items.RED_BED), Map.entry("ship_droppod", Items.TNT_MINECART),
        Map.entry("ship_conservatory", Items.FLOWERING_AZALEA), Map.entry("ship_fin", Items.CYAN_BANNER),
        Map.entry("ship_reverser", Items.COPPER_INGOT), Map.entry("ship_gun_deck", Items.FIRE_CHARGE),
        Map.entry("ship_magazine", Items.GUNPOWDER), Map.entry("ship_bomb_bay", Items.TNT),
        Map.entry("ship_cargo_hold", Items.CHEST), Map.entry("ship_winch", Items.LEAD),
        Map.entry("ship_lookout", Items.SPYGLASS), Map.entry("ship_medbay", Items.BREWING_STAND));

    private ShipLook() {
    }

    static int typeColor(String type) {
        return TYPES.getOrDefault(type, 0xFFFFFF);
    }

    static Component type(String type) {
        return Component.translatable(TOKEN + ".port." + type);
    }

    static ItemStack icon(ResourceLocation pattern) {
        return new ItemStack(ICONS.getOrDefault(pattern.getPath(), Items.PAPER));
    }

    static Component title(ResourceLocation pattern) {
        String language = Minecraft.getInstance().getLanguageManager().getSelected();
        return Patterns.find(pattern).flatMap(found -> found.face().word(language, Face.TITLE))
            .<Component>map(Component::literal).orElse(Component.literal(pattern.getPath()));
    }

    static Component knob(ResourceLocation pattern, Schema.Setting setting) {
        String language = Minecraft.getInstance().getLanguageManager().getSelected();
        return Patterns.find(pattern).flatMap(found -> found.face().word(language, setting.key()))
            .<Component>map(Component::literal).orElse(setting.name());
    }

    static Component mod(String id) {
        return Component.literal(net.neoforged.fml.ModList.get().getModContainerById(id)
            .map(container -> container.getModInfo().getDisplayName()).orElse(id));
    }
}
