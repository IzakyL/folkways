package io.github.izakyl.folkways.core.state.internal;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.FacilityExtent;
import io.github.izakyl.folkways.core.state.api.Actor;
import io.github.izakyl.folkways.core.state.api.OperationRegistry;
import io.github.izakyl.folkways.core.state.api.QueryRegistry;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.state.api.ToolReply;
import io.github.izakyl.folkways.core.work.api.NodeKinds;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;

final class NodeStatePaths {

    private NodeStatePaths() {
    }

    static void register(StateRegistry registry) {
        var spec = QueryRegistry.spec("write_node", "Create or delete a named work node.",
            ActionTools.fields("name:string", "value:object"), "name");
        registry.operations().registerInternal(new OperationRegistry.Spec(spec, "building", false),
            NodeStatePaths::prepare);
        registry.registerCreation("nodes/*", keys -> { }, NodeStatePaths::operation, NodeStatePaths::operation,
            (context, keys, value) -> Scope.Affected.local(FacilityExtent.blocks(List.of(
                at(context, value.isJsonNull() ? value(context.colony(), keys.get(0)) : value)))));
        registry.captureWith((context, values, aliases) -> nodes(context.colony()).forEach((name, entry) ->
            values.put("nodes/" + StateRegistry.segment(name), entry.value().deepCopy())));
    }

    private static StateRegistry.Operation operation(List<String> keys, JsonElement value) {
        JsonObject args = new JsonObject();
        args.addProperty("name", keys.get(0));
        if (!value.isJsonNull()) {
            var object = StateTools.object(value);
            kind(object);
            args.add("value", object);
        }
        return new StateRegistry.Operation("write_node", args);
    }

    private static NodeKinds.Kind kind(JsonObject value) {
        if (!(value.get("kind") instanceof com.google.gson.JsonPrimitive kind) || !kind.isString()) {
            throw new OperationRegistry.Refused("invalid_node_kind");
        }
        return NodeKinds.of(PlatformIds.parse(kind.getAsString()))
            .filter(NodeKinds.Kind::direct).orElseThrow(() -> new OperationRegistry.Refused("invalid_node_kind"));
    }

    static WorldPos at(StateContext context, JsonElement value) {
        JsonObject object = StateTools.object(value);
        JsonElement at = object.get("at");
        BlockPos cell;
        if (at == null) {
            throw new OperationRegistry.Refused("invalid_arguments");
        }
        if (at.isJsonArray() && at.getAsJsonArray().size() == 3) {
            var list = at.getAsJsonArray();
            cell = new BlockPos(list.get(0).getAsInt(), list.get(1).getAsInt(), list.get(2).getAsInt());
        } else {
            cell = ActionTools.pos(at.getAsJsonObject());
        }
        JsonElement dimension = object.has("dimension") ? object.get("dimension")
            : at.isJsonObject() ? at.getAsJsonObject().get("dimension") : null;
        if (dimension != null) {
            return WorldPos.of(ResourceKey.create(Registries.DIMENSION,
                PlatformIds.parse(dimension.getAsString())), cell);
        }
        if (context.actor() instanceof Actor.Extension extension) {
            return extension.origin().at(cell);
        }
        if (context.actor() instanceof Actor.Structure structure) {
            return structure.anchor().at(cell);
        }
        if (context.actor() instanceof Actor.Building actor) {
            return Buildings.all(context.colony()).stream().filter(building -> building.id().equals(actor.id()))
                .findFirst().orElseThrow().anchor().at(cell);
        }
        return WorldPos.of(context.player().serverLevel(), cell);
    }

    private static Map<String, FacilityStateEntries.Entry> nodes(Colony colony) {
        return FacilityStateEntries.entries(colony, "nodes");
    }

    private static JsonElement value(Colony colony, String name) {
        var entry = nodes(colony).get(name);
        return entry == null ? JsonNull.INSTANCE : entry.value().deepCopy();
    }

    private static OperationRegistry.Plan prepare(StateContext context, JsonObject args) {
        String name = args.get("name").getAsString();
        JsonElement before = value(context.colony(), name);
        JsonObject value = args.has("value") ? args.getAsJsonObject("value") : null;
        if (value != null && !before.isJsonNull()) {
            throw new OperationRegistry.Refused("state_already_exists");
        }
        return new OperationRegistry.Plan(Component.translatable("folkways.tool.write_node", name), args, before.toString(), () -> {
            if (value == null) {
                FacilityStateEntries.remove(context, "nodes", name);
            } else {
                var at = at(context, value);
                createNode(at.level(context.server()).orElseThrow(), at, value);
                FacilityStateEntries.put(context, "nodes", name, at, value);
            }
            return CompletableFuture.completedFuture(new ToolReply(args, List.of()));
        });
    }

    static boolean wanted(ServerLevel level, WorldPos at, JsonObject value) {
        return kind(value).wanted().test(level, at, value.deepCopy());
    }

    static io.github.izakyl.folkways.core.work.api.Node createNode(ServerLevel level, WorldPos at, JsonObject value) {
        var kind = kind(value);
        var id = UUID.randomUUID();
        var node = kind.factory().create(level, id, at, value.deepCopy());
        if (!node.id().equals(id) || !node.spec().owner().equals(kind.id())) {
            throw new IllegalArgumentException("Node factory returned a different identity");
        }
        return node;
    }
}
