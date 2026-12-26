package io.github.izakyl.folkways.core.state.internal;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.facility.api.Routines;
import io.github.izakyl.folkways.core.front.api.operation.Commissioning;
import io.github.izakyl.folkways.core.front.engine.colony.Residents;
import io.github.izakyl.folkways.core.script.api.ColonyScripts;
import io.github.izakyl.folkways.core.state.api.OperationRegistry;
import io.github.izakyl.folkways.core.state.api.QueryRegistry;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.state.api.ToolReply;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import static io.github.izakyl.folkways.core.state.api.StateRegistry.segment;

public final class StateTools {

    private StateTools() {
    }

    public static void register(StateRegistry registry) {
        FacilityTools.register(registry);
        AccessStatePaths.register(registry);
        LevelStatePaths.register(registry);
        GroundStatePaths.register(registry);
        NodeStatePaths.register(registry);
        FieldStatePaths.register(registry);
        DistrictStatePaths.register(registry);
        registry.register("residents/*/name", keys -> uuid(keys, 0), (keys, value) -> {
            JsonObject args = arguments("resident_id", keys.get(0));
            args.add("name", value);
            return operation("rename_resident", args);
        }, null, StateRegistry.Footprint.GLOBAL);
        registry.register("residents/*/work/*", keys -> {
            uuid(keys, 0);
            id(keys, 1);
        }, (keys, value) -> workOperation("set_work", arguments("resident_id", keys.get(0)), keys, value),
            (keys, value) -> workOperation("set_work", arguments("resident_id", keys.get(0)), keys, value),
            StateTools::mergeWork, StateRegistry.Footprint.GLOBAL);
        for (String level : List.of("resident_groups/*", LevelStatePaths.COLONY)) {
            StateRegistry.Write write = (keys, value) -> workOperation("set_work_default",
                arguments("level", keys.size() == 1 ? LevelStatePaths.COLONY : keys.get(0)), keys, value);
            registry.register(level + "/work/*", keys -> id(keys, keys.size() - 1), write, write,
                StateTools::mergeWork, StateRegistry.Footprint.GLOBAL);
        }
        for (String pattern : List.of("colony", "colony/problems", "residents/*", "residents/*/trace", "residents/*/traits", "residents/*/relationships",
                "routines/*")) {
            registry.registerRead(pattern, keys -> { });
        }
        registry.registerCreation("surveys/*", keys -> { },
                (keys, value) -> operation("request_survey", object(value)), null, StateFootprints::requested);
        registry.registerCreation("builds/*", keys -> { }, (keys, value) -> {
            JsonObject args = object(value);
            JsonElement dimension = args.remove("dimension");
            if (dimension == null) {
                throw new OperationRegistry.Refused("invalid_arguments");
            }
            JsonObject at = args.has("at") ? object(args.get("at")) : new JsonObject();
            if (at.has("dimension") || (!args.has("at") && !args.has("points"))) {
                throw new OperationRegistry.Refused("invalid_arguments");
            }
            at.add("dimension", dimension);
            args.add("at", at);
            if (args.get("mirror") instanceof JsonPrimitive mirror && mirror.isBoolean()) {
                args.addProperty("mirror", mirror.getAsBoolean() ? "front_back" : "none");
            }
            return operation("commission_build", args);
        }, (keys, value) -> operation("cancel_build", arguments("id", keys.get(0))), StateFootprints::build);
        var actions = registry.operations();
        var write = QueryRegistry.spec("set_script", "Write a colony script library.",
                ActionTools.fields("name:string", "source:string"), "name", "source");
        var delete = QueryRegistry.spec("delete_script", "Delete a colony script library.",
                ActionTools.fields("name:string"), "name");
        actions.registerInternal(new OperationRegistry.Spec(write, "settings", false, true), StateTools::script);
        actions.registerInternal(new OperationRegistry.Spec(delete, "settings", true), StateTools::script);
        registry.register("scripts/*", keys -> {
            if (!ColonyScripts.validName(keys.get(0))) {
                throw new OperationRegistry.Refused("invalid_arguments");
            }
        }, (keys, value) -> {
            JsonObject args = arguments("name", keys.get(0));
            args.add("source", value);
            return operation("set_script", args);
        }, (keys, value) -> operation("delete_script", arguments("name", keys.get(0))), StateRegistry.Footprint.GLOBAL);
        registry.captureWith(StateTools::capture);
        registry.captureReplies(StateTools::captureReplies);
    }

    private static OperationRegistry.Plan script(StateContext context, JsonObject args) {
        String name = args.get("name").getAsString();
        String source = args.has("source") ? args.get("source").getAsString() : null;
        if (source != null && source.length() > 8192) {
            throw new OperationRegistry.Refused("script_size_cap");
        }
        String before = ColonyScripts.snapshot(context.colony()).get(name);
        var summary = Component.translatable(source == null ? "folkways.tool.delete_script"
                : "folkways.tool.set_script", name);
        return new OperationRegistry.Plan(summary, args, before == null ? "null" : new JsonPrimitive(before).toString(),
                () -> {
                    ColonyScripts.write(context.colony(), name, source);
                    return CompletableFuture.completedFuture(new ToolReply(args, List.of()));
                });
    }

