package io.github.izakyl.folkways.core.build.ship.client;

import io.github.izakyl.folkways.core.build.draft.Face;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.build.ship.RoomPort;
import io.github.izakyl.folkways.core.front.api.Schema;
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

    static final int NEEDS = 0xFF8F7A;
    static final int OFFERS = 0x9BDB7F;
    static final int BOTH = 0x8CC8FF;
    static final int PICKED = 0xF2C45A;
    static final int CLASH = 0xFF4A3A;

    private static final Map<String, Integer> TYPES = Map.of("walk", 0xF0EEE6, "shaft", 0xD08A3A,
        "chain", 0xB8B8C8, "ae2", 0xB57CFF, "rs2", 0xE04848, "mount", 0x5A5A5A);

    // Rooms of the stock style wear what they hold; any other wears paper.
    private static final Map<String, Item> ICONS = Map.of("ship_cockpit", Items.COMPASS,
        "ship_corridor", Items.SPRUCE_DOOR, "ship_power", Items.BLAST_FURNACE, "ship_engine", Items.PISTON,
        "ship_lift", Items.ELYTRA, "ship_cabin", Items.RED_BED, "ship_droppod", Items.TNT_MINECART);

    private ShipLook() {
    }

    static int typeColor(String type) {
        return TYPES.getOrDefault(type, 0xFFFFFF);
    }

    static Component type(String type) {
        return Component.translatable(TOKEN + ".port." + type);
    }

    static Component role(RoomPort port) {
        return Component.translatable(TOKEN + ".role." + (port.needs() && port.offers() ? "both"
            : port.needs() ? "needs" : "offers"));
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
