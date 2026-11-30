package io.github.izakyl.folkways.core.world.api;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

public final class RoomUses {
    public record Use(ResourceLocation id, TagKey<Block> anchor, List<TagKey<Block>> needs, String serves) { }

    private static List<Use> uses = List.of();

    private RoomUses() {
    }

    public static List<Use> all() {
        return uses;
    }

    public static void reload(ResourceManager resources) {
        List<Use> found = new ArrayList<>();
        resources.listResources("folkways/room_use", id -> id.getPath().endsWith(".json")).forEach((id, resource) -> {
            try (var reader = resource.openAsReader()) {
                var json = JsonParser.parseReader(reader).getAsJsonObject();
                List<TagKey<Block>> needs = new ArrayList<>();
                json.getAsJsonArray("needs").forEach(value -> needs.add(tag(value.getAsString())));
                found.add(new Use(id, tag(json.get("anchor").getAsString()), List.copyOf(needs),
                    json.get("serves").getAsString()));
            } catch (Exception failure) {
                LogUtils.getLogger().warn("Invalid room use {}", id, failure);
            }
        });
        uses = List.copyOf(found);
    }

    private static TagKey<Block> tag(String name) {
        if (!name.startsWith("#")) {
            throw new IllegalArgumentException("Expected block tag: " + name);
        }
        return TagKey.create(Registries.BLOCK, ResourceLocation.parse(name.substring(1)));
    }
}
