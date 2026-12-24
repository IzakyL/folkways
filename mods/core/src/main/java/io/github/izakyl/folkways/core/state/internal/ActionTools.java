package io.github.izakyl.folkways.core.state.internal;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.facility.api.ResidentGroups;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.api.operation.Commissioning;
import io.github.izakyl.folkways.core.front.engine.Enrollments;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.front.engine.colony.Residents;
import io.github.izakyl.folkways.core.front.engine.colony.ZoneDrafts;
import io.github.izakyl.folkways.core.front.engine.operation.ResidentChanges;
import io.github.izakyl.folkways.core.front.engine.operation.SettingChanges;
import io.github.izakyl.folkways.core.front.engine.operation.WorkLevel;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.Participations;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.resident.api.WorkRule;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import io.github.izakyl.folkways.core.state.api.OperationRegistry;
import io.github.izakyl.folkways.core.state.api.QueryRegistry;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.ToolReply;
import io.github.izakyl.folkways.core.state.api.ToolSpec;
import io.github.izakyl.folkways.core.vocation.api.Keenness;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

public final class ActionTools {

    private ActionTools() {
    }

    public static void register(OperationRegistry registry) {
        JsonObject setting = fields("scope:string", "key:string", "zone_or_path:string");
        setting.add("value", new JsonObject());
        register(registry, "set_setting",
                "Set a schema setting. Value is a boolean, count, choice id, working hours, or item-query list.",
                "settings", false, setting, ActionTools::setting, "scope", "key", "value");
        register(registry, "set_work", "Set a loaded resident's own work permission and/or keenness (1 through 4), "
                        + "or have either follow its groups and the colony.",
                "work", false, fields("resident_id:string", "vocation:string", "allowed:boolean", "keenness:integer",
                        "follow_allowed:boolean", "follow_keenness:boolean"),
                ActionTools::work, "resident_id", "vocation");
        // It changes every resident under the level at once, so it always asks.
        registry.register(new OperationRegistry.Spec(QueryRegistry.spec("set_work_default",
                "Set work permission and/or keenness for all residents that follow a level: colony or a resident group id.",
                fields("level:string", "vocation:string", "allowed:boolean", "keenness:integer",
                        "follow_allowed:boolean", "follow_keenness:boolean"), "level", "vocation"),
                "work", false, true), ActionTools::workDefault);
        register(registry, "rename_resident", "Set a resident's custom display name; empty clears it.",
                "residents", false, fields("resident_id:string", "name:string"), ActionTools::rename,
                "resident_id", "name");
        JsonObject zone = fields("kind:string", "dimension:string", "parameters:object", "name:string", "cells:array");
        zone.add("from", position(false));
        zone.add("to", position(false));
        zone.add("site", position(false));
        register(registry, "create_zone", "Create a zone using its registered kind and either inclusive corners or explicit cells.",
                "drawings", false, zone, ActionTools::zone, "kind", "dimension");
        JsonObject path = fields("kind:string", "dimension:string", "parameters:object", "name:string");
        JsonObject points = new JsonObject();
        points.addProperty("type", "array");
        points.add("items", position(false));
        path.add("points", points);
        path.add("site", position(false));
        register(registry, "create_path", "Create a path from ordered points using a registered path kind.",
                "drawings", false, path, ActionTools::path, "kind", "dimension", "points");
        register(registry, "erase_zone_or_path",
                "Erase one zone or path by holding UUID. Always asks for confirmation.",
                "drawings", true, fields("id:string"), ActionTools::erase, "id");
        JsonObject build = DraftTools.fields(false);
        build.add("rotation", fields("rotation:integer").get("rotation"));
        build.add("mirror", fields("mirror:string").get("mirror"));
        ToolSpec commission = QueryRegistry.spec("commission_build",
                "Preview and commission survival building with optional settings. "
                        + "Provide exactly one of pattern (registered id) or source (full Starlark pattern). "
                        + "For points, at contains only dimension; otherwise at has XYZ and to is optional. "
                        + "rotation is 0/90/180/270. "
                        + "The native pattern path accepts mirror=none only. No instant creative placement.",
                build, "at");
        registry.register(new OperationRegistry.Spec(commission, "building", true),
                ActionTools::commission, ActionTools::commissionAsync);
        var cancel = QueryRegistry.spec("cancel_build", "Cancel a survival build order.", fields("id:string"), "id");
        registry.registerInternal(new OperationRegistry.Spec(cancel, "building", true), ActionTools::cancelBuild);
        JsonObject survey = fields("dimension:string");
        survey.add("points", points.deepCopy());
        register(registry, "request_survey", "Request a session survey corridor. Always requires manual confirmation. "
                        + "2..1025 points, total Euclidean length <=1024; half-width 16, vertical padding 32. "
                        + "Only loaded chunks may be read afterwards; keeps the newest 4 corridors per player.",
                "surveys", true, survey, Surveys::prepare, "dimension", "points");
    }

