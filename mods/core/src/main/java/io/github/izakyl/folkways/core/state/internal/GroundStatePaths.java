package io.github.izakyl.folkways.core.state.internal;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import io.github.izakyl.folkways.core.build.Building;
import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.colony.api.Claim;
import io.github.izakyl.folkways.core.facility.api.FacilityExtent;
import io.github.izakyl.folkways.core.front.api.Delegation;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.engine.Enrollments;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyGround;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySites;
import io.github.izakyl.folkways.core.state.api.OperationRegistry;
import io.github.izakyl.folkways.core.state.api.QueryRegistry;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.state.api.ToolReply;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

public final class GroundStatePaths {

    private GroundStatePaths() {
    }

    static void register(StateRegistry registry) {
        var actions = registry.operations();
        var rename = QueryRegistry.spec("rename_building", "Rename a completed building.",
                ActionTools.fields("id:string", "name:string"), "id", "name");
        actions.registerInternal(new OperationRegistry.Spec(rename, "building", false), GroundStatePaths::rename);
        var hold = QueryRegistry.spec("hold_block", "Register a block.",
                ActionTools.fields("dimension:string", "cell:string", "as:string"), "dimension", "cell", "as");
        var release = QueryRegistry.spec("release_block", "Release a block.",
                ActionTools.fields("dimension:string", "cell:string"), "dimension", "cell");
        actions.registerInternal(new OperationRegistry.Spec(hold, "building", false), GroundStatePaths::block);
        actions.registerInternal(new OperationRegistry.Spec(release, "building", true), GroundStatePaths::block);

        var edit = QueryRegistry.spec("building_action", "Undo, rerun or delete a completed building.",
                ActionTools.fields("id:string", "do:string"), "id", "do");
        actions.registerInternal(new OperationRegistry.Spec(edit, "building", true), GroundStatePaths::buildingAction);
        registry.register("buildings/*", keys -> buildingId(keys.getFirst()), null,
                (keys, value) -> action(keys.getFirst(), "delete"), GroundStatePaths::buildingExtent);
        registry.registerCreation("buildings/*/actions/*", keys -> buildingId(keys.getFirst()), (keys, value) -> {
            var args = StateTools.object(value);
            if (args.size() != 1 || !(args.get("do") instanceof JsonPrimitive verb) || !verb.isString()
                    || !List.of("undo", "rerun").contains(verb.getAsString())) {
                throw new OperationRegistry.Refused("invalid_arguments");
            }
            return action(keys.getFirst(), verb.getAsString());
        }, null, GroundStatePaths::buildingExtent);
        registry.register("buildings/*/name", keys -> buildingId(keys.getFirst()), (keys, value) -> {
            JsonObject args = new JsonObject();
            args.addProperty("id", keys.getFirst());
            args.add("name", value);
            return new StateRegistry.Operation("rename_building", args);
        }, null, (context, keys, value) -> {
            Building record = building(context, keys.getFirst());
            return Scope.Affected.local(FacilityExtent.blocks(record.cells().stream()
                    .map(record.anchor()::at).toList()));
        });
        registry.register("blocks/*/*", GroundStatePaths::parse, (keys, value) -> {
            JsonObject args = blockArguments(keys);
            JsonObject entry = StateTools.object(value);
            if (entry.size() != 1 || !(entry.get("as") instanceof JsonPrimitive kind) || !kind.isString()) {
                throw new OperationRegistry.Refused("invalid_arguments");
            }
            args.addProperty("as", delegation(kind.getAsString()).id().toString());
            return new StateRegistry.Operation("hold_block", args);
        }, (keys, value) -> new StateRegistry.Operation("release_block", blockArguments(keys)),
                (before, after) -> blockValue(delegation(after.getAsJsonObject().get("as").getAsString()).id()),
                (context, keys, value) -> Scope.Affected.local(FacilityExtent.blocks(List.of(parse(keys)))));
        registry.registerRead("rooms/*/*", GroundStatePaths::parse);
        registry.captureWith(GroundStatePaths::capture);
    }

    private static Scope.Affected buildingExtent(StateContext context, List<String> keys, JsonElement value) {
        Building record = building(context, keys.getFirst());
        return Scope.Affected.local(FacilityExtent.blocks(record.cells().stream().map(record.anchor()::at).toList()));
    }

    private static StateRegistry.Operation action(String id, String verb) {
        JsonObject args = new JsonObject();
        args.addProperty("id", id);
        args.addProperty("do", verb);
        return new StateRegistry.Operation("building_action", args);
    }

