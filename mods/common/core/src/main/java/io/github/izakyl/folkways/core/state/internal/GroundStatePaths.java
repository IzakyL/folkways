package io.github.izakyl.folkways.core.state.internal;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.persist.upgrade.NamespaceIds;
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
import io.github.izakyl.folkways.core.world.api.BlockLinks;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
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
        registry.register("buildings/*", keys -> buildingId(keys.get(0)), null,
                (keys, value) -> action(keys.get(0), "delete"), GroundStatePaths::buildingExtent);
        registry.registerCreation("buildings/*/actions/*", keys -> buildingId(keys.get(0)), (keys, value) -> {
            var args = StateTools.object(value);
            if (args.size() != 1 || !(args.get("do") instanceof JsonPrimitive verb) || !verb.isString()
                    || !List.of("undo", "rerun").contains(verb.getAsString())) {
                throw new OperationRegistry.Refused("invalid_arguments");
            }
            return action(keys.get(0), verb.getAsString());
        }, null, GroundStatePaths::buildingExtent);
        registry.register("buildings/*/name", keys -> buildingId(keys.get(0)), (keys, value) -> {
            JsonObject args = new JsonObject();
            args.addProperty("id", keys.get(0));
            args.add("name", value);
            return new StateRegistry.Operation("rename_building", args);
        }, null, (context, keys, value) -> {
            Building record = building(context, keys.get(0));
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
        var link = QueryRegistry.spec("link_block", "Link a typewriter to terminals and stations in its own structure.",
                ActionTools.fields("dimension:string", "cell:string", "links:array"), "dimension", "cell", "links");
        actions.registerInternal(new OperationRegistry.Spec(link, "building", true), GroundStatePaths::link);
        registry.register("blocks/*/*/links", GroundStatePaths::parse, (keys, value) -> {
            JsonObject args = blockArguments(keys);
            args.add("links", links(value));
            return new StateRegistry.Operation("link_block", args);
        }, (keys, value) -> {
            JsonObject args = blockArguments(keys);
            args.add("links", new JsonArray());
            return new StateRegistry.Operation("link_block", args);
        }, (before, after) -> links(after), GroundStatePaths::linkExtent);
        registry.registerRead("rooms/*/*", GroundStatePaths::parse);
        registry.captureWith(GroundStatePaths::capture);
    }

    /** Links are a list of cells in the hub's realm, each {@code [x, y, z]}, {@code {x, y, z}} or "x,y,z". */
    private static JsonArray links(JsonElement value) {
        if (!(value instanceof JsonArray cells)) {
            throw new OperationRegistry.Refused("invalid_arguments");
        }
        var seen = new java.util.LinkedHashSet<BlockPos>();
        for (JsonElement cell : cells) {
            seen.add(linkCell(cell));
        }
        JsonArray links = new JsonArray();
        seen.stream().sorted().forEach(cell -> {
            JsonArray at = new JsonArray();
            at.add(cell.getX());
            at.add(cell.getY());
            at.add(cell.getZ());
            links.add(at);
        });
        return links;
    }

    private static BlockPos linkCell(JsonElement cell) {
        try {
            if (cell instanceof JsonArray xyz && xyz.size() == 3) {
                return new BlockPos(whole(xyz.get(0)), whole(xyz.get(1)), whole(xyz.get(2)));
            }
            if (cell instanceof JsonObject xyz && xyz.size() == 3) {
                return new BlockPos(whole(xyz.get("x")), whole(xyz.get("y")), whole(xyz.get("z")));
            }
            if (cell instanceof JsonPrimitive text && text.isString()) {
                return parse(List.of("minecraft:overworld", text.getAsString())).cell();
            }
        } catch (RuntimeException malformed) {
            // Refused below.
        }
        throw new OperationRegistry.Refused("invalid_arguments");
    }

    private static int whole(JsonElement amount) {
        double value = amount.getAsDouble();
        if (value != Math.rint(value) || Math.abs(value) > Integer.MAX_VALUE) {
            throw new IllegalArgumentException();
        }
        return (int) value;
    }

    /** A link write touches the hub, the cells it links and those it lets go of. */
    private static Scope.Affected linkExtent(StateContext context, List<String> keys, JsonElement value) {
        WorldPos hub = parse(keys);
        var cells = new java.util.LinkedHashSet<WorldPos>();
        cells.add(hub);
        if (value instanceof JsonArray) {
            for (JsonElement cell : links(value)) {
                cells.add(new WorldPos(hub.realm(), linkCell(cell)));
            }
        }
        linked(context, hub).ifPresent(cells::addAll);
        return Scope.Affected.local(FacilityExtent.blocks(List.copyOf(cells)));
    }

    private static Optional<List<WorldPos>> linked(StateContext context, WorldPos hub) {
        return hub.level(context.server()).flatMap(level -> BlockLinks.linker().flatMap(linker ->
                linker.links(level, hub.block(level)).map(cells -> cells.stream()
                        .map(cell -> WorldPos.of(level, cell)).toList())));
    }

    private static OperationRegistry.Plan link(StateContext context, JsonObject args) {
        WorldPos at = parse(List.of(args.get("dimension").getAsString(), args.get("cell").getAsString()));
        var linker = BlockLinks.linker().orElseThrow(() -> new OperationRegistry.Refused("invalid_arguments"));
        var level = at.level(context.server()).orElseThrow(() -> new OperationRegistry.Refused("invalid_arguments"));
        BlockPos hub = at.block(level);
        if (!WorldPos.of(level, hub).equals(at)) {
            throw new OperationRegistry.Refused("invalid_arguments");
        }
        var before = linker.links(level, hub).orElseThrow(() -> new OperationRegistry.Refused("invalid_arguments"));
        List<BlockPos> targets = new ArrayList<>();
        for (JsonElement cell : links(args.get("links"))) {
            WorldPos target = new WorldPos(at.realm(), linkCell(cell));
            BlockPos stored = target.block(level);
            // Links stay inside the hub's own structure, which also keeps a dimension's links off any ship.
            if (!WorldPos.of(level, stored).equals(target)) {
                throw new OperationRegistry.Refused("invalid_arguments");
            }
            if (!before.contains(stored)) {
                linker.refusal(level, hub, stored).ifPresent(reason -> {
                    throw new OperationRegistry.Refused("invalid_arguments: " + reason, "invalid_arguments",
                            Component.literal(target.cell().toShortString() + ": " + reason));
                });
            }
            targets.add(stored);
        }
        return new OperationRegistry.Plan(Component.literal(targets.isEmpty() ? "Unlink typewriter"
                : "Link typewriter to " + targets.size() + " block(s)"), args, String.valueOf(before.size()), () -> {
                    if (!WorldPos.of(level, hub).equals(at) || linker.links(level, hub).isEmpty()) {
                        throw new OperationRegistry.Refused("invalid_arguments");
                    }
                    linker.link(level, hub, targets);
                    JsonObject reply = new JsonObject();
                    reply.addProperty("linked", linker.links(level, hub).map(List::size).orElse(0));
                    return CompletableFuture.completedFuture(new ToolReply(reply, List.of()));
                });
    }

    private static Scope.Affected buildingExtent(StateContext context, List<String> keys, JsonElement value) {
        Building record = building(context, keys.get(0));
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

    /** A cell path's realm is a dimension id or {@code frame:<uuid>}; its cell is the realm's own. */
    private static WorldPos parse(List<String> keys) {
        try {
            Realm realm = Realm.ofKey(keys.get(0)).orElseThrow(IllegalArgumentException::new);
            String[] parts = keys.get(1).split(",", -1);
            if (parts.length != 3) {
                throw new IllegalArgumentException();
            }
            BlockPos cell = new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                    Integer.parseInt(parts[2]));
            if (!coordinates(cell).equals(keys.get(1))) {
                throw new IllegalArgumentException();
            }
            return new WorldPos(realm, cell);
        } catch (RuntimeException failure) {
            throw new OperationRegistry.Refused("invalid_arguments");
        }
    }

    /** The state path of a cell: {@code blocks/<dimension or frame:<uuid>>/<x>,<y>,<z>} in the realm's own cells. */
    public static String blockPath(WorldPos at) {
        return "blocks/" + StateRegistry.segment(at.realm().key()) + "/" + coordinates(at.cell());
    }

    private static String coordinates(BlockPos cell) {
        return cell.getX() + "," + cell.getY() + "," + cell.getZ();
    }

    private static JsonObject blockArguments(List<String> keys) {
        JsonObject args = new JsonObject();
        args.addProperty("dimension", keys.get(0));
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
        // Scripts kept with a building or a facility carry no version, and may still write a kind's former id.
        String current = NamespaceIds.current(name);
        return blockDelegations().stream()
                .filter(kind -> kind.id().toString().equals(current) || shortName(kind.id()).equals(current))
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
        var cell = at.block(level);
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
            claim.what().singleCell().ifPresent(at -> values.put(blockPath(at), blockValue(claim.owner())));
        }
        BlockLinks.linker().ifPresent(linker -> {
            // A colony's links are read wherever it holds ground or keeps a building record.
            var levels = new java.util.LinkedHashSet<net.minecraft.server.level.ServerLevel>();
            context.colony().views(context.server()).forEach(view -> levels.add(view.level()));
            Buildings.all(context.colony()).forEach(record -> record.anchor().level(context.server())
                    .ifPresent(levels::add));
            for (var level : levels) {
                linker.hubs(level).forEach((hub, cells) -> {
                    WorldPos at = WorldPos.of(level, hub);
                    JsonArray links = new JsonArray();
                    cells.stream().map(cell -> WorldPos.of(level, cell))
                            .filter(cell -> cell.realm().equals(at.realm())).map(WorldPos::cell).sorted()
                            .forEach(cell -> {
                                JsonArray xyz = new JsonArray();
                                xyz.add(cell.getX());
                                xyz.add(cell.getY());
                                xyz.add(cell.getZ());
                                links.add(xyz);
                            });
                    values.put(blockPath(at) + "/links", links);
                });
            }
        });
    }
}
