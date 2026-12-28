package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/** The value representation shared by facility definitions, world probes and mechanism reports. */
public final class DefinitionValues {

    private DefinitionValues() {
    }

    public static Object value(Value value) {
        if (value instanceof Value.Text text) {
            return text.value();
        }
        if (value instanceof Value.Bool bool) {
            return bool.on();
        }
        if (value instanceof Value.Real real) {
            return real.value();
        }
        if (value instanceof Value.Vector vector) {
            return vector.values();
        }
        if (value instanceof Value.Sequence sequence) {
            return sequence.values().stream().map(DefinitionValues::value).toList();
        }
        if (value instanceof Value.Pulse) {
            return Map.of("pulse", true);
        }
        if (value instanceof Value.Items items) {
            return Map.of("items", items.filters().stream().map(ItemFilter::describe).toList());
        }
        Value.Data data = (Value.Data) value;
        if (!isObject(data)) {
            return Map.of("snbt", data.tag().toString());
        }
        Map<String, Object> result = new LinkedHashMap<>();
        fields(data).forEach((name, field) -> result.put(name, value(field)));
        return Map.copyOf(result);
    }

    /**
     * A value as plain data for a reader. Raw NBT also exposes its fields directly, so a script or a probe report
     * can read {@code r["x"]}. The original SNBT is available under {@code snbt}.
     */
    public static Object readout(Value value) {
        if (!(value instanceof Value.Data data) || isObject(data)) {
            return value(value);
        }
        var fields = new LinkedHashMap<String, Object>();
        for (String key : data.tag().getAllKeys()) {
            Object plain = plain(data.tag().get(key));
            if (plain != null) {
                fields.put(key, plain);
            }
        }
        fields.put("snbt", data.tag().toString());
        return fields;
    }

    static Object plain(Tag tag) {
        if (tag instanceof NumericTag number) {
            return Double.isFinite(number.getAsDouble()) ? number.getAsDouble() : null;
        }
        if (tag instanceof StringTag text) {
            return text.getAsString();
        }
        if (tag instanceof CompoundTag compound) {
            var map = new LinkedHashMap<String, Object>();
            for (String key : compound.getAllKeys()) {
                Object plain = plain(compound.get(key));
                if (plain != null) {
                    map.put(key, plain);
                }
            }
            return map;
        }
        if (tag instanceof CollectionTag<?> list) {
            List<Object> items = new ArrayList<>();
            for (Tag item : list) {
                Object plain = plain(item);
                if (plain != null) {
                    items.add(plain);
                }
            }
            return items;
        }
        return null;
    }

    public static Value object(Map<String, Value> values) {
        var tag = new CompoundTag();
        tag.put("fields", Value.saveAll(values));
        return new Value.Data(tag);
    }

    private static boolean isObject(Value.Data data) {
        return data.tag().size() == 1 && data.tag().contains("fields", Tag.TAG_COMPOUND);
    }

    public static Map<String, Value> fields(Value value) {
        if (!(value instanceof Value.Data data) || !data.tag().contains("fields", Tag.TAG_COMPOUND)) {
            throw new IllegalArgumentException("expected an object");
        }
        return Value.loadAll(data.tag().getCompound("fields"));
    }
}
