package io.github.izakyl.folkways.core.world.api;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import io.github.izakyl.folkways.core.base.PlatformIds;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

public final class RoomUses {
    public record Use(ResourceLocation id, TagKey<Block> anchor, List<TagKey<Block>> needs, List<String> serves,
            String region, String delegation, List<String> criteria, Map<String, Integer> parameters) { }


    public static int parameter(Use use, String criterion, String key, int fallback) {
        return Math.max(1, use.parameters().getOrDefault(criterion + "." + key, fallback));
    }

    private static List<Use> uses = List.of();
    private static List<Use> enclosed = List.of();

    private RoomUses() {
    }

    public static List<Use> all() {
        return enclosed;
    }

    public static List<Use> spaces() {
        return uses;
    }

    public static void reload(ResourceManager resources) {
        List<Use> found = new ArrayList<>();
        resources.listResources("folkways/space", id -> id.getPath().endsWith(".json")).forEach((id, resource) -> {
            try (var reader = resource.openAsReader()) {
                var json = JsonParser.parseReader(reader).getAsJsonObject();
                List<TagKey<Block>> needs = new ArrayList<>();
                if (json.has("needs")) {
                    json.getAsJsonArray("needs").forEach(value -> needs.add(tag(value.getAsString())));
                }
                List<String> serves = new ArrayList<>();
                List<String> criteria = new ArrayList<>();
                json.getAsJsonArray("serves").forEach(value -> serves.add(value.getAsString()));
                Map<String, Integer> parameters = new LinkedHashMap<>();
                json.getAsJsonArray("criteria").forEach(value -> {
                    if (value.isJsonPrimitive()) {
                        criteria.add(value.getAsString());
                    } else {
                        var criterion = value.getAsJsonObject();
                        String scorer = criterion.get("scorer").getAsString();
                        criteria.add(scorer);
                        criterion.entrySet().stream().filter(entry -> !entry.getKey().equals("scorer"))
                            .forEach(entry -> parameters.put(scorer + "." + entry.getKey(), entry.getValue().getAsInt()));
                    }
                });
                String region = json.get("region").getAsString();
                if (!Set.of("enclosed", "facility", "excavation").contains(region)
                        || region.equals("enclosed") && !json.has("anchor")
                        || region.equals("facility") && !json.has("delegation")
                        || serves.isEmpty() || serves.size() > 8 || criteria.isEmpty() || criteria.size() > 32) {
                    throw new IllegalArgumentException("Invalid space region, serves or criteria");
                }
                found.add(new Use(id.withPath(id.getPath().substring("folkways/space/".length(), id.getPath().length() - 5)),
                    json.has("anchor") ? tag(json.get("anchor").getAsString()) : null, List.copyOf(needs),
                    List.copyOf(serves), region,
                    json.has("delegation") ? json.get("delegation").getAsString() : "", List.copyOf(criteria), Map.copyOf(parameters)));
            } catch (Exception failure) {
                LogUtils.getLogger().warn("Invalid space use {}", id, failure);
            }
        });
        uses = List.copyOf(found);
        enclosed = uses.stream().filter(use -> use.region().equals("enclosed")).toList();
    }

    private static TagKey<Block> tag(String name) {
        if (!name.startsWith("#")) {
            throw new IllegalArgumentException("Expected block tag: " + name);
        }
        return TagKey.create(Registries.BLOCK, PlatformIds.parse(name.substring(1)));
    }
}
