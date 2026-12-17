package io.github.izakyl.folkways.hostilecamps;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class CampDefinitions {
    private static final Logger LOGGER = LoggerFactory.getLogger(CampDefinitions.class);
    private static final String FOLDER = "folkways/camp/";
    private static volatile Map<ResourceLocation, Definition> definitions = Map.of();

    private CampDefinitions() {
    }

    record Entry(ResourceLocation pattern, int weight) {
    }

    record Draw(List<Entry> pool, int count) {
        ResourceLocation pick(RandomSource random) {
            int roll = random.nextInt(pool.stream().mapToInt(Entry::weight).sum());
            for (Entry entry : pool) {
                roll -= entry.weight();
                if (roll < 0) {
                    return entry.pattern();
                }
            }
            throw new IllegalStateException("Empty camp draw");
        }
    }

    record Definition(ResourceLocation id, int minRadius, int maxRadius, List<List<Draw>> stages,
            List<String> biomes, List<EntityType<?>> mobs, ResourceLocation loot, boolean shallowWater) {
        Definition(ResourceLocation id, int minRadius, int maxRadius, List<List<Draw>> stages) {
            this(id, minRadius, maxRadius, stages, List.of(), List.of(EntityType.ZOMBIE),
                ResourceLocation.withDefaultNamespace("chests/pillager_outpost"), false);
        }

        boolean matches(Holder<Biome> biome) {
            return biomes.stream().anyMatch(value -> value.startsWith("#")
                ? biome.is(TagKey.create(Registries.BIOME, ResourceLocation.parse(value.substring(1))))
                : biome.is(ResourceLocation.parse(value)));
        }

        List<ResourceLocation> draw(int stage, RandomSource random) {
            List<ResourceLocation> modules = new ArrayList<>();
            for (Draw draw : stages.get(stage)) {
                for (int i = 0; i < draw.count(); i++) {
                    modules.add(draw.pick(random));
                }
            }
            return modules;
        }
    }

    static List<Definition> forBiome(Map<ResourceLocation, Definition> definitions, Holder<Biome> biome) {
        List<Definition> matched = definitions.values().stream().filter(definition -> definition.matches(biome))
            .toList();
        return matched.isEmpty()
            ? definitions.values().stream().filter(definition -> definition.biomes().isEmpty()).toList()
            : matched;
    }

    static Map<ResourceLocation, Definition> all() {
        return definitions;
    }

    static void reload(ResourceManager resources) {
        Map<ResourceLocation, Definition> loaded = new TreeMap<>();
        resources.listResources("folkways/camp", file -> file.getPath().endsWith(".json"))
            .forEach((file, resource) -> {
                ResourceLocation id = ResourceLocation.fromNamespaceAndPath(file.getNamespace(),
                    file.getPath().substring(FOLDER.length(), file.getPath().length() - 5));
                try (Reader reader = resource.openAsReader()) {
                    loaded.put(id, parse(id, JsonParser.parseReader(reader).getAsJsonObject(), resources));
                } catch (Exception invalid) {
                    LOGGER.warn("Rejected camp definition {}: {}", id, invalid.getMessage());
                }
            });
        definitions = Collections.unmodifiableMap(loaded);
        LOGGER.info("Loaded {} camp definitions", loaded.size());
    }

    static Definition parse(ResourceLocation id, JsonObject json, ResourceManager resources) {
        if (integer(json, "schemaVersion", 1, 1) != 1) {
            throw new IllegalArgumentException("Unsupported camp schema");
        }
        JsonObject radius = json.getAsJsonObject("radius");
        int min = integer(radius, "min", 0, 30_000_000);
        int max = integer(radius, "max", min, 30_000_000);
        List<List<Draw>> stages = new ArrayList<>();
        for (JsonElement stage : json.getAsJsonArray("stages")) {
            List<Draw> draws = new ArrayList<>();
            for (JsonElement value : stage.getAsJsonObject().getAsJsonArray("draws")) {
                JsonObject draw = value.getAsJsonObject();
                int count = integer(draw, "count", 1, Integer.MAX_VALUE);
                List<Entry> pool = new ArrayList<>();
                long weights = 0;
                for (JsonElement choice : draw.getAsJsonArray("pool")) {
                    JsonObject entry = choice.getAsJsonObject();
                    ResourceLocation pattern = ResourceLocation.parse(entry.get("pattern").getAsString());
                    ResourceLocation file = pattern.withPath(path -> "folkways/pattern/" + path + ".star");
                    if (resources.getResource(file).isEmpty()) {
                        throw new IllegalArgumentException("Unknown camp pattern: " + pattern);
                    }
                    int weight = integer(entry, "weight", 1, Integer.MAX_VALUE);
                    weights += weight;
                    pool.add(new Entry(pattern, weight));
                }
                if (pool.isEmpty() || weights > Integer.MAX_VALUE) {
                    throw new IllegalArgumentException("Empty pool or overflowing weights");
                }
                draws.add(new Draw(List.copyOf(pool), count));
            }
            if (draws.isEmpty()) {
                throw new IllegalArgumentException("Empty stage");
            }
            stages.add(List.copyOf(draws));
        }
        if (stages.isEmpty()) {
            throw new IllegalArgumentException("No camp stages");
        }
        List<String> biomes = new ArrayList<>();
        if (json.has("biomes")) {
            for (JsonElement biome : json.getAsJsonArray("biomes")) {
                String value = biome.getAsString();
                ResourceLocation.parse(value.startsWith("#") ? value.substring(1) : value);
                biomes.add(value);
            }
        }
        List<EntityType<?>> mobs = new ArrayList<>();
        if (json.has("mobs")) {
            for (JsonElement mob : json.getAsJsonArray("mobs")) {
                ResourceLocation type = ResourceLocation.parse(mob.getAsString());
                mobs.add(BuiltInRegistries.ENTITY_TYPE.getOptional(type)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown camp mob: " + type)));
            }
        } else {
            mobs.add(EntityType.ZOMBIE);
        }
        if (mobs.isEmpty()) {
            throw new IllegalArgumentException("Empty camp mobs");
        }
        ResourceLocation loot = json.has("loot") ? ResourceLocation.parse(json.get("loot").getAsString())
            : ResourceLocation.withDefaultNamespace("chests/pillager_outpost");
        boolean shallowWater = json.has("shallowWater") && json.get("shallowWater").getAsBoolean();
        return new Definition(id, min, max, List.copyOf(stages), List.copyOf(biomes), List.copyOf(mobs), loot,
            shallowWater);
    }

    private static int integer(JsonObject object, String key, int min, int max) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Expected integer: " + key);
        }
        int number = value.getAsBigDecimal().intValueExact();
        if (number < min || number > max) {
            throw new IllegalArgumentException("Out of range: " + key);
        }
        return number;
    }
}
