package io.github.izakyl.folkways.core.build.ship;

import io.github.izakyl.folkways.core.FolkwaysConfig;
import io.github.izakyl.folkways.core.build.Blueprint;
import io.github.izakyl.folkways.core.build.BlueprintBlock;
import io.github.izakyl.folkways.core.build.BlueprintVolume;
import io.github.izakyl.folkways.core.build.Marks;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Commission;
import io.github.izakyl.folkways.core.build.draft.Draft;
import io.github.izakyl.folkways.core.build.draft.Drawn;
import io.github.izakyl.folkways.core.build.draft.DraftTemplate;
import io.github.izakyl.folkways.core.build.draft.Extent;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.work.api.BlockData;
import io.github.izakyl.folkways.core.work.api.StructureCompat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** World-free room drawing, snapping, validation and compilation for the ship editor. */
public final class ShipAssemblies {

    private final Function<ResourceLocation, Pattern> patterns;

    public ShipAssemblies() {
        this(id -> Patterns.find(id).orElseThrow(() -> new IllegalArgumentException("Missing room pattern " + id)));
    }

    public ShipAssemblies(Function<ResourceLocation, Pattern> patterns) {
        this.patterns = patterns;
    }

    public record Geometry(ShipAssembly.Room room, BoundingBox bounds, Map<String, RoomPort> ports,
            Map<BlockPos, Draft.Cell> cells) {
    }

    public record NetworkHint(ShipAssembly.End end, String reason) {
    }

    /** Two rooms whose bounds meet beyond a shared wall, and the cells they both claim. */
    public record Clash(UUID first, UUID second, BoundingBox where) {
    }

    public record Check(List<String> problems, List<ShipAssembly.End> free, List<NetworkHint> hints,
            List<Clash> clashes, List<NegotiatedRouter.Failure> routing) {
        public Check(List<String> problems, List<ShipAssembly.End> free, List<NetworkHint> hints) {
            this(problems, free, hints, List.of(), List.of());
        }
    }

    public record Inspection(ShipAssembly assembly, Check check) {
    }

    private static boolean loaded(String mod) {
        var mods = net.neoforged.fml.ModList.get();
        return mods != null && mods.isLoaded(mod);
    }

    public ShipAssembly route(ShipAssembly assembly) {
        return route(assembly, ShipAssemblies::loaded);
    }

    public ShipAssembly route(ShipAssembly assembly, Predicate<String> loadedMods) {
        var rooms = geometries(assembly);
        return ShipNets.route(assembly, rooms, merged(rooms.values()), loadedMods).assembly();
    }

    public record Compiled(Blueprint blueprint, BlockPos corner, Marks marks) {
        /** The existing structure-blueprint format, with assembly intent alongside the cells. */
        public CompoundTag template(int dataVersion) {
            List<Draft.Cell> cells = blueprint.blocks().stream().map(block ->
                new Draft.Cell(block.offset(), block.state(), Draft.Source.NONE, block.data().payload(block.state())))
                .toList();
            CompoundTag file = DraftTemplate.of(new Draft(new Extent(blueprint.volume().size()), cells), dataVersion);
            file.put(AssemblyDrawing.TAG, blueprint.assembly().orElseThrow().save());
            return file;
        }
    }

    public record Snap(ShipAssembly.Room room, ShipAssembly.Join join, List<String> problems) {
        public boolean fits() {
            return problems.isEmpty();
        }
    }

    private record Shape(Drawn.Ready drawing, List<RoomPort> ports) {
    }

    private record Drawing(ResourceLocation pattern, CompoundTag knobs) {
    }

