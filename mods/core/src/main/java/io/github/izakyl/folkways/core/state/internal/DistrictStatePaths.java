package io.github.izakyl.folkways.core.state.internal;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.build.DistrictGrowth;
import io.github.izakyl.folkways.core.build.BuildPresence;
import io.github.izakyl.folkways.core.build.district.District;
import io.github.izakyl.folkways.core.build.district.DistrictKind;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.build.district.DistrictStats;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.state.api.Actor;
import io.github.izakyl.folkways.core.state.api.OperationRegistry;
import io.github.izakyl.folkways.core.state.api.QueryRegistry;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.state.api.ToolReply;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

final class DistrictStatePaths {

    private static final Gson JSON = new Gson();

    private DistrictStatePaths() {
    }

    static void register(StateRegistry registry) {
        var paint = QueryRegistry.spec("paint_district", "Paint or erase district cells (x,z pairs separated by ;).",
            ActionTools.fields("id:string", "kind:string", "dimension:string", "cells:string", "knobs:string",
                "erase:boolean", "confirm:boolean", "width:integer", "preview:boolean", "realize:string", "autoDamageControl:boolean",
                "overlap:string"),
            "id", "kind", "dimension", "cells");
        registry.operations().register(new OperationRegistry.Spec(paint, "building", false), DistrictStatePaths::paint);
        var action = QueryRegistry.spec("district_action", "Control district realization.",
            ActionTools.fields("id:string", "do:string"), "id", "do");
        registry.operations().register(new OperationRegistry.Spec(action, "building", false), DistrictStatePaths::action);
        registry.registerRead("districts/*", keys -> UUID.fromString(keys.getFirst()));
        registry.registerCreation("districts/*/paint/*", keys -> UUID.fromString(keys.getFirst()), (keys, value) -> {
            JsonObject arguments = StateTools.object(value).deepCopy();
            arguments.addProperty("id", keys.getFirst());
            return new StateRegistry.Operation("paint_district", arguments);
        }, null, StateRegistry.Footprint.GLOBAL);
        registry.captureWith(DistrictStatePaths::capture);
    }

    private static OperationRegistry.Plan action(StateContext context, JsonObject args) {
        if (context.scope() != Scope.COLONY) {
            throw new OperationRegistry.Refused("out_of_scope");
        }
        UUID id = UUID.fromString(args.get("id").getAsString());
        var district = Districts.all(context.colony()).stream().filter(record -> record.id().equals(id))
            .findFirst().orElseThrow(() -> new OperationRegistry.Refused("unknown_district"));
        String action = args.get("do").getAsString();
        if (!List.of("pause", "resume", "retry", "delete").contains(action)) {
            throw new OperationRegistry.Refused("invalid_arguments");
        }
        return new OperationRegistry.Plan(Component.translatable("folkways.district.paint", id.toString()), args,
            context.colony().keptRevision(Charters.OWNER) + "/" + Districts.revision(context.colony()), () -> {
                switch (action) {
                    case "pause" -> BuildPresence.pauseDistrict(context.colony(), id, true);
                    case "resume" -> BuildPresence.pauseDistrict(context.colony(), id, false);
                    case "delete" -> Districts.delete(context.colony(), id);
                    case "retry" -> {
                        var level = context.server().getLevel(ResourceKey.create(Registries.DIMENSION,
                            district.dimension()));
                        if (level != null) {
                            DistrictGrowth.generate(level, context.colony(), district, district.print(), district.maintenance(),
                                reason -> report(context, reason));
                        }
                    }
                }
                JsonObject reply = new JsonObject();
                reply.addProperty("applied", true);
                return CompletableFuture.completedFuture(new ToolReply(reply, List.of()));
            });
    }

