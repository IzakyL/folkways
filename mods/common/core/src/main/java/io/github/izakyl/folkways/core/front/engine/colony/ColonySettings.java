package io.github.izakyl.folkways.core.front.engine.colony;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import io.github.izakyl.folkways.core.item.api.ItemQuery;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.Settings;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;

public final class ColonySettings implements Settings {

    public sealed interface Value {

        record Flag(boolean value) implements Value {
        }

        record Count(int value) implements Value {
        }

        record Hours(WorkingHours value) implements Value {
            public Hours {
                if (value.equals(WorkingHours.INHERIT)) {
                    throw new IllegalArgumentException("Colony working hours cannot inherit");
                }
            }
        }

        record Choice(ResourceLocation value) implements Value {
        }

        record Items(List<ItemFilter> value) implements Value {

            public Items {
                value = List.copyOf(value);
            }
        }
    }

    private final Map<String, Value> byKey;

    private ColonySettings(Map<String, Value> byKey) {
        this.byKey = Collections.unmodifiableMap(new LinkedHashMap<>(byKey));
    }

    public static ColonySettings empty() {
        return new ColonySettings(Map.of());
    }

    public static ColonySettings byDefault(Schema schema) {
        Map<String, Value> values = new LinkedHashMap<>();
        for (Schema.Setting declared : schema.settings()) {
            values.put(declared.key(), defaultOf(declared));
        }
        return new ColonySettings(values);
    }

    @Override
    public boolean flag(String key) {
        return byKey.get(key) instanceof Value.Flag set && set.value();
    }

    @Override
    public int count(String key) {
        return byKey.get(key) instanceof Value.Count set ? set.value() : 0;
    }

    @Override
    public WorkingHours hours(String key) {
        return byKey.get(key) instanceof Value.Hours set ? set.value() : Settings.super.hours(key);
    }

    @Override
    public ResourceLocation choice(String key) {
        if (byKey.get(key) instanceof Value.Choice set) {
            return set.value();
        }
        throw new IllegalStateException("no choice set for '" + key + "'");
    }

    @Override
    public Optional<ItemSpec> items(String key) {
        List<ItemFilter> entries = entries(key);
        if (entries.isEmpty()) {
            return Optional.empty();
        }
        List<ItemSpec> allowed = new ArrayList<>(entries.size());
        for (ItemFilter entry : entries) {
            switch (entry.kind()) {
                case ITEM -> allowed.add(ItemSpec.of(entry.id()));
                case TAG -> allowed.add(ItemSpec.of(TagKey.create(Registries.ITEM, entry.id())));
                // A query stands for what it finds now: tags reloaded, it is asked again.
                case QUERY -> ItemQuery.parse(entry.text()).ifPresent(query -> query.items()
                    .forEach(item -> allowed.add(ItemSpec.of(BuiltInRegistries.ITEM.getKey(item)))));
            }
        }
        return allowed.isEmpty() ? Optional.empty() : Optional.of(ItemSpec.anyOf(allowed));
    }

    public List<ItemFilter> entries(String key) {
        return byKey.get(key) instanceof Value.Items set ? set.value() : List.of();
    }

    public Set<String> keys() {
        return byKey.keySet();
    }

    public Optional<Value> valueOf(String key) {
        return Optional.ofNullable(byKey.get(key));
    }

    public ColonySettings with(String key, Value value) {
        Map<String, Value> next = new LinkedHashMap<>(byKey);
        next.put(key, value);
        return new ColonySettings(next);
    }

    public ColonySettings conformedTo(Schema schema) {
        return conformedTo(schema, Set.of());
    }

    public ColonySettings conformedTo(Schema schema, Set<String> inherited) {
        Map<String, Value> next = new LinkedHashMap<>(byKey);
        for (Schema.Setting declared : schema.settings()) {
            Value held = byKey.get(declared.key());
            if (held == null && inherited.contains(declared.key())) {
                continue;
            }
            next.put(declared.key(), fits(declared, held) ? held : defaultOf(declared));
        }
        return new ColonySettings(next);
    }

    public CompoundTag save() {
        Writer writer = Writer.of();
        byKey.forEach((key, value) -> writer.blob(key, saveValue(value)));
        return writer.tag();
    }

    private static CompoundTag saveValue(Value value) {
        Writer saved = Writer.of();
        if (value instanceof Value.Flag flag) {
            saved.flag("flag", flag.value());
        } else if (value instanceof Value.Count count) {
            saved.integer("count", count.value());
        } else if (value instanceof Value.Hours hours) {
            saved.blob("hours", hours.value().save());
        } else if (value instanceof Value.Choice choice) {
            saved.id("choice", choice.value());
        } else if (value instanceof Value.Items items) {
            saved.children("items", items.value(), entry -> switch (entry.kind()) {
                case ITEM -> Writer.of().id("item", entry.id()).tag();
                case TAG -> Writer.of().id("tag", entry.id()).tag();
                case QUERY -> Writer.of().string("query", entry.text()).tag();
            });
        }
        return saved.tag();
    }

    public static ColonySettings load(Reader reader) {
        Map<String, Value> values = new LinkedHashMap<>();
        for (String key : reader.keys()) {
            values.put(key, loadValue(reader.child(key).orElseThrow()));
        }
        return new ColonySettings(values);
    }