    private static void register(OperationRegistry registry, String id, String description, String category,
            boolean destructive, JsonObject fields,
            BiFunction<StateContext, JsonObject, OperationRegistry.Plan> prepare,
            String... required) {
        ToolSpec spec = QueryRegistry.spec(id, description, fields, required);
        registry.register(new OperationRegistry.Spec(spec, category, destructive), prepare);
    }

    public static JsonObject fields(String... definitions) {
        JsonObject fields = new JsonObject();
        for (String definition : definitions) {
            String[] parts = definition.split(":");
            JsonObject field = new JsonObject();
            field.addProperty("type", parts[1]);
            fields.add(parts[0], field);
        }
        return fields;
    }

    public static JsonObject position(boolean dimension) {
        JsonObject properties = fields("x:integer", "y:integer", "z:integer");
        if (dimension) {
            properties.add("dimension", fields("dimension:string").get("dimension"));
        }
        return QueryRegistry.spec("position", "Position", properties,
                dimension ? new String[]{"dimension"} : new String[]{"x", "y", "z"}).schema();
    }

    private static OperationRegistry.Plan setting(StateContext context, JsonObject args) {
        ResourceLocation scope = id(args, "scope");
        Optional<UUID> drawn = args.has("zone_or_path")
                ? Optional.of(UUID.fromString(args.get("zone_or_path").getAsString())) : Optional.empty();
        drawn.ifPresent(id -> {
            holdingLoaded(context, id);
            require(context.colony().claim(id).orElseThrow().owner().equals(scope), "wrong_setting_scope");
        });
        Schema.Setting declared = SettingChanges.schema(context.colony(), scope, drawn)
                .find(args.get("key").getAsString()).orElseThrow(() -> refused("unknown_setting"));
        ColonySettings.Value value = value(declared, args.get("value"));
        ColonySettings.Value valid = SettingChanges.validated(declared, value)
                .orElseThrow(() -> refused("invalid_setting_value"));
        JsonObject changes = args.deepCopy();
        changes.add("effective_value", ToolText.value(valid));
        return plan(context, "set_setting", changes, charter(context)
                + SettingChanges.settings(context.colony(), scope, drawn).flatMap(settings ->
                        settings.valueOf(declared.key())), () -> {
            boolean changed = SettingChanges.set(context.colony(), scope, drawn, declared.key(), valid);
            return changed(changes, changed);
        });
    }