    private static OperationRegistry.Plan paint(StateContext context, JsonObject args) {
        if (context.scope() != Scope.COLONY) {
            throw new OperationRegistry.Refused("out_of_scope");
        }
        UUID id = UUID.fromString(args.get("id").getAsString());
        var kind = DistrictKinds.find(ResourceLocation.parse(args.get("kind").getAsString()))
            .orElseThrow(() -> new OperationRegistry.Refused("unknown_district_kind"));
        var level = context.server().getLevel(ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.parse(args.get("dimension").getAsString())));
        if (level == null) {
            throw new OperationRegistry.Refused("invalid_arguments");
        }
        String[] written = args.get("cells").getAsString().split(";");
        boolean surfacePaint = written[0].split(",").length == 4;
        Set<SurfaceCell> surfaces = surfacePaint
            ? Arrays.stream(written).map(text -> {
                String[] parts = text.split(",");
                if (parts.length != 4) {
                    throw new OperationRegistry.Refused("invalid_arguments");
                }
                return new SurfaceCell(
                    new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                        Integer.parseInt(parts[2])), Direction.from3DDataValue(Integer.parseInt(parts[3])));
            }).collect(java.util.stream.Collectors.toSet()) : Set.of();
        List<Cell> points = Arrays.stream(written).map(text -> {
            String[] pair = text.split(",");
            if (pair.length != 2 && pair.length != 4) {
                throw new OperationRegistry.Refused("invalid_arguments");
            }
            return new Cell(Integer.parseInt(pair[0]), Integer.parseInt(pair[surfacePaint ? 2 : 1]));
        }).toList();
        if (args.has("width") && kind.layer() != DistrictKind.Layer.RIGHT_OF_WAY) {
            throw new OperationRegistry.Refused("invalid_arguments");
        }
        Set<Cell> brush = args.has("width") ? Districts.polyline(points, args.get("width").getAsInt())
            : Set.copyOf(points);
        var knobs = new net.minecraft.nbt.CompoundTag();
        if (args.has("knobs")) {
            try {
                knobs = TagParser.parseTag(args.get("knobs").getAsString());
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException invalid) {
                throw new OperationRegistry.Refused("invalid_arguments");
            }
        }
        var settings = knobs;
        boolean erase = args.has("erase") && args.get("erase").getAsBoolean();
        boolean confirm = args.has("confirm") && args.get("confirm").getAsBoolean();
        boolean preview = args.has("preview") && args.get("preview").getAsBoolean();
        String realize = args.has("realize") ? args.get("realize").getAsString()
            : context.actor() instanceof Actor.Player actor && actor.player().isCreative()
                    ? "print" : "";
        if (!List.of("", "build", "print").contains(realize)) {
            throw new OperationRegistry.Refused("invalid_arguments");
        }
        // A player has what is painted finished at once only in creative, as Build now is.
        if (realize.equals("print") && context.actor() instanceof Actor.Player actor && !actor.player().isCreative()) {
            throw new OperationRegistry.Refused("creative_only");
        }
        Districts.Overlap overlap;
        try {
            overlap = Districts.Overlap.parse(args.has("overlap") ? args.get("overlap").getAsString() : "");
        } catch (IllegalArgumentException unknown) {
            throw new OperationRegistry.Refused("invalid_arguments");
        }
        boolean maintenance = !args.has("autoDamageControl") || args.get("autoDamageControl").getAsBoolean();
        return new OperationRegistry.Plan(Component.translatable("folkways.district.paint", id.toString()), args,
            context.colony().keptRevision(Charters.OWNER) + "/" + Districts.revision(context.colony()), () -> {
                var result = surfacePaint ? Districts.paintSurfaces(level, context.colony(), id, kind, settings,
                    id.getMostSignificantBits(), surfaces, erase, confirm,
                    preview, realize, maintenance, overlap, reason -> report(context, reason))
                    : Districts.paint(level, context.colony(), id, kind, settings,
                    id.getMostSignificantBits(), brush, erase, confirm,
                    preview, realize, maintenance, overlap, reason -> report(context, reason));
                JsonObject reply = new JsonObject();
                reply.addProperty("applied", result.applied());
                reply.addProperty("preview", preview);
                reply.addProperty("reason", result.reason());
                reply.add("conflicts", JSON.toJsonTree(result.conflicts()));
                JsonArray districts = new JsonArray();
                result.districts().forEach(district -> districts.add(summary(context, district)));
                reply.add("districts", districts);
                return CompletableFuture.completedFuture(new ToolReply(reply, List.of()));
            });
    }

    private static void report(StateContext context, String reason) {
        if (context.actor() instanceof Actor.Player actor) {
            actor.player().sendSystemMessage(Component.translatable("folkways.district.generation_failed",
                Component.translatable("folkways.district.reason." + reason)));
        }
    }

    private static void capture(StateContext context, Map<String, JsonElement> values, Map<String, String> aliases) {
        for (var district : Districts.all(context.colony())) {
            values.put("districts/" + district.id(), summary(context, district));
        }
    }

    private static JsonObject summary(StateContext context, District district) {
        JsonObject summary = new JsonObject();
        summary.addProperty("id", district.id().toString());
        summary.addProperty("kind", district.kind().toString());
        summary.addProperty("dimension", district.dimension().toString());
        summary.addProperty("cells", district.cells().size());
        summary.add("surfaces", JSON.toJsonTree(District.packSurfaces(district.cells())));
        summary.add("excluded", JSON.toJsonTree(District.packSurfaces(district.atlas().excluded())));
        summary.addProperty("plan_version", district.planVersion());
        JsonArray lots = new JsonArray();
        var level = context.server().getLevel(ResourceKey.create(Registries.DIMENSION, district.dimension()));
        var status = DistrictStats.status(context.colony(), district, level);
        summary.addProperty("realize", status.realize());
        for (int index = 0; index < district.plan().lots().size(); index++) {
            var lot = district.plan().lots().get(index);
            JsonObject view = new JsonObject();
            String state = status.lots().get(index);
            view.addProperty("state", state);
            view.addProperty("role", lot.role());
            view.addProperty("facing", lot.facing().getName());
            view.addProperty("normal", lot.normal().getName());
            view.add("anchors", JSON.toJsonTree(District.packSurfaces(lot.anchors())));
            view.add("rect", JSON.toJsonTree(lot.rect()));
            lots.add(view);
        }
        summary.add("lots", lots);
        summary.add("progress", status.progress());
        summary.add("maintenance", status.maintenance());
        summary.add("streets", JSON.toJsonTree(district.plan().streets().stream().sorted().toList()));
        summary.add("connections", JSON.toJsonTree(district.plan().connections().stream().sorted().toList()));
        summary.add("crossings", JSON.toJsonTree(district.plan().crossings()));
        return summary;
    }
}
