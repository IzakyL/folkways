package io.github.izakyl.folkways.core.state.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerPlayer;

public class QueryRegistry {

    public static final QueryRegistry READS = new QueryRegistry();

    private final Map<String, Entry> entries;

    public QueryRegistry() {
        entries = new LinkedHashMap<>();
    }

    protected QueryRegistry(QueryRegistry shared) {
        entries = shared.entries;
    }

    private record Entry(ToolSpec spec, BiFunction<StateContext, JsonObject, ToolReply> read,
            Predicate<ServerPlayer> withoutColony) {
    }

    public void register(ToolSpec spec, BiFunction<StateContext, JsonObject, ToolReply> read) {
        register(spec, read, player -> false);
    }

    public void register(ToolSpec spec, BiFunction<StateContext, JsonObject, ToolReply> read,
            Predicate<ServerPlayer> withoutColony) {
        if (entries.putIfAbsent(spec.id(), new Entry(spec, read, withoutColony)) != null) {
            throw new IllegalArgumentException("Duplicate tool " + spec.id());
        }
    }

    public List<ToolSpec> specs() {
        return entries.values().stream().map(Entry::spec).toList();
    }

    public ToolReply execute(ServerPlayer player, String name, JsonObject args) {
        return execute(StateContext.forPlayer(player, CurrentColony.of(player).orElse(null)), name, args);
    }

    public ToolReply execute(StateContext context, String name, JsonObject args) {
        if (!context.server().isSameThread()) {
            throw new IllegalStateException("Tools must run on the server thread");
        }
        Entry entry = entries.get(name);
        if (entry == null) {
            return ToolReply.error("unknown_tool");
        }
        Colony colony = context.colony();
        if (colony == null && context.playerActor().filter(entry.withoutColony()).isEmpty()) {
            return ToolReply.error("not_member");
        }
        try {
            var errors = SchemaValidator.validate(entry.spec().schema(), args);
            if (!errors.isEmpty()) {
                return ToolReply.invalid(describeSchemaErrors(errors));
            }
            ToolReply reply = entry.read().apply(context, args);
            if (colony != null) {
                reply.data().addProperty("colony_id", colony.id().toString());
            }
            if (!reply.data().has("capture_tick")) {
                reply.data().addProperty("capture_tick", context.captureTick());
            }
            return reply.capped(context.server().registryAccess());
        } catch (IllegalArgumentException exception) {
            return ToolReply.invalid(exception.getMessage());
        }
    }

    public static String describeSchemaErrors(List<String> errors) {
        return String.join("; ", errors.stream().map(error -> error.startsWith("$.") ? error.substring(2) : error)
                .toList());
    }

    public static ToolSpec spec(String id, String description, JsonObject properties, String... required) {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        schema.add("properties", properties);
        schema.addProperty("additionalProperties", false);
        JsonArray keys = new JsonArray();
        for (String key : required) {
            keys.add(key);
        }
        schema.add("required", keys);
        return new ToolSpec(id, description, schema);
    }
}