    private static OperationRegistry.Plan buildingAction(StateContext context, JsonObject args) {
        if (context.scope() != Scope.COLONY) {
            throw new OperationRegistry.Refused("out_of_scope");
        }
        Building record = building(context, args.get("id").getAsString());
        String verb = args.get("do").getAsString();
        var title = switch (verb) {
            case "undo" -> Component.translatable("folkways.tool.building.undo", record.name());
            case "rerun" -> Component.translatable("folkways.tool.building.rerun", record.name());
            case "delete" -> Component.translatable("folkways.tool.building.delete", record.name());
            default -> throw new OperationRegistry.Refused("invalid_arguments");
        };
        return new OperationRegistry.Plan(title, args,
                record.toString(), () -> {
                    Building current = building(context, record.id().toString());
                    var result = switch (verb) {
                        case "undo" -> Buildings.undo(context.colony(), current);
                        case "rerun" -> Buildings.rerun(context.colony(), current);
                        case "delete" -> Buildings.delete(context.colony(), current);
                        default -> throw new OperationRegistry.Refused("invalid_arguments");
                    };
                    JsonObject reply = new JsonObject();
                    JsonArray skipped = new JsonArray();
                    result.skipped().forEach(skipped::add);
                    reply.add("skipped", skipped);
                    JsonArray failed = new JsonArray();
                    result.failed().forEach(failed::add);
                    reply.add("failed", failed);
                    return CompletableFuture.completedFuture(new ToolReply(reply, List.of()));
                });
    }

    private static UUID buildingId(String text) {
        UUID id = UUID.fromString(text);
        if (!id.toString().equals(text)) {
            throw new OperationRegistry.Refused("invalid_arguments");
        }
        return id;
    }

    private static Building building(StateContext context, String id) {
        return Buildings.all(context.colony()).stream().filter(record -> record.id().equals(buildingId(id)))
                .findFirst().orElseThrow(() -> new OperationRegistry.Refused("unknown_building"));
    }