    static ColonySettings.Value value(Schema.Setting declared, JsonElement value) {
        return switch (declared) {
            case Schema.Setting.Flag ignored -> {
                require(value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean(), "invalid_setting_value");
                yield new ColonySettings.Value.Flag(value.getAsBoolean());
            }
            case Schema.Setting.Count ignored -> new ColonySettings.Value.Count(integer(value));
            case Schema.Setting.Hours ignored -> {
                require(value.isJsonPrimitive() && value.getAsJsonPrimitive().isString(), "invalid_setting_value");
                try {
                    yield new ColonySettings.Value.Hours(WorkingHours.parse(value.getAsString()));
                } catch (IllegalArgumentException malformed) {
                    throw refused("invalid_setting_value");
                }
            }
            case Schema.Setting.Choice ignored -> {
                require(value.isJsonPrimitive() && value.getAsJsonPrimitive().isString(), "invalid_setting_value");
                ResourceLocation chosen = ResourceLocation.tryParse(value.getAsString());
                require(chosen != null, "invalid_setting_value");
                yield new ColonySettings.Value.Choice(chosen);
            }
            case Schema.Setting.Items ignored -> {
                require(value.isJsonArray() && value.getAsJsonArray().size() <= 64, "invalid_setting_value");
                List<ItemFilter> filters = new ArrayList<>();
                for (JsonElement entry : value.getAsJsonArray()) {
                    require(entry.isJsonPrimitive() && entry.getAsJsonPrimitive().isString(), "invalid_setting_value");
                    filters.add(ItemFilter.query(entry.getAsString()).orElseThrow(() -> refused("invalid_item_query")));
                }
                yield new ColonySettings.Value.Items(filters);
            }
        };
    }

    private static OperationRegistry.Plan work(StateContext context, JsonObject args) {
        Body body = resident(context, args);
        return work(context, "set_work", args, WorkLevel.of(body), body.id());
    }

    private static OperationRegistry.Plan workDefault(StateContext context, JsonObject args) {
        UUID scope = sharedLevel(args);
        // A resident's own rules are changed with set_work.
        require(scope.equals(GroupTree.COLONY)
                || ResidentGroups.read(context.colony()).groups().containsKey(scope), "invalid_arguments");
        return work(context, "set_work_default", args, new WorkLevel.Shared(context.colony(), scope), scope);
    }

    static UUID sharedLevel(JsonObject args) {
        String level = args.get("level").getAsString();
        return level.equals(LevelStatePaths.COLONY) ? GroupTree.COLONY : AccessStatePaths.uuid(level);
    }

    private static OperationRegistry.Plan work(StateContext context, String tool, JsonObject args, WorkLevel level,
            UUID scope) {
        var vocation = Vocations.of(id(args, "vocation")).orElseThrow(() -> refused("unknown_vocation"));
        require(level.takes(vocation), "unavailable_vocation");
        WorkRule own = level.own(vocation);
        WorkRule next = changedRule(own, args);
        require(!(level instanceof WorkLevel.Personal(Body body)) || next.allowed().orElse(true)
                || Participations.between(body.kind().id(), Stake.vocation(vocation.id()))
                != Participation.ALWAYS, "required_vocation");
        String state = charter(context) + own + level.allowed(vocation) + level.priority(vocation);
        return plan(context, tool, args, state, () -> {
            if (!own.equals(next)) {
                level.set(vocation, next);
            }
            return changed(args, !own.equals(next));
        });
    }

    /** The rule after the change; what is not mentioned stays. */
    static WorkRule changedRule(WorkRule own, JsonObject args) {
        boolean followAllowed = args.has("follow_allowed") && args.get("follow_allowed").getAsBoolean();
        boolean followKeenness = args.has("follow_keenness") && args.get("follow_keenness").getAsBoolean();
        require(args.has("allowed") || args.has("keenness") || followAllowed || followKeenness, "missing_work_change");
        require(!(followAllowed && args.has("allowed")) && !(followKeenness && args.has("keenness")),
                "invalid_arguments");
        Optional<Boolean> allowed = followAllowed ? Optional.empty()
                : args.has("allowed") ? Optional.of(args.get("allowed").getAsBoolean()) : own.allowed();
        Optional<Keenness> priority = followKeenness ? Optional.empty()
                : args.has("keenness") ? Optional.of(Keenness.ofNumber(integer(args.get("keenness")))
                        .orElseThrow(() -> refused("invalid_keenness"))) : own.priority();
        return new WorkRule(allowed, priority);
    }

