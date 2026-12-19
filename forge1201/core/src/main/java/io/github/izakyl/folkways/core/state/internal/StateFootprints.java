package io.github.izakyl.folkways.core.state.internal;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import io.github.izakyl.folkways.core.facility.api.DefinitionCodec;
import io.github.izakyl.folkways.core.facility.api.FacilityExtent;
import io.github.izakyl.folkways.core.front.api.operation.Commissioning;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

final class StateFootprints {

    private StateFootprints() {
    }

    static Scope.Affected requested(StateContext context, List<String> keys, JsonElement value) {
        JsonObject args = value.getAsJsonObject();
        if (args.has("cells")) {
            return Scope.Affected.local(FacilityExtent.blocks(args.getAsJsonArray("cells").asList().stream()
                .map(cell -> {
                    JsonObject address = new JsonObject();
                    address.add("at", cell);
                    if (args.has("dimension")) {
                        address.add("dimension", args.get("dimension"));
                    }
                    return NodeStatePaths.at(context, address);
                }).toList()));
        }
        Realm realm = Realm.of(ResourceKey.create(Registries.DIMENSION,
                new ResourceLocation(args.get("dimension").getAsString())));
        if (args.has("points")) {
            return Scope.Affected.local(line(realm, args.getAsJsonArray("points").asList().stream()
                    .map(point -> ActionTools.pos(point.getAsJsonObject())).toList()));
        }
        BlockPos first = ActionTools.pos(args.getAsJsonObject(args.has("from") ? "from" : "at"));
        BlockPos last = args.has("to") ? ActionTools.pos(args.getAsJsonObject("to")) : first;
        return Scope.Affected.local(box(realm, first, last));
    }

    static Scope.Affected build(StateContext context, List<String> keys, JsonElement value) {
        if (!value.isJsonNull()) {
            return requested(context, keys, value);
        }
        return Commissioning.source().stream().flatMap(source -> source.orders(context.colony()).stream())
                .filter(order -> order.id().toString().equals(keys.get(0))).findFirst()
                .map(order -> Scope.Affected.local(order.path() ? line(order.anchor().realm(), order.marks())
                        : order.marks().isEmpty() ? FacilityExtent.blocks(List.of(order.anchor()))
                        : box(order.anchor().realm(), order.marks().get(0), order.marks().get(order.marks().size() - 1))))
                .orElse(Scope.Affected.GLOBAL);
    }

    static Scope.Affected facilityCreation(StateContext context, List<String> keys, JsonElement value) {
        if (value.isJsonNull()) {
            return facility(context, keys, value);
        }
        Scope.Affected affected = requested(context, keys, value);
        JsonObject args = value.getAsJsonObject();
        if (!args.has("site")) {
            return affected;
        }
        JsonObject address = new JsonObject();
        address.add("at", args.get("site"));
        address.add("dimension", args.get("dimension"));
        Set<FacilityExtent.Element> elements = new LinkedHashSet<>(affected.extent().elements());
        elements.add(new FacilityExtent.Block(NodeStatePaths.at(context, address)));
        return Scope.Affected.local(new FacilityExtent(elements));
    }

    static Scope.Affected facility(StateContext context, List<String> keys, JsonElement value) {
        return FacilityTools.find(context, keys.get(0)).map(operating -> {
            var claimed = context.colony().claim(operating.id());
            if (claimed.isPresent() && !claimed.get().what().cells().isEmpty()) {
                return Scope.Affected.local(FacilityExtent.blocks(claimed.get().what().cells()));
            }
            FacilityExtent extent = operating.loaded(context.server()).map(operating.facility()::extent)
                    .orElse(FacilityExtent.EMPTY);
            if (extent.elements().isEmpty()) {
                return Scope.Affected.GLOBAL;
            }
            return Scope.Affected.local(extent);
        }).orElse(Scope.Affected.GLOBAL);
    }

    static Scope.Affected definition(StateContext context, List<String> keys, JsonElement value) {
        Scope.Affected before = facility(context, keys, value);
        if (value.isJsonNull()) {
            return before;
        }
        var definition = value.getAsJsonObject();
        if (!definition.has("extent")) {
            return before;
        }
        Map<String, Object> data = new Gson().fromJson(definition.get("extent"),
                new TypeToken<Map<String, Object>>() { }.getType());
        var after = DefinitionCodec.extent(data);
        Set<FacilityExtent.Element> elements = new LinkedHashSet<>(before.extent().elements());
        elements.addAll(after.elements());
        var affected = Scope.Affected.local(new FacilityExtent(elements));
        if (FacilityTools.find(context, keys.get(0)).isEmpty()) {
            return affected.asCreation();
        }
        return before.global() ? before : affected;
    }

    private static FacilityExtent box(Realm realm, BlockPos first, BlockPos last) {
        return new FacilityExtent(realm, io.github.izakyl.folkways.core.world.api.ForgeBounds.min(first, last), io.github.izakyl.folkways.core.world.api.ForgeBounds.max(first, last));
    }

    private static FacilityExtent line(Realm realm, List<BlockPos> points) {
        Set<FacilityExtent.Element> elements = new LinkedHashSet<>();
        for (int index = 1; index < points.size(); index++) {
            elements.addAll(box(realm, points.get(index - 1), points.get(index)).elements());
        }
        if (points.size() == 1) {
            elements.add(new FacilityExtent.Block(new WorldPos(realm, points.get(0))));
        }
        return new FacilityExtent(elements);
    }
}