    // An editor asks for the same rooms again and again; a server instance lives for one call.
    private final Map<Drawing, Shape> drawn = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Drawing, Shape> eldest) {
            return size() > 64;
        }
    };

    private Shape shape(ShipAssembly.Room room) {
        var key = new Drawing(room.pattern(), room.knobs());
        Shape known = drawn.get(key);
        if (known != null) {
            return known;
        }
        Shape made = draw(room);
        drawn.put(key, made);
        return made;
    }

    private Shape draw(ShipAssembly.Room room) {
        Pattern pattern = patterns.apply(room.pattern());
        if (pattern.ports() == null) {
            throw new IllegalArgumentException("Not a room pattern " + room.pattern());
        }
        Chosen knobs = Chosen.load(pattern.knobs(), room.knobs());
        Drawn drawing = pattern.drawOn(new Commission(new Hint.Zone(BlockPos.ZERO, BlockPos.ZERO), knobs, 0));
        if (!(drawing instanceof Drawn.Ready ready)) {
            throw new IllegalArgumentException("Room drawing failed: " + drawing);
        }
        if (!ready.draft().unloaded().isEmpty() || !ready.draft().joints().isEmpty()) {
            throw new IllegalArgumentException("Room contains unsupported missing blocks or joints");
        }
        return new Shape(ready, pattern.roomPorts(knobs));
    }

    public Geometry geometry(ShipAssembly.Room room) {
        return placed(room, shape(room));
    }

    private static Geometry placed(ShipAssembly.Room room, Shape shape) {
        Drawn.Ready ready = shape.drawing();
        BlockPos near = ready.corner();
        BlockPos far = near.offset(ready.draft().extent().size()).offset(-1, -1, -1);
        BlockPos a = room.origin().offset(near.rotate(room.rotation()));
        BlockPos b = room.origin().offset(far.rotate(room.rotation()));
        BoundingBox bounds = BoundingBox.fromCorners(a, b);
        Map<String, RoomPort> ports = new LinkedHashMap<>();
        for (RoomPort local : shape.ports()) {
            RoomPort placed = local.placed(room.origin(), room.rotation());
            if (!bounds.isInside(placed.at()) || bounds.isInside(placed.at().relative(placed.face()))) {
                throw new IllegalArgumentException("Port " + local.id() + " is not on its outward boundary");
            }
            ports.put(local.id(), placed);
        }
        Map<BlockPos, Draft.Cell> cells = new LinkedHashMap<>();
        for (Draft.Cell cell : ready.draft().cells()) {
            BlockPos at = room.origin().offset(near.offset(cell.offset()).rotate(room.rotation()));
            cells.put(at, new Draft.Cell(at, cell.state().rotate(room.rotation()), cell.source(),
                StructureCompat.transform(cell.state(), cell.payload(), Mirror.NONE, room.rotation())));
        }
        // A walk port may be an unfilled doorway rather than a door block.
        for (RoomPort port : ports.values()) {
            if (port.type().equals("walk")) {
                for (BlockPos at : List.of(port.at(), port.at().above())) {
                    if (!bounds.isInside(at)) {
                        throw new IllegalArgumentException("Walk port " + port.id() + " has no headroom");
                    }
                    cells.putIfAbsent(at, new Draft.Cell(at, Blocks.AIR.defaultBlockState()));
                }
            }
        }
        return new Geometry(room, bounds, Collections.unmodifiableMap(ports),
            Collections.unmodifiableMap(cells));
    }

    public List<Snap> snap(ShipAssembly assembly, ShipAssembly.End free, ShipAssembly.Room candidate, String port) {
        return snap(assembly, geometries(assembly), free, candidate, shape(candidate), port);
    }

    private List<Snap> snap(ShipAssembly assembly, Map<UUID, Geometry> existing, ShipAssembly.End free,
            ShipAssembly.Room candidate, Shape shape, String port) {
        RoomPort target = resolve(existing, free);
        if (target == null || existing.containsKey(candidate.id())) {
            return List.of();
        }
        if (assembly.joins().stream().anyMatch(join -> join.first().equals(free) || join.second().equals(free))) {
            return List.of();
        }
        List<Snap> results = new ArrayList<>();
        for (Rotation rotation : Rotation.values()) {
            RoomPort offered = shape.ports().stream().filter(local -> local.id().equals(port)).findFirst()
                .map(local -> local.placed(BlockPos.ZERO, rotation)).orElse(null);
            if (offered == null || !target.type().equals(offered.type()) || target.face() != offered.face().getOpposite()) {
                continue;
            }
            var room = new ShipAssembly.Room(candidate.id(), candidate.pattern(), candidate.knobs(),
                target.at().subtract(offered.at()), rotation);
            var join = new ShipAssembly.Join(free, new ShipAssembly.End(room.id(), port));
            List<ShipAssembly.Room> rooms = new ArrayList<>(assembly.rooms());
            rooms.add(room);
            List<ShipAssembly.Join> joins = new ArrayList<>(assembly.joins());
            joins.add(join);
            Map<UUID, Geometry> placed = new LinkedHashMap<>(existing);
            placed.put(room.id(), placed(room, shape));
            results.add(new Snap(room, join,
                check(new ShipAssembly(rooms, joins), placed, null, mod -> true).problems()));
        }
        return List.copyOf(results);
    }

    public List<Snap> candidates(ShipAssembly assembly, ShipAssembly.End free, ShipStyle style, Predicate<String> loadedMods) {
        List<Snap> candidates = new ArrayList<>();
        Map<UUID, Geometry> existing = geometries(assembly);
        for (ResourceLocation id : style.availableModules(loadedMods)) {
            try {
                Pattern pattern = patterns.apply(id);
                Chosen knobs = Chosen.defaults(pattern.knobs());
                var room = new ShipAssembly.Room(UUID.randomUUID(), id, knobs.save(), BlockPos.ZERO, Rotation.NONE);
                Shape shape = shape(room);
                for (RoomPort port : shape.ports()) {
                    snap(assembly, existing, free, room, shape, port.id()).stream()
                        .filter(Snap::fits).forEach(candidates::add);
                }
            } catch (RuntimeException unavailable) {
                // Missing or malformed room patterns do not prevent the rest of the picker working.
            }
        }
        return List.copyOf(candidates);
    }

    private Map<UUID, Geometry> geometries(ShipAssembly assembly) {
        Map<UUID, Geometry> result = new LinkedHashMap<>();
        long total = 0;
        for (ShipAssembly.Room room : assembly.rooms()) {
            Geometry drawn = geometry(room);
            total += drawn.cells().size();
            if (total > 2L * FolkwaysConfig.maxBuildCells()) {
                throw new IllegalArgumentException("Ship exceeds the blueprint cell limit");
            }
            result.put(room.id(), drawn);
        }
        return result;
    }

    private static RoomPort resolve(Map<UUID, Geometry> rooms, ShipAssembly.End end) {
        Geometry room = rooms.get(end.room());
        return room == null ? null : room.ports().get(end.port());
    }

    public Check check(ShipAssembly assembly, ShipStyle style, Predicate<String> loadedMods) {
        return inspect(assembly, style, loadedMods).check();
    }

    /** The routed assembly and its checks, from the same routing pass. */
    public Inspection inspect(ShipAssembly assembly, ShipStyle style, Predicate<String> loadedMods) {
        Map<UUID, Geometry> rooms = new LinkedHashMap<>();
        List<String> failures = new ArrayList<>();
        for (ShipAssembly.Room room : assembly.rooms()) {
            try {
                rooms.put(room.id(), geometry(room));
            } catch (RuntimeException invalid) {
                failures.add("Room " + room.id() + ": " + invalid.getMessage());
            }
        }
        var routed = ShipNets.route(assembly, rooms, merged(rooms.values()), loadedMods);
        Check checked = check(routed.assembly(), rooms, style, loadedMods);
        failures.addAll(checked.problems());
        return new Inspection(failures.isEmpty() ? routed.assembly() : assembly,
            new Check(List.copyOf(failures), checked.free(), checked.hints(), checked.clashes(), routed.failures()));
    }

    private Check check(ShipAssembly assembly, Map<UUID, Geometry> rooms, ShipStyle style, Predicate<String> loadedMods) {
        List<String> problems = new ArrayList<>();
        Set<ShipAssembly.End> joined = new HashSet<>();
        List<ShipAssembly.Join> valid = new ArrayList<>();
        for (ShipAssembly.Join join : assembly.joins()) {
            RoomPort a = resolve(rooms, join.first());
            RoomPort b = resolve(rooms, join.second());
            if (a == null || b == null || join.first().room().equals(join.second().room())
                    || !a.meets(b) || joined.contains(join.first()) || joined.contains(join.second())) {
                problems.add("Invalid join " + join);
            } else {
                joined.add(join.first());
                joined.add(join.second());
                valid.add(join);
            }
        }
        Set<BlockPos> routed = new HashSet<>();
        Set<UUID> netIds = new HashSet<>();
        for (ShipAssembly.Net net : assembly.nets()) {
            Set<ShipAssembly.End> ends = new HashSet<>(net.ends());
            if (!netIds.add(net.id()) || ends.size() < 2 || ends.size() != net.ends().size()
                    || ends.stream().anyMatch(end -> {
                        RoomPort port = resolve(rooms, end);
                        return port == null || !port.type().equals(net.type()) || joined.contains(end);
                    })) {
                problems.add("Invalid net " + net.id());
                continue;
            }
            if (net.cells().isEmpty()) {
                continue;
            }
            joined.addAll(ends);
            for (ShipAssembly.RouteCell cell : net.cells()) {
                if (!routed.add(cell.at()) || rooms.values().stream().anyMatch(room -> room.cells().containsKey(cell.at())
                        && !room.cells().get(cell.at()).state().isAir())) {
                    problems.add("Route overlap at " + cell.at());
                }
            }
        }
        List<Clash> clashes = new ArrayList<>();
        List<Geometry> all = List.copyOf(rooms.values());
        for (int i = 0; i < all.size(); i++) {
            Geometry a = all.get(i);
            for (int j = i + 1; j < all.size(); j++) {
                Geometry b = all.get(j);
                if (a.bounds().intersects(b.bounds()) && valid.stream().noneMatch(join -> sharesWall(a, b, join))) {
                    problems.add("Room overlap: " + a.room().id() + " / " + b.room().id());
                    clashes.add(new Clash(a.room().id(), b.room().id(), common(a.bounds(), b.bounds())));
                }
            }
        }
        if (style != null) {
            for (ShipAssembly.Room room : assembly.rooms()) {
                List<String> required = style.moduleRequirements().get(room.pattern());
                if (required == null) {
                    problems.add("Room " + room.id() + " is not in ship style " + style.id());
                } else {
                    List<String> missing = java.util.stream.Stream.concat(style.requires().stream(), required.stream())
                        .distinct().filter(mod -> !loadedMods.test(mod)).toList();
                    if (!missing.isEmpty()) {
                        problems.add("Room " + room.id() + " requires mods " + missing);
                    }
                }
            }
        }
        List<ShipAssembly.End> free = new ArrayList<>();
        List<NetworkHint> hints = new ArrayList<>();
        rooms.forEach((id, room) -> room.ports().forEach((name, port) -> {
            var end = new ShipAssembly.End(id, name);
            if (!joined.contains(end)) {
                free.add(end);
            }
            if (!joined.contains(end) && (port.type().equals("ae2") || port.type().equals("chain"))) {
                hints.add(new NetworkHint(end, "not_routed"));
            }
        }));
        hints.addAll(shaftHints(assembly, rooms, valid));
        return new Check(List.copyOf(problems), List.copyOf(free), List.copyOf(hints), List.copyOf(clashes), List.of());
    }

    private static List<NetworkHint> shaftHints(ShipAssembly assembly, Map<UUID, Geometry> rooms,
            List<ShipAssembly.Join> joins) {
        Map<UUID, Set<UUID>> links = new LinkedHashMap<>();
        rooms.forEach((id, room) -> {
            if (room.ports().values().stream().anyMatch(port -> port.type().equals("shaft"))) {
                links.put(id, new HashSet<>());
            }
        });
        for (var join : joins) {
            if (resolve(rooms, join.first()).type().equals("shaft")) {
                links.get(join.first().room()).add(join.second().room());
                links.get(join.second().room()).add(join.first().room());
            }
        }
        for (var net : assembly.nets()) {
            if (net.type().equals("shaft") && !net.cells().isEmpty()) {
                var ids = net.ends().stream().map(ShipAssembly.End::room).filter(links::containsKey).distinct().toList();
                for (UUID id : ids) {
                    links.get(id).addAll(ids);
                }
            }
        }
        List<NetworkHint> hints = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        for (UUID root : links.keySet()) {
            if (seen.contains(root)) {
                continue;
            }
            List<Geometry> network = new ArrayList<>();
            var queue = new java.util.ArrayDeque<UUID>();
            queue.add(root);
            while (!queue.isEmpty()) {
                UUID id = queue.remove();
                if (seen.add(id)) {
                    network.add(rooms.get(id));
                    queue.addAll(links.get(id));
                }
            }
            // A direct join has no intervening reversing element. Report incompatible declarations.
            for (var join : joins) {
                if (!network.stream().anyMatch(room -> room.room().id().equals(join.first().room()))) {
                    continue;
                }
                var a = resolve(rooms, join.first());
                var b = resolve(rooms, join.second());
                if (a.type().equals("shaft") && a.spin() != RoomPort.Spin.ANY && b.spin() != RoomPort.Spin.ANY
                        && a.spin().sign(a.face()) != b.spin().sign(b.face())) {
                    hints.add(new NetworkHint(join.first(), "spin_conflict"));
                }
            }
            if (network.stream().noneMatch(room -> labelled(room, "rotation_source"))) {
                network.stream().filter(room -> labelled(room, "rotation_consumer")).findFirst().ifPresent(room -> {
                    var port = room.ports().values().stream().filter(each -> each.type().equals("shaft")).findFirst().orElseThrow();
                    hints.add(new NetworkHint(new ShipAssembly.End(room.room().id(), port.id()), "unpowered"));
                });
            }
        }
        return hints;
    }

    static boolean labelled(Geometry room, String label) {
        return room.cells().values().stream().anyMatch(cell -> cell.source().labels().contains(label));
    }

    private static BoundingBox common(BoundingBox a, BoundingBox b) {
        return new BoundingBox(Math.max(a.minX(), b.minX()), Math.max(a.minY(), b.minY()),
            Math.max(a.minZ(), b.minZ()), Math.min(a.maxX(), b.maxX()), Math.min(a.maxY(), b.maxY()),
            Math.min(a.maxZ(), b.maxZ()));
    }

    private static boolean sharesWall(Geometry a, Geometry b, ShipAssembly.Join join) {
        RoomPort port;
        if (join.first().room().equals(a.room().id()) && join.second().room().equals(b.room().id())) {
            port = a.ports().get(join.first().port());
        } else if (join.second().room().equals(a.room().id()) && join.first().room().equals(b.room().id())) {
            port = a.ports().get(join.second().port());
        } else {
            return false;
        }
        return switch (port.face().getAxis()) {
            case X -> Math.max(a.bounds().minX(), b.bounds().minX()) == Math.min(a.bounds().maxX(), b.bounds().maxX());
            case Y -> Math.max(a.bounds().minY(), b.bounds().minY()) == Math.min(a.bounds().maxY(), b.bounds().maxY());
            case Z -> Math.max(a.bounds().minZ(), b.bounds().minZ()) == Math.min(a.bounds().maxZ(), b.bounds().maxZ());
        };
    }

    private static int priority(Geometry room, Draft.Cell cell) {
        if (cell.state().isAir()) {
            return 3;
        }
        if (room.ports().values().stream().anyMatch(port -> !port.type().equals("mount")
                && (port.at().equals(cell.offset())
                    || port.type().equals("walk") && port.at().above().equals(cell.offset())))) {
            return 2;
        }
        if (room.ports().values().stream().anyMatch(port -> port.type().equals("mount")
                && port.at().equals(cell.offset()))) {
            return 1;
        }
        return 0;
    }

    /** The rooms' cells as they would be compiled, without refusing an invalid assembly; for previews. */
    public Map<BlockPos, Draft.Cell> cells(Collection<Geometry> rooms) {
        return merged(rooms);
    }

    private static Map<BlockPos, Draft.Cell> merged(Collection<Geometry> rooms) {
        Map<BlockPos, Draft.Cell> cells = new LinkedHashMap<>();
        Map<BlockPos, Integer> priorities = new HashMap<>();
        for (Geometry room : rooms) {
            for (Draft.Cell cell : room.cells().values()) {
                BlockPos at = cell.offset();
                int priority = priority(room, cell);
                if (priority > priorities.getOrDefault(at, -1)) {
                    priorities.put(at, priority);
                    cells.put(at, cell);
                }
            }
        }
        return cells;
    }

    public Compiled compile(ShipAssembly assembly, String name, long gameTime) {
        return compileStored(route(assembly), name, gameTime);
    }

    /** The recorded blocks of an already built ship, without rerouting its baseline. */
    public Compiled compileStored(ShipAssembly assembly, String name, long gameTime) {
        Map<UUID, Geometry> rooms = geometries(assembly);
        Check check = check(assembly, rooms, null, ignored -> true);
        if (!check.problems().isEmpty()) {
            throw new IllegalArgumentException(String.join("; ", check.problems()));
        }
        Map<String, List<BlockPos>> marks = new LinkedHashMap<>();
        for (Geometry room : rooms.values()) {
            for (Draft.Cell cell : room.cells().values()) {
                marks.computeIfAbsent("label:room:" + room.room().id(), ignored -> new ArrayList<>())
                    .add(cell.offset());
            }
        }
        Map<BlockPos, Draft.Cell> cells = merged(rooms.values());
        for (ShipAssembly.Net net : assembly.nets()) {
            for (ShipAssembly.RouteCell cell : net.cells()) {
                cells.put(cell.at(), ShipNets.cell(net, cell));
                marks.computeIfAbsent("label:net:" + net.id(), ignored -> new ArrayList<>()).add(cell.at());
            }
        }
        if (cells.size() > FolkwaysConfig.maxBuildCells()) {
            throw new IllegalArgumentException("Ship exceeds the blueprint cell limit");
        }
        BoundingBox box = BoundingBox.encapsulatingPositions(cells.keySet()).orElseThrow();
        BlockPos corner = new BlockPos(box.minX(), box.minY(), box.minZ());
        List<BlueprintBlock> blocks = new ArrayList<>();
        cells.forEach((at, cell) -> {
            BlockPos offset = at.subtract(corner);
            blocks.add(new BlueprintBlock(offset, cell.state(), BlockData.of(cell.payload().tag())));
            if (!cell.source().role().isEmpty()) {
                marks.computeIfAbsent("part:" + cell.source().role(), ignored -> new ArrayList<>()).add(at);
            }
            for (String label : cell.source().labels()) {
                marks.computeIfAbsent("label:" + label, ignored -> new ArrayList<>()).add(at);
            }
        });
        BlueprintVolume volume = BlueprintVolume.of(box.getXSpan(), box.getYSpan(), box.getZSpan()).orElseThrow();
        var blueprint = new Blueprint(UUID.randomUUID(), name, blocks, volume, gameTime);
        Marks relative = new Marks(marks).moved(BlockPos.ZERO.subtract(corner));
        return new Compiled(blueprint.withAssembly(new AssemblyDrawing(assembly, BlockPos.ZERO.subtract(corner), relative)), corner, relative);
    }

    /** Changes in the common assembly frame; explicit air removes an old cell. */
    public Map<BlockPos, BlueprintBlock> diff(Compiled before, Compiled after) {
        Map<BlockPos, BlueprintBlock> old = new LinkedHashMap<>();
        before.blueprint().blocks().forEach(block -> old.put(before.corner().offset(block.offset()), block));
        Map<BlockPos, BlueprintBlock> changes = new LinkedHashMap<>();
        for (BlueprintBlock block : after.blueprint().blocks()) {
            BlockPos at = after.corner().offset(block.offset());
            BlueprintBlock previous = old.remove(at);
            if (previous == null || !previous.state().equals(block.state()) || !previous.data().equals(block.data())) {
                changes.put(at, new BlueprintBlock(at, block.state(), block.data()));
            }
        }
        old.forEach((at, block) -> {
            if (!block.state().isAir()) {
                changes.put(at, new BlueprintBlock(at, Blocks.AIR.defaultBlockState(), BlockData.EMPTY));
            }
        });
        return Map.copyOf(changes);
    }
}