    private static OperationRegistry.Plan rename(StateContext context, JsonObject args) {
        Body body = resident(context, args);
        String name = args.get("name").getAsString();
        require(name.length() <= 128, "name_too_long");
        String previous = body.mob().getCustomName() == null ? "" : Component.Serializer.toJson(
                body.mob().getCustomName(), context.server().registryAccess());
        JsonObject changes = args.deepCopy();
        changes.addProperty("name", name.trim());
        // Bind the preview to the charter and the name being replaced. Holdings and work
        // state can change during ordinary colony activity while the player reviews the name.
        String revisionState = context.colony().kept(Charters.OWNER) + "/" + previous;
        return plan(context, "rename_resident", changes, revisionState, () -> {
            Component wanted = name.trim().isEmpty() ? null : Component.literal(name.trim());
            boolean changed = !Objects.equals(body.mob().getCustomName(), wanted);
            if (changed) {
                ResidentChanges.rename(body, name);
            }
            return changed(changes, changed);
        });
    }

    static ColonySettings drawingSettings(ResourceLocation kind, JsonObject args) {
        var declared = Enrollments.delegation(kind).orElseThrow(() -> refused("unknown_setting"));
        ColonySettings result = ColonySettings.empty();
        if (args.has("parameters")) {
            for (var entry : args.getAsJsonObject("parameters").entrySet()) {
                var setting = declared.schema().find(entry.getKey()).orElseThrow(() -> refused("unknown_setting"));
                var valid = SettingChanges.validated(setting, value(setting, entry.getValue()))
                        .orElseThrow(() -> refused("invalid_setting_value"));
                result = result.with(entry.getKey(), valid);
            }
        }
        return result;
    }

    private static OperationRegistry.Plan zone(StateContext context, JsonObject args) {
        checkHoldingName(context, args);
        ServerLevel level = level(context, args.get("dimension").getAsString());
        ResourceLocation kind = id(args, "kind");
        var volume = ZoneDrafts.volumeOf(kind).orElseThrow(() -> refused("unknown_zone_kind"));
        Optional<WorldPos> site = drawingSite(level, args);
        if (args.has("cells")) {
            require(Enrollments.delegation(kind).filter(declared -> declared.disabledReason().isEmpty()).isPresent(),
                "invalid_arguments");
            var cells = args.getAsJsonArray("cells").asList().stream().map(ActionTools::cell)
                .collect(java.util.stream.Collectors.toSet());
            require(!cells.isEmpty() && cells.size() <= volume.maxCells(), "invalid_arguments");
            cells.forEach(cell -> loaded(level, cell));
            var settings = drawingSettings(kind, args);
            return plan(context, "create_zone", args, charter(context), () -> {
                var zone = ColonyFront.of(context.colony()).addZone(level, kind, cells, settings)
                    .orElseThrow(() -> refused("zone_conflict"));
                site.ifPresent(at -> context.colony().site(zone.id(), at));
                FacilityStateEntries.nameHolding(context, args, zone.id(),
                    site.orElseGet(() -> WorldPos.of(level, cells.iterator().next())));
                JsonObject result = args.deepCopy();
                result.addProperty("holding_id", zone.id().toString());
                return changed(result);
            });
        }
        require(args.has("from") && args.has("to"), "invalid_arguments");
        BlockPos from = pos(args.getAsJsonObject("from"));
        BlockPos to = pos(args.getAsJsonObject("to"));
        region(level, from, to, volume.maxCells());
        JsonObject preview = args.deepCopy();
        var settings = drawingSettings(kind, args);
        var affected = ZoneDrafts.affected(level, kind, from, to, settings);
        Component summary = ActionSummaries.withParameters(ActionSummaries.of(context, "create_zone", args), args);
        if (!affected.isEmpty()) {
            JsonArray facilities = new JsonArray();
            affected.forEach(source -> {
                JsonObject facility = new JsonObject();
                facility.addProperty("id", source.id().toString());
                facility.addProperty("anchor", source.anchor().toString());
                facility.addProperty("block", net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(
                    level.getBlockState(source.anchor().block(level)).getBlock()).toString());
                facilities.add(facility);
            });
            preview.add("affected_facilities", facilities);
            summary = summary.copy().append("\n").append(ZoneDrafts.describeAffected(level, affected));
        }
        return new OperationRegistry.Plan(summary, preview, charter(context), () -> completed(createZone(
            context, args, level, kind, from, to, settings, site)));
    }

