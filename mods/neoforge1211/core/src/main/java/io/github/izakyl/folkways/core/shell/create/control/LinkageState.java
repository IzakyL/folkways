package io.github.izakyl.folkways.core.shell.create.control;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.facility.api.linkage.Linkage;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;

final class LinkageState {
    private LinkageState() {
    }

    static void install() {
        var registry = StateRegistry.STATES;
        registry.registerRead("typewriters/*/linkage", keys -> { });
        registry.captureWith((context, values, aliases) -> {
            for (var level : context.server().getAllLevels()) {
                for (var hub : HubPosts.loaded(level)) {
                    if (!hub.isRemoved() && level.isLoaded(hub.getBlockPos())) {
                        JsonObject result = new JsonObject();
                        result.add("at", position(WorldPos.of(level, hub.getBlockPos())));
                        var linkage = Linkage.analyze(level, hub.points());
                        var mappings = new JsonArray();
                        for (var mapping : linkage.accepted()) {
                            var entry = new JsonObject();
                            entry.add("terminals", positions(mapping.terminals()));
                            entry.add("effector", position(mapping.effector()));
                            entry.addProperty("effect", mapping.effect().name());
                            var table = new JsonArray();
                            for (double value : mapping.table()) {
                                table.add(value);
                            }
                            entry.add("table", table);
                            mappings.add(entry);
                        }
                        var rejected = new JsonArray();
                        for (var rejection : linkage.rejected()) {
                            var entry = new JsonObject();
                            entry.add("terminals", positions(rejection.terminals()));
                            entry.add("position", position(rejection.position()));
                            entry.addProperty("reason", rejection.reason().name());
                            rejected.add(entry);
                        }
                        result.add("mappings", mappings);
                        result.add("rejections", rejected);
                        values.put("typewriters/" + hub.id() + "/linkage", result);
                    }
                }
            }
        });
    }

    private static JsonArray positions(List<WorldPos> positions) {
        var array = new JsonArray();
        positions.forEach(at -> array.add(position(at)));
        return array;
    }

    private static JsonObject position(WorldPos at) {
        var result = new JsonObject();
        switch (at.realm()) {
            case Realm.Dimension dimension -> result.addProperty("dimension", dimension.id().location().toString());
            case Realm.Frame frame -> result.addProperty("frame", frame.structure().toString());
        }
        result.addProperty("x", at.cell().getX());
        result.addProperty("y", at.cell().getY());
        result.addProperty("z", at.cell().getZ());
        return result;
    }
}