    private static WorldPos parse(List<String> keys) {
        try {
            ResourceLocation dimension = ResourceLocation.parse(keys.getFirst());
            String[] parts = keys.get(1).split(",", -1);
            if (!dimension.toString().equals(keys.getFirst()) || parts.length != 3) {
                throw new IllegalArgumentException();
            }
            BlockPos cell = new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                    Integer.parseInt(parts[2]));
            if (!coordinates(cell).equals(keys.get(1))) {
                throw new IllegalArgumentException();
            }
            return WorldPos.of(ResourceKey.create(Registries.DIMENSION, dimension), cell);
        } catch (RuntimeException failure) {
            throw new OperationRegistry.Refused("invalid_arguments");
        }
    }

    private static String coordinates(BlockPos cell) {
        return cell.getX() + "," + cell.getY() + "," + cell.getZ();
    }

    private static JsonObject blockArguments(List<String> keys) {
        JsonObject args = new JsonObject();
        args.addProperty("dimension", keys.getFirst());
        args.addProperty("cell", keys.get(1));
        return args;
    }

    private static List<Delegation> blockDelegations() {
        return Enrollments.delegations().stream()
                .filter(kind -> kind.shape() instanceof Shape.Block || kind.shape() instanceof Shape.Point).toList();
    }

    private static String shortName(ResourceLocation id) {
        return blockDelegations().stream().filter(kind -> kind.id().getPath().equals(id.getPath())).count() == 1
                ? id.getPath() : id.toString();
    }

    public static List<String> blockKinds() {
        return blockDelegations().stream().map(kind -> shortName(kind.id())).sorted().toList();
    }

    private static Delegation delegation(String name) {
        return blockDelegations().stream()
                .filter(kind -> kind.id().toString().equals(name) || shortName(kind.id()).equals(name))
                .findFirst().orElseThrow(() -> new OperationRegistry.Refused("invalid_arguments"));
    }

    private static OperationRegistry.Plan rename(StateContext context, JsonObject args) {
        Building record = building(context, args.get("id").getAsString());
        return new OperationRegistry.Plan(Component.translatable("folkways.tool.building.rename", record.name()), args, record.name(),
                () -> {
                    if (!Buildings.rename(context.colony(), record.id(), args.get("name").getAsString())) {
                        throw new OperationRegistry.Refused("unknown_building");
                    }
                    return CompletableFuture.completedFuture(new ToolReply(args, List.of()));
                });
    }

    private static OperationRegistry.Plan block(StateContext context, JsonObject args) {
        WorldPos at = parse(List.of(args.get("dimension").getAsString(), args.get("cell").getAsString()));
        var level = at.level(context.server()).orElseThrow(() -> new OperationRegistry.Refused("invalid_arguments"));
        var cell = at.cell();
        var kind = args.has("as") ? delegation(args.get("as").getAsString()) : null;
        var before = ColonyGround.heldAt(level, context.colony(), cell);
        if (!WorldPos.of(level, cell).equals(at) || before.filter(claim -> !registeredBlock(claim)).isPresent()) {
            throw new OperationRegistry.Refused("invalid_arguments");
        }
        if (kind != null && (ColonySites.accepting(level, cell).filter(kind::equals).isEmpty()
                || !ColonySites.anchor(level, cell).equals(cell)
                || (kind.shape() instanceof Shape.Block && level.getBlockEntity(cell) == null))) {
            throw new OperationRegistry.Refused("invalid_arguments");
        }
        return new OperationRegistry.Plan(Component.translatable(kind == null ? "folkways.tool.block.release" : "folkways.tool.block.add"),
                args, before.map(claim -> claim.owner().toString()).orElse("null"), () -> {
                    if (!WorldPos.of(level, cell).equals(at)) {
                        throw new OperationRegistry.Refused("invalid_arguments");
                    }
                    if (kind == null) {
                        if (ColonyGround.heldAt(level, context.colony(), cell).filter(
                                GroundStatePaths::registeredBlock).isPresent()) {
                            ColonyGround.letGo(level, context.colony(), cell);
                        }
                    } else if (ColonyGround.heldAt(level, context.colony(), cell)
                            .filter(claim -> claim.owner().equals(kind.id()) && registeredBlock(claim)
                                && !context.colony().view(level).suspended(claim.id())).isEmpty()) {
                        var holding = ColonyGround.hold(level, context.colony(), kind.id(), cell)
                            .orElseThrow(() -> new OperationRegistry.Refused("invalid_arguments"));
                        JsonObject result = args.deepCopy();
                        result.addProperty("holding_id", holding.id().toString());
                        return CompletableFuture.completedFuture(new ToolReply(result, List.of()));
                    }
                    return CompletableFuture.completedFuture(new ToolReply(args, List.of()));
                });
    }

    private static boolean registeredBlock(Claim claim) {
        return claim.what().singleCell().isPresent()
                && blockDelegations().stream().anyMatch(kind -> kind.id().equals(claim.owner()));
    }

    private static JsonObject blockValue(ResourceLocation id) {
        JsonObject entry = new JsonObject();
        entry.addProperty("as", shortName(id));
        return entry;
    }

    private static void capture(StateContext context, Map<String, JsonElement> values, Map<String, String> aliases) {
        for (var view : context.colony().views(context.server())) {
            var level = view.level();
            for (var cached : HousingRooms.cards(level)) {
                var room = cached.room();
                JsonObject card = new JsonObject();
                card.addProperty("grade", Math.max(0, room.grade().tier));
                card.addProperty("completeness", room.completeness());
                card.addProperty("spaciousness", room.spaciousness());
                card.addProperty("comfort", room.comfort());
                card.addProperty("suggestion", room.problem());
                card.add("uses", new com.google.gson.Gson().toJsonTree(cached.uses()));
                if (room.mixedBlock() != null) {
                    card.addProperty("mixed_block", coordinates(room.mixedBlock()));
                }
                values.put("rooms/" + StateRegistry.segment(level.dimension().location().toString())
                    + "/" + coordinates(cached.anchor()), card);
            }
        }
        for (Building record : Buildings.all(context.colony())) {
            String path = "buildings/" + record.id();
            JsonObject summary = new JsonObject();
            summary.addProperty("source", record.source());
            summary.addProperty("name", record.name());
            summary.add("anchor", ToolText.position(record.anchor(), context.server()));
            summary.addProperty("facing", record.facing().getName());
            summary.addProperty("cells", record.cells().size());
            JsonArray marks = new JsonArray();
            record.marks().cells().keySet().stream().sorted().forEach(marks::add);
            summary.add("marks", marks);
            summary.addProperty("built_at", record.builtAt());
            values.put(path, summary);
            values.put(path + "/name", new JsonPrimitive(record.name()));
        }
        for (var claim : context.colony().claims()) {
            if (!registeredBlock(claim)) {
                continue;
            }
            claim.what().singleCell().ifPresent(at -> {
                if (at.realm() instanceof Realm.Dimension dimension) {
                    values.put("blocks/" + StateRegistry.segment(dimension.id().location().toString())
                            + "/" + coordinates(at.cell()), blockValue(claim.owner()));
                }
            });
        }
    }
}