    private static ToolReply createZone(StateContext context, JsonObject args, ServerLevel level, ResourceLocation kind,
            BlockPos from, BlockPos to, ColonySettings settings, Optional<WorldPos> site) {
        var zone = ZoneDrafts.zone(level, context.colony(), kind, from, to, settings)
            .orElseThrow(() -> refused("zone_conflict"));
        site.ifPresent(at -> context.colony().site(zone.id(), at));
        FacilityStateEntries.nameHolding(context, args, zone.id(), site.orElseGet(() -> WorldPos.of(level, from)));
        JsonObject result = args.deepCopy();
        result.addProperty("holding_id", zone.id().toString());
        return changed(result);
    }

    private static OperationRegistry.Plan path(StateContext context, JsonObject args) {
        checkHoldingName(context, args);
        ServerLevel level = level(context, args.get("dimension").getAsString());
        ResourceLocation kind = id(args, "kind");
        var shape = Enrollments.delegation(kind).map(declared -> declared.shape())
                .filter(Shape.Path.class::isInstance).map(Shape.Path.class::cast)
                .orElseThrow(() -> refused("unknown_path_kind"));
        var array = args.getAsJsonArray("points");
        require(array.size() >= 2 && array.size() <= shape.maxPoints(), "invalid_path_size");
        List<BlockPos> points = array.asList().stream().map(value -> pos(value.getAsJsonObject())).toList();
        points.forEach(point -> loaded(level, point));
        Optional<WorldPos> site = drawingSite(level, args);
        var settings = drawingSettings(kind, args);
        return plan(context, "create_path", args, charter(context), () -> {
            var path = ZoneDrafts.path(level, context.colony(), kind, points, settings)
                    .orElseThrow(() -> refused("path_conflict"));
            site.ifPresent(at -> context.colony().site(path.id(), at));
            FacilityStateEntries.nameHolding(context, args, path.id(),
                site.orElseGet(() -> WorldPos.of(level, points.getFirst())));
            JsonObject result = args.deepCopy();
            result.addProperty("holding_id", path.id().toString());
            return changed(result);
        });
    }

    private static Optional<WorldPos> drawingSite(ServerLevel level, JsonObject args) {
        if (!args.has("site")) {
            return Optional.empty();
        }
        BlockPos cell = pos(args.getAsJsonObject("site"));
        loaded(level, cell);
        return Optional.of(WorldPos.of(level, cell));
    }

    private static void checkHoldingName(StateContext context, JsonObject args) {
        if (args.has("name")) {
            require(FacilityTools.find(context, args.get("name").getAsString()).isEmpty(), "state_already_exists");
        }
    }

    private static OperationRegistry.Plan erase(StateContext context, JsonObject args) {
        UUID id = UUID.fromString(args.get("id").getAsString());
        holdingLoaded(context, id);
        var held = context.colony().claim(id).orElseThrow(() -> refused("unknown_holding"));
        require(held.what() instanceof Claimed.Area || held.what() instanceof Claimed.Line, "not_zone_or_path");
        return plan(context, "erase_zone_or_path", args, charter(context) + held
                + ColonyFront.of(context.colony()).drawn(id).map(ColonySettings::save), () -> {
            require(ColonyFront.of(context.colony()).erase(id), "unknown_holding");
            return changed(args);
        });
    }

