package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/** The painter's settings, with the layout-owned settings left to the district planner. */
public final class DistrictSettings {

    private DistrictSettings() {
    }

    public static Map<String, Pattern> patterns(DistrictKind kind, String style) {
        Map<String, Pattern> result = new LinkedHashMap<>();
        List<String> names = new ArrayList<>(List.of(kind.pattern(), kind.bridge(), kind.fence(),
            kind.streetPattern()));
        if (!kind.roles().isEmpty()) {
            kind.roles().entrySet().stream().sorted(Map.Entry.comparingByKey())
                .flatMap(entry -> entry.getValue().stream())
                .map(template -> template.name().replace("{style}", style)).forEach(names::add);
        }
        for (String name : names) {
            Pattern pattern = DistrictLayout.pattern(kind, name);
            if (pattern == null) {
                continue;
            }
            for (Schema.Setting setting : pattern.knobs().settings()) {
                String key = setting.key();
                if (!kind.fixed().contains(key) && !key.equals(kind.breadth())
                        && !(name.equals(kind.bridge()) && kind.bridgeKnobs().containsKey(key))) {
                    result.putIfAbsent(key, pattern);
                }
            }
        }
        return result;
    }

    public static String style(DistrictKind kind, CompoundTag saved) {
        return kind.knobs().find("style").filter(Schema.Setting.Choice.class::isInstance)
            .map(Schema.Setting.Choice.class::cast)
            .map(choice -> {
                ResourceLocation selected = ResourceLocation.tryParse(saved.getString("style"));
                return selected != null && choice.options().contains(selected)
                    ? selected.getPath() : choice.byDefault().getPath();
            }).orElse("");
    }

    public static Schema schema(DistrictKind kind, String style) {
        Map<String, Schema.Setting> settings = new LinkedHashMap<>();
        kind.knobs().settings().forEach(setting -> settings.put(setting.key(), setting));
        patterns(kind, style).forEach((key, pattern) ->
            settings.putIfAbsent(key, available(pattern, pattern.knobs().find(key).orElseThrow())));
        return new Schema(List.copyOf(settings.values()));
    }

    private static Schema.Setting available(Pattern pattern, Schema.Setting setting) {
        if (setting instanceof Schema.Setting.Items items && !items.byDefault().isEmpty()
                && items.byDefault().stream().allMatch(filter -> filter.kind() == ItemFilter.Kind.ITEM
                    && !BuiltInRegistries.ITEM.containsKey(filter.id()))) {
            return pattern.face().offered(items.key()).stream()
                .map(option -> ResourceLocation.tryParse(option.key()))
                .filter(id -> id != null && BuiltInRegistries.ITEM.containsKey(id)).findFirst()
                .<Schema.Setting>map(id -> new Schema.Setting.Items(items.key(), items.nameKey(), items.icon(),
                    List.of(ItemFilter.item(id)), items.single(), items.blocks())).orElse(setting);
        }
        return setting;
    }

    public static CompoundTag update(DistrictKind kind, CompoundTag previous, CompoundTag chosen) {
        CompoundTag merged = previous.copy();
        if (chosen.contains("style") && !style(kind, previous).equals(style(kind, chosen))) {
            merged = new CompoundTag();
        }
        for (String key : chosen.getAllKeys()) {
            merged.put(key, chosen.get(key).copy());
        }
        return normalize(kind, merged);
    }

    public static CompoundTag normalize(DistrictKind kind, CompoundTag saved) {
        Schema schema = schema(kind, style(kind, saved));
        CompoundTag defaults = Chosen.defaults(schema).save();
        saved.getAllKeys().forEach(key -> defaults.put(key, saved.get(key).copy()));
        CompoundTag normalized = Chosen.normalize(schema, defaults).save();
        for (Schema.Setting setting : schema.settings()) {
            if (setting instanceof Schema.Setting.Items && saved.contains(setting.key())
                    && !normalized.contains(setting.key())) {
                normalized.put(setting.key(), new CompoundTag());
            }
        }
        return normalized;
    }
}
