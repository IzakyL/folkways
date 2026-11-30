package io.github.izakyl.folkways.core.state.internal;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.FacilityExtent;
import io.github.izakyl.folkways.core.state.api.OperationRegistry;
import io.github.izakyl.folkways.core.state.api.QueryRegistry;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.state.api.ToolReply;
import io.github.izakyl.folkways.core.world.api.Fields;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.network.chat.Component;

final class FieldStatePaths {

    record FieldSource(WorldPos at, Fields.Source value) {
    }

    private FieldStatePaths() {
    }

    static void register(StateRegistry registry) {
        var spec = QueryRegistry.spec("write_field", "Create or delete a named field source.",
            ActionTools.fields("name:string", "value:object"), "name");
        registry.operations().registerInternal(new OperationRegistry.Spec(spec, "building", false),
            FieldStatePaths::prepare);
        registry.registerCreation("fields/*", keys -> { }, FieldStatePaths::operation, FieldStatePaths::operation,
            (context, keys, value) -> Scope.Affected.local(FacilityExtent.blocks(
                List.of(value.isJsonNull() ? source(context, entries(context.colony()).get(keys.getFirst()).value()).at()
                    : source(context, value).at()))));
        registry.captureWith((context, values, aliases) -> entries(context.colony()).forEach((name, entry) ->
            values.put("fields/" + StateRegistry.segment(name), entry.value().deepCopy())));
    }

    private static StateRegistry.Operation operation(List<String> keys, JsonElement value) {
        JsonObject args = new JsonObject();
        args.addProperty("name", keys.getFirst());
        if (!value.isJsonNull()) {
            args.add("value", StateTools.object(value));
        }
        return new StateRegistry.Operation("write_field", args);
    }

    static FieldSource source(StateContext context, JsonElement value) {
        var object = StateTools.object(value);
        WorldPos at = NodeStatePaths.at(context, object);
        var kind = Fields.all().stream().filter(field -> field.name().equals(object.get("field").getAsString()))
            .findFirst().orElseThrow(() -> new OperationRegistry.Refused("invalid_arguments"));
        double strength = object.get("strength").getAsDouble();
        double radius = object.get("radius").getAsDouble();
        if (!Double.isFinite(strength) || !Double.isFinite(radius) || radius <= 0 || radius > 128
                || Math.abs(strength) > 4) {
            throw new OperationRegistry.Refused("invalid_arguments");
        }
        return new FieldSource(at, new Fields.Source(kind, at.cell(), strength, radius, 0, Long.MAX_VALUE, false));
    }

    private static Map<String, FacilityStateEntries.Entry> entries(Colony colony) {
        return FacilityStateEntries.entries(colony, "fields");
    }

    private static OperationRegistry.Plan prepare(StateContext context, JsonObject args) {
        String name = args.get("name").getAsString();
        var entries = entries(context.colony());
        var before = entries.get(name);
        JsonElement value = args.has("value") ? args.get("value") : JsonNull.INSTANCE;
        if (before != null && !value.isJsonNull()) {
            throw new OperationRegistry.Refused("state_already_exists");
        }
        FieldSource source = value.isJsonNull() ? null : source(context, value);
        return new OperationRegistry.Plan(Component.translatable("folkways.tool.write_field", name), args,
            before == null ? "null" : before.value().toString(), () -> {
                if (source == null) {
                    FacilityStateEntries.remove(context, "fields", name);
                } else {
                    FacilityStateEntries.put(context, "fields", name, source.at(), value.getAsJsonObject());
                }
                return CompletableFuture.completedFuture(new ToolReply(args, List.of()));
            });
    }

}