    private static OperationRegistry.Plan cancelBuild(StateContext context, JsonObject args) {
        UUID id = UUID.fromString(args.get("id").getAsString());
        var source = Commissioning.source().orElseThrow(() -> refused("building_unavailable"));
        var order = source.orders(context.colony()).stream()
                .filter(found -> found.id().equals(id) && !found.cancelling())
                .findFirst().orElseThrow(() -> refused("unknown_build"));
        return new OperationRegistry.Plan(Component.translatable("folkways.assistant.preview.cancel_build", order.name()),
                args, order.id() + ":" + order.name(), () -> completed(source.cancel(context.colony(), id)
                        ? changed(args) : ToolReply.error("unknown_build")));
    }

    private static CompletableFuture<OperationRegistry.Plan> commissionAsync(StateContext context, JsonObject args,
            Supplier<StateContext> current) {
        return DraftTools.targetAsync(context, args, false).thenCompose(target -> {
            if (!current.get().colony().id().equals(context.colony().id())) {
                throw new OperationRegistry.Refused("stale");
            }
            return target.source().draw(target.level(), context.colony(), target.request()).thenApply(drawing -> {
                var refreshedContext = current.get();
                if (!refreshedContext.colony().id().equals(context.colony().id())) {
                    throw new OperationRegistry.Refused("stale");
                }
                if (drawing instanceof Commissioning.Drawing.Refused refused) {
                    throw new OperationRegistry.Refused("commission_refused", refused.code(), refused.refusal());
                }
                var ready = (Commissioning.Drawing.Ready) drawing;
                var refreshed = args.has("source") ? commission(refreshedContext, args, target)
                        : commission(refreshedContext, args);
                return new OperationRegistry.Plan(
                        refreshed.summary().copy().append("\n").append(ActionSummaries.drawing(ready)),
                        refreshed.changes(), refreshed.state() + ready.fingerprint(), refreshed.apply(),
                        target.level() == context.player().serverLevel() ? ready.ghosts() : List.of(),
                        refreshed.raise());
            });
        }).exceptionally(failure -> {
            if (failure.getCause() instanceof Commissioning.PatternFailure invalid) {
                throw new OperationRegistry.Refused("commission_refused", invalid.code(), invalid.refusal());
            }
            throw new CompletionException(failure);
        });
    }

    private static OperationRegistry.Plan commission(StateContext context, JsonObject args) {
        return commission(context, args, DraftTools.target(context, args, false));
    }

    private static OperationRegistry.Plan commission(StateContext context, JsonObject args, DraftTools.Target target) {
        var level = target.level();
        var source = target.source();
        var request = target.request();
        Component summary = ActionSummaries.of(context, "commission_build", args);
        StringBuilder world = new StringBuilder();
        if (request.points().isEmpty()) {
            for (BlockPos cell : BlockPos.betweenClosed(request.from(), request.to())) {
                var chunk = level.getChunkSource().getChunkNow(cell.getX() >> 4, cell.getZ() >> 4);
                require(chunk != null, "unloaded");
                world.append(cell).append(chunk.getBlockState(cell));
            }
        }
        JsonObject changes = args.deepCopy();
        changes.remove("source");
        return new OperationRegistry.Plan(summary, changes, charter(context) + source.fingerprint(request) + world,
                () -> source.commission(context.player(), level, context.colony(), request)
                        .thenApply(result -> filed(changes, result, false)),
                List.of(),
                () -> source.raise(context.player(), level, context.colony(), request)
                        .thenApply(result -> filed(changes, result, context.player().isCreative())));
    }

    private static ToolReply filed(JsonObject changes, Commissioning.Result result, boolean raised) {
        JsonObject data = changes.deepCopy();
        data.addProperty("changed", result.filed());
        if (raised) {
            data.addProperty("raised", result.filed());
        }
        if (!result.filed()) {
            data.addProperty("error", "commission_refused");
            data.addProperty("code", result.code().orElse("commission_refused"));
        }
        JsonObject text = new JsonObject();
        text.addProperty("$text", 0);
        data.add("message", text);
        return new ToolReply(data, List.of(result.message()));
    }

