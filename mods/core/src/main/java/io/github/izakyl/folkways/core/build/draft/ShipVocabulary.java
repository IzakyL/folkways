package io.github.izakyl.folkways.core.build.draft;

import io.github.izakyl.folkways.core.build.ship.RoomPort;
import io.github.izakyl.folkways.core.build.ship.ShipAssemblies;
import io.github.izakyl.folkways.core.build.ship.ShipAssembly;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Rotation;
import net.starlark.java.annot.Param;
import net.starlark.java.annot.StarlarkBuiltin;
import net.starlark.java.annot.StarlarkMethod;
import net.starlark.java.eval.Dict;
import net.starlark.java.eval.EvalException;
import net.starlark.java.eval.Sequence;
import net.starlark.java.eval.Starlark;
import net.starlark.java.eval.StarlarkInt;
import net.starlark.java.eval.StarlarkThread;
import net.starlark.java.eval.StarlarkValue;

@StarlarkBuiltin(name = "ship", doc = "Ships composed of rooms on named ports.")
public final class ShipVocabulary implements StarlarkValue {

    @StarlarkMethod(name = "room", doc = "A room with stable identity, optionally anchored in assembly space.",
        parameters = {@Param(name = "pattern"), @Param(name = "id", named = true, positional = false),
            @Param(name = "at", named = true, positional = false, defaultValue = "None"),
            @Param(name = "turn", named = true, positional = false, defaultValue = "0"),
            @Param(name = "knobs", named = true, positional = false, defaultValue = "{}")})
    public StarlarkValue room(String pattern, String id, Object at, StarlarkInt turn, Dict<?, ?> knobs)
            throws EvalException {
        if (at != Starlark.NONE && !(at instanceof Point)) {
            throw Starlark.errorf("room at must be a point");
        }
        try {
            var key = ResourceLocation.parse(pattern);
            var model = Patterns.find(key).orElseThrow(() -> Starlark.errorf("unknown room %s", key));
            var settings = Composed.settings(model.knobs(), knobs);
            var room = new ShipAssembly.Room(UUID.fromString(id), key, settings.save(),
                at instanceof Point point ? point.pos() : BlockPos.ZERO,
                Rotation.values()[Math.floorMod(turn.toInt("turn"), 4)]);
            return new ShipShape.Room(room, at instanceof Point);
        } catch (IllegalArgumentException error) {
            throw Starlark.errorf("%s", error.getMessage());
        }
    }

    @StarlarkMethod(name = "attach", doc = "Join room ports, or place a second instance beside the first by named ports.",
        parameters = {@Param(name = "first"), @Param(name = "from"), @Param(name = "second"), @Param(name = "to")},
        useStarlarkThread = true)
    public StarlarkValue attach(Object first, String from, Object second, String to, StarlarkThread thread)
            throws EvalException {
        if (first instanceof Composed a && second instanceof Composed b) {
            return a.attach(from, b, to, thread.getCallerLocation());
        }
        if (!(first instanceof ShipShape.Room a) || !(second instanceof ShipShape.Room b)) {
            throw Starlark.errorf("attach takes a room and port name at each end");
        }
        return new ShipShape.Link(new ShipAssembly.Join(new ShipAssembly.End(a.value().id(), from),
            new ShipAssembly.End(b.value().id(), to)));
    }

    record Result(Composed shape, ShipAssembly assembly) {}

    static Composed route(StarlarkThread thread, Sequence<?> inputs) throws EvalException {
        Derivation.of(thread);
        var rooms = new ArrayList<ShipShape.Room>();
        var joins = new ArrayList<ShipAssembly.Join>();
        for (Object input : inputs) {
            if (input instanceof ShipShape.Room room) {
                rooms.add(room);
            } else if (input instanceof ShipShape.Link link) {
                joins.add(link.value());
            } else {
                throw Starlark.errorf("ship routes only accept room and attach");
            }
        }
        try {
            var ships = new ShipAssemblies();
            var layout = arrange(ships, rooms, joins);
            var assembly = ships.route(layout);
            var compiled = ships.compileStored(assembly, "ship", 0);
            var part = new DesignPreview.Part(DesignPreview.blueprint(compiled.blueprint()), compiled.corner());
            var shape = new Composed(part, thread.getCallerLocation(), "ship");
            thread.setThreadLocal(Result.class, new Result(shape, assembly));
            return shape;
        } catch (IllegalArgumentException invalid) {
            throw Starlark.errorf("%s", invalid.getMessage());
        }
    }

    /** Propagate each anchored origin through the joins; there is no arbitrary choice of a first room. */
    static ShipAssembly arrange(ShipAssemblies ships, List<ShipShape.Room> rooms, List<ShipAssembly.Join> joins) {
        Map<UUID, ShipAssembly.Room> models = new LinkedHashMap<>();
        Map<UUID, BlockPos> origins = new LinkedHashMap<>();
        Map<UUID, List<ShipAssembly.Join>> edges = new HashMap<>();
        for (ShipShape.Room shape : rooms) {
            var room = shape.value();
            if (models.put(room.id(), room) != null) {
                throw new IllegalArgumentException("Duplicate room " + room.id());
            }
            if (shape.anchored()) {
                origins.put(room.id(), room.origin());
            }
        }
        for (var link : joins) {
            edges.computeIfAbsent(link.first().room(), key -> new ArrayList<>()).add(link);
            edges.computeIfAbsent(link.second().room(), key -> new ArrayList<>())
                .add(new ShipAssembly.Join(link.second(), link.first()));
        }
        var pending = new java.util.ArrayDeque<>(origins.keySet());
        Map<UUID, ShipAssemblies.Geometry> geometry = new HashMap<>();
        while (!pending.isEmpty()) {
            UUID id = pending.remove();
            for (var edge : edges.getOrDefault(id, List.of())) {
                var a = offset(ships, geometry, models, edge.first());
                var b = offset(ships, geometry, models, edge.second());
                UUID other = edge.second().room();
                BlockPos expected = origins.get(id).offset(a).subtract(b);
                var known = origins.putIfAbsent(other, expected);
                if (known == null) {
                    pending.add(other);
                } else if (!expected.equals(known)) {
                    throw new IllegalArgumentException("Conflicting attachment at " + edge.second());
                }
            }
        }
        if (models.isEmpty() || models.size() != origins.size()) {
            throw new IllegalArgumentException("Set at = point(...) on one room of each connected group");
        }
        return new ShipAssembly(models.values().stream().map(room -> new ShipAssembly.Room(room.id(),
            room.pattern(), room.knobs(), origins.get(room.id()), room.rotation())).toList(), joins);
    }

    private static BlockPos offset(ShipAssemblies ships, Map<UUID, ShipAssemblies.Geometry> geometry,
            Map<UUID, ShipAssembly.Room> models, ShipAssembly.End end) {
        var room = models.get(end.room());
        if (room == null) {
            throw new IllegalArgumentException("Missing room " + end.room());
        }
        RoomPort port = geometry.computeIfAbsent(room.id(), key -> ships.geometry(room)).ports().get(end.port());
        if (port == null) {
            throw new IllegalArgumentException("Missing port " + end);
        }
        return port.at().subtract(room.origin());
    }
}