    private static Value loadValue(Reader reader) {
        // Schema changes can invalidate a well-formed choice or count, but cannot produce malformed NBT.
        if (reader.keys().size() != 1) {
            throw new IllegalArgumentException("A persisted setting must have exactly one value");
        }
        return switch (reader.keys().iterator().next()) {
            case "flag" -> new Value.Flag(reader.flag("flag").orElseThrow());
            case "count" -> new Value.Count(reader.integer("count").orElseThrow());
            case "hours" -> new Value.Hours(WorkingHours.read(reader.blob("hours").orElseThrow()));
            case "choice" -> new Value.Choice(reader.id("choice").orElseThrow());
            case "items" -> new Value.Items(reader.requiredChildren("items").stream()
                .map(ColonySettings::readEntry).toList());
            default -> throw new IllegalArgumentException("Unknown persisted setting value");
        };
    }

    private static ItemFilter readEntry(Reader entry) {
        if (entry.keys().size() != 1) {
            throw new IllegalArgumentException("A persisted item filter must have exactly one value");
        }
        return switch (entry.keys().iterator().next()) {
            case "tag" -> ItemFilter.tag(entry.id("tag").orElseThrow());
            case "query" -> ItemFilter.query(entry.string("query").orElseThrow()).orElseThrow();
            case "item" -> ItemFilter.item(entry.id("item").orElseThrow());
            default -> throw new IllegalArgumentException("Unknown persisted item filter");
        };
    }

    private static Value defaultOf(Schema.Setting declared) {
        if (declared instanceof Schema.Setting.Flag flag) {
            return new Value.Flag(flag.byDefault());
        } else if (declared instanceof Schema.Setting.Count count) {
            return new Value.Count(count.byDefault());
        } else if (declared instanceof Schema.Setting.Hours hours) {
            return new Value.Hours(hours.byDefault());
        } else if (declared instanceof Schema.Setting.Choice choice) {
            return new Value.Choice(choice.byDefault());
        } else if (declared instanceof Schema.Setting.Items items) {
            return new Value.Items(items.byDefault());
        } else {
            throw new IllegalArgumentException("Unexpected type: " + declared);
        }
    }

    private static boolean fits(Schema.Setting declared, Value held) {
        if (declared instanceof Schema.Setting.Flag) {
            return held instanceof Value.Flag;
        } else if (declared instanceof Schema.Setting.Count count) {
            return held instanceof Value.Count set
                && set.value() >= count.min() && set.value() <= count.max();
        } else if (declared instanceof Schema.Setting.Hours ignored) {
            return held instanceof Value.Hours;
        } else if (declared instanceof Schema.Setting.Choice choice) {
            return held instanceof Value.Choice set
                && choice.options().contains(set.value());
        } else if (declared instanceof Schema.Setting.Items) {
            return held instanceof Value.Items;
        } else {
            throw new IllegalArgumentException("Unexpected type: " + declared);
        }
    }

    /** The settings as facility parameters: a flag a bool, a count a number, a choice its id as text. */
    public Map<String, io.github.izakyl.folkways.core.facility.api.control.Value> parameters() {
        Map<String, io.github.izakyl.folkways.core.facility.api.control.Value> parameters = new LinkedHashMap<>();
        byKey.forEach((key, value) -> {
            if (value instanceof Value.Flag flag) {
                parameters.put(key, io.github.izakyl.folkways.core.facility.api.control.Value.of(flag.value()));
            } else if (value instanceof Value.Count count) {
                parameters.put(key, io.github.izakyl.folkways.core.facility.api.control.Value.of(count.value()));
            } else if (value instanceof Value.Hours hours) {
                parameters.put(key, Card.Element.Hours.encode(hours.value()));
            } else if (value instanceof Value.Choice choice) {
                parameters.put(key, new io.github.izakyl.folkways.core.facility.api.control.Value.Text(choice.value().toString()));
            } else if (value instanceof Value.Items items) {
                parameters.put(key, new io.github.izakyl.folkways.core.facility.api.control.Value.Items(items.value()));
            }
        });
        return parameters;
    }

    /** Settings from facility parameters; a value no setting can hold is left out. */
    public static ColonySettings ofParameters(Map<String, io.github.izakyl.folkways.core.facility.api.control.Value> parameters) {
        Map<String, Value> values = new LinkedHashMap<>();
        parameters.forEach((key, value) -> {
            if (value instanceof io.github.izakyl.folkways.core.facility.api.control.Value.Bool bool) {
                values.put(key, new Value.Flag(bool.on()));
            } else if (value instanceof io.github.izakyl.folkways.core.facility.api.control.Value.Real real) {
                values.put(key, new Value.Count((int) Math.round(real.value())));
            } else if (value instanceof io.github.izakyl.folkways.core.facility.api.control.Value.Text text
                    && text.value().startsWith(Card.Element.Hours.PREFIX)) {
                values.put(key, new Value.Hours(Card.Element.Hours.decode(text)));
            } else if (value instanceof io.github.izakyl.folkways.core.facility.api.control.Value.Text text) {
                Optional.ofNullable(ResourceLocation.tryParse(text.value()))
                    .ifPresent(id -> values.put(key, new Value.Choice(id)));
            } else if (value instanceof io.github.izakyl.folkways.core.facility.api.control.Value.Items items) {
                values.put(key, new Value.Items(items.filters()));
            }
        });
        return new ColonySettings(values);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ColonySettings settings && byKey.equals(settings.byKey);
    }

    @Override
    public int hashCode() {
        return byKey.hashCode();
    }
}