    private static Body resident(StateContext context, JsonObject args) {
        UUID id = UUID.fromString(args.get("resident_id").getAsString());
        require(context.colony().residents().stream().anyMatch(resident -> resident.id().equals(id)),
                "not_colony_resident");
        return Residents.of(context.colony(), context.server(), id).orElseThrow(() -> refused("unloaded"));
    }

    private static void holdingLoaded(StateContext context, UUID id) {
        var holding = context.colony().claim(id).orElseThrow(() -> refused("unknown_holding"));
        for (WorldPos cell : holding.what().cells()) {
            var resolved = WorldSpaces.resolve(context.server(), cell)
                    .orElseThrow(() -> refused("unloaded"));
            loaded(resolved.level(), resolved.cell());
        }
    }

    private static String charter(StateContext context) {
        return context.colony().kept(Charters.OWNER).toString();
    }

    private static OperationRegistry.Plan plan(StateContext context, String tool, JsonObject args, String state,
            Supplier<ToolReply> apply) {
        return new OperationRegistry.Plan(ActionSummaries.withParameters(ActionSummaries.of(context, tool, args), args),
                args.deepCopy(), state,
                () -> completed(apply.get()));
    }

    private static ToolReply changed(JsonObject details) {
        return changed(details, true);
    }

    private static ToolReply changed(JsonObject details, boolean changed) {
        JsonObject data = details.deepCopy();
        data.addProperty("changed", changed);
        return new ToolReply(data, List.of());
    }

    private static JsonObject error(String code) {
        JsonObject result = new JsonObject();
        result.addProperty("error", code);
        return result;
    }

    private static CompletableFuture<ToolReply> completed(ToolReply reply) {
        return CompletableFuture.completedFuture(reply);
    }

    private static ResourceLocation id(JsonObject args, String key) {
        return ResourceLocation.parse(args.get(key).getAsString());
    }

    private static ServerLevel level(StateContext context, String id) {
        ServerLevel level = context.server().getLevel(ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.parse(id)));
        require(level != null, "unloaded");
        return level;
    }

    public static int integer(JsonElement value) {
        try {
            require(value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber(), "invalid_integer");
            return value.getAsBigDecimal().intValueExact();
        } catch (ArithmeticException failure) {
            throw refused("invalid_integer");
        }
    }

    public static BlockPos cell(JsonElement value) {
        if (value.isJsonArray() && value.getAsJsonArray().size() == 3) {
            var coordinates = value.getAsJsonArray();
            return new BlockPos(coordinates.get(0).getAsInt(), coordinates.get(1).getAsInt(),
                coordinates.get(2).getAsInt());
        }
        return pos(value.getAsJsonObject());
    }

    public static BlockPos pos(JsonObject at) {
        require(at != null && at.has("x") && at.has("y") && at.has("z"), "invalid_arguments");
        return new BlockPos(integer(at.get("x")), integer(at.get("y")), integer(at.get("z")));
    }

    static void loaded(ServerLevel level, BlockPos pos) {
        require(level.isInWorldBounds(pos), "outside_world");
        require(level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null, "unloaded");
    }

    static void region(ServerLevel level, BlockPos from, BlockPos to, int max) {
        long x = Math.abs((long) from.getX() - to.getX()) + 1;
        long y = Math.abs((long) from.getY() - to.getY()) + 1;
        long z = Math.abs((long) from.getZ() - to.getZ()) + 1;
        require(x <= max && y <= max && z <= max && x * y <= max && x * y * z <= max, "region_too_large");
        for (BlockPos cell : BlockPos.betweenClosed(from, to)) {
            loaded(level, cell);
        }
    }

    private static void require(boolean condition, String code) {
        if (!condition) {
            throw refused(code);
        }
    }

    private static OperationRegistry.Refused refused(String code) {
        return new OperationRegistry.Refused(code);
    }
}