    private static void captureReplies(StateContext context, Map<String, ToolReply> values) {
        JsonObject empty = new JsonObject();
        values.put("colony", ReadTools.overview(context, empty));
        values.put("colony/problems", ReadTools.problems(context, empty));
        for (var resident : context.colony().residents()) {
            String id = resident.id().toString();
            String path = "residents/" + id;
            JsonObject args = arguments("resident_id", id);
            ToolReply residentReply = ReadTools.resident(context, args);
            values.put(path, residentReply);
            if (residentReply.data().has("relationships")) {
                JsonObject relationships = residentReply.data().getAsJsonObject("relationships");
                values.put(path + "/relationships", new ToolReply(relationships, List.of()));
            }
            if (residentReply.data().has("traits")) {
                JsonObject traits = new JsonObject();
                traits.add("traits", residentReply.data().get("traits"));
                values.put(path + "/traits", new ToolReply(traits, List.of()));
            }
            values.put(path + "/trace", PlanReads.read(context, args, "trace", false));
        }
        values.values().forEach(reply -> {
            reply.data().addProperty("colony_id", context.colony().id().toString());
            if (!reply.data().has("capture_tick")) {
                reply.data().addProperty("capture_tick", context.captureTick());
            }
        });
    }

    // None, as a part or as the whole rule, follows the level above again.
    private static StateRegistry.Operation workOperation(String name, JsonObject args, List<String> keys,
            JsonElement value) {
        JsonObject given = value.isJsonNull() ? new JsonObject() : object(value);
        if (given.keySet().stream().anyMatch(key -> !key.equals("allowed") && !key.equals("keenness"))) {
            throw new OperationRegistry.Refused("invalid_arguments");
        }
        if (given.size() == 0 && !value.isJsonNull()) {
            throw new OperationRegistry.Refused("missing_work_change");
        }
        for (String part : List.of("allowed", "keenness")) {
            if (value.isJsonNull() || given.has(part) && given.get(part).isJsonNull()) {
                args.addProperty("follow_" + part, true);
            } else if (given.has(part)) {
                args.add(part, given.get(part));
            }
        }
        args.addProperty("vocation", keys.get(keys.size() - 1));
        return operation(name, args);
    }

    private static JsonElement mergeWork(JsonElement before, JsonElement after) {
        if (before instanceof JsonObject work) {
            JsonObject merged = work.deepCopy();
            after.getAsJsonObject().entrySet().forEach(entry -> merged.add(entry.getKey(), entry.getValue()));
            return merged;
        }
        return after;
    }

    private static StateRegistry.Operation operation(String action, JsonObject args) {
        return new StateRegistry.Operation(action, args);
    }

    static JsonObject object(JsonElement value) {
        if (!value.isJsonObject()) {
            throw new OperationRegistry.Refused("invalid_arguments");
        }
        return value.getAsJsonObject().deepCopy();
    }

    static JsonObject arguments(String key, String value) {
        JsonObject args = new JsonObject();
        args.addProperty(key, value);
        return args;
    }

    private static void uuid(List<String> keys, int index) {
        String key = keys.get(index);
        if (!UUID.fromString(key).toString().equals(key)) {
            throw new OperationRegistry.Refused("invalid_arguments");
        }
    }

    private static void id(List<String> keys, int index) {
        String key = keys.get(index);
        if (!PlatformIds.parse(key).toString().equals(key)) {
            throw new OperationRegistry.Refused("invalid_arguments");
        }
    }

    private static void capture(StateContext context, Map<String, JsonElement> values, Map<String, String> aliases) {
        var colony = context.colony();
        var server = context.server();
        var vocations = Vocations.all();
        AccessStatePaths.capture(context, values);
        Residents.of(colony, server).forEach(body -> {
            String prefix = "residents/" + body.mob().getUUID();
            var name = body.mob().getCustomName();
            values.put(prefix + "/name", new JsonPrimitive(name == null ? "" : name.getString()));
            var licences = body.licences();
            for (var vocation : vocations) {
                licences.trade(vocation).ifPresent(trade -> values.put(prefix + "/work/" + segment(
                        vocation.id().toString()), LevelStatePaths.rule(licences.own(trade))));
            }
        });
        for (var survey : SurveyReads.surveys(context, new JsonObject()).data().getAsJsonArray("surveys")) {
            values.put("surveys/" + survey.getAsJsonObject().get("id").getAsString(), survey);
        }
        Commissioning.source().ifPresent(source -> source.orders(colony).forEach(order -> {
            JsonObject entry = arguments("id", order.id().toString());
            entry.addProperty("name", order.name());
            entry.addProperty("pattern", order.pattern());
            entry.addProperty("status", order.cancelling() ? "cancelling" : "active");
            JsonObject anchor = ToolText.position(order.anchor(), server);
            entry.add("anchor", anchor);
            if (anchor.has("dimension")) {
                entry.add("dimension", anchor.get("dimension"));
            }
            if (order.path()) {
                JsonArray points = new JsonArray();
                order.marks().forEach(point -> points.add(xyz(point)));
                entry.add("points", points);
            } else if (!order.marks().isEmpty()) {
                entry.add("at", xyz(order.marks().get(0)));
                entry.add("to", xyz(order.marks().get(order.marks().size() - 1)));
            }
            order.progress().ifPresent(progress -> {
                entry.addProperty("placed", progress.placed());
                entry.addProperty("total", progress.total());
            });
            values.put("builds/" + order.id(), entry);
        }));
        ColonyScripts.snapshot(colony).forEach((name, source) ->
                values.put("scripts/" + name, new JsonPrimitive(source)));
        for (var routine : Routines.library()) {
            JsonObject data = arguments("description", routine.description());
            data.add("args", routine.argumentSchema());
            JsonArray writes = new JsonArray();
            routine.writeTargets().forEach(writes::add);
            data.add("writes", writes);
            values.put("routines/" + segment(routine.id().toString()), data);
        }
    }

    private static JsonObject xyz(BlockPos point) {
        JsonObject entry = new JsonObject();
        entry.addProperty("x", point.getX());
        entry.addProperty("y", point.getY());
        entry.addProperty("z", point.getZ());
        return entry;
    }
}
