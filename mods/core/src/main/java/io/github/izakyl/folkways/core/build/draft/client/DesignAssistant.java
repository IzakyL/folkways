package io.github.izakyl.folkways.core.build.draft.client;

import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.front.api.Schema;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Optional chat panel. Only an explicit question captures a copy of the open buffer for run(script). */
public interface DesignAssistant {
    void ask(String prompt, JsonObject snapshot);
    void stop();
    boolean running();
    List<Component> entries();
    Optional<JsonObject> proposal();

    static boolean matches(JsonObject edit, String revision) {
        var value = edit.get("revision");
        return revision != null && value != null && value.isJsonPrimitive() && revision.equals(value.getAsString());
    }

    /** Validate a proposal against the newly compiled schema before swapping the open design. */
    static void adjust(Schema schema, KnobValues values, JsonObject changes) {
        for (var entry : changes.entrySet()) {
            String key = entry.getKey();
            var setting = schema.find(key).orElseThrow(() -> new IllegalArgumentException(key));
            var value = entry.getValue().getAsJsonPrimitive();
            if (setting instanceof Schema.Setting.Flag && value.isBoolean()) {
                values.set(key, value.getAsBoolean());
            } else if (setting instanceof Schema.Setting.Count count && value.isNumber()) {
                int number = value.getAsBigDecimal().intValueExact();
                if (number < count.min() || number > count.max()) {
                    throw new IllegalArgumentException(key);
                }
                values.set(count, number);
            } else if (setting instanceof Schema.Setting.Choice choice && value.isString()) {
                var id = ResourceLocation.parse(value.getAsString());
                if (!choice.options().contains(id)) {
                    throw new IllegalArgumentException(key);
                }
                values.choose(choice, id);
            } else {
                throw new IllegalArgumentException(key);
            }
        }
    }

    final class Panel {
        private static Supplier<DesignAssistant> chat;

        private Panel() {
        }

        public static void install(Supplier<DesignAssistant> provider) {
            chat = provider;
        }

        public static Optional<DesignAssistant> open() {
            return Optional.ofNullable(chat).map(Supplier::get);
        }
    }
}
