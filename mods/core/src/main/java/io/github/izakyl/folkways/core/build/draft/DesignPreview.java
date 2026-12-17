package io.github.izakyl.folkways.core.build.draft;

import io.github.izakyl.folkways.core.build.Blueprint;
import io.github.izakyl.folkways.core.build.DistrictGrowth;
import io.github.izakyl.folkways.core.build.district.DistrictKind;
import io.github.izakyl.folkways.core.build.district.DistrictLayout;
import io.github.izakyl.folkways.core.build.district.DistrictPlan;
import io.github.izakyl.folkways.core.build.district.DistrictPlanner;
import io.github.izakyl.folkways.core.build.ship.RoomPort;
import io.github.izakyl.folkways.core.build.ship.ShipAssembly;
import io.github.izakyl.folkways.core.build.ship.ShipNets;
import io.github.izakyl.folkways.core.work.api.Joint;
import it.unimi.dsi.fastutil.HashCommon;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** The editor's floor is at y = -1. No lookup can reach the player's level. */
public final class DesignPreview {
    public static final World FLOOR = new World() {
        @Override
        public Optional<BlockState> block(BlockPos at) {
            return Optional.of((at.getY() < 0 ? Blocks.STONE : Blocks.AIR).defaultBlockState());
        }

        @Override
        public OptionalInt top(int x, int z) {
            return OptionalInt.of(0);
        }

        @Override
        public int floor() {
            return -64;
        }
    };

    private DesignPreview() {
    }

    public record Part(Draft draft, BlockPos origin, List<RoomPort> ports) {
        public Part(Draft draft, BlockPos origin) {
            this(draft, origin, List.of());
        }
    }

    public static Draft blueprint(Blueprint blueprint) {
        if (!blueprint.unloaded().isEmpty() || !blueprint.missing().isEmpty()) {
            throw new IllegalArgumentException("Missing blocks");
        }
        return new Draft(new Extent(blueprint.volume().size()), blueprint.blocks().stream()
            .map(block -> new Draft.Cell(block.offset(), block.state(), Draft.Source.NONE,
                block.data().payload(block.state()))).toList(), blueprint.joints());
    }

    public static Optional<Part> wiring(List<ShipAssembly.Net> nets) {
        var routed = nets.stream().flatMap(net -> net.cells().stream()).toList();
        if (routed.isEmpty()) {
            return Optional.empty();
        }
        var bounds = BoundingBox.encapsulatingPositions(routed.stream().map(ShipAssembly.RouteCell::at)
            .toList()).orElseThrow();
        var corner = new BlockPos(bounds.minX(), bounds.minY(), bounds.minZ());
        var extent = Extent.of(bounds.getXSpan(), bounds.getYSpan(), bounds.getZSpan()).orElseThrow();
        var cells = routed.stream().map(cell -> new Draft.Cell(cell.at().subtract(corner), cell.state())).toList();
        return Optional.of(new Part(new Draft(extent, cells), corner));
    }

    /** Paths and cell order may change during derivation. The resulting structure must stay the same. */
    public static boolean sameDrawing(Draft expected, Draft actual) {
        if (!expected.extent().equals(actual.extent()) || expected.cells().size() != actual.cells().size()
                || !expected.joints().equals(actual.joints()) || !expected.unloaded().equals(actual.unloaded())) {
            return false;
        }
        Map<BlockPos, Draft.Cell> cells = new java.util.HashMap<>();
        for (var cell : expected.cells()) {
            cells.put(cell.offset(), cell);
        }
        for (var cell : actual.cells()) {
            var other = cells.remove(cell.offset());
            if (other == null || !other.state().equals(cell.state()) || !other.payload().equals(cell.payload())) {
                return false;
            }
        }
        return cells.isEmpty();
    }

    public record Composition(Draft draft, List<ShipAssembly.Net> nets) {
    }

    /** The same routing and overlap rules apply to a live drawing and to its Starlark replay. */
    public static Composition compose(List<Part> parts, boolean route, Predicate<String> loaded) {
        if (!route || parts.stream().noneMatch(part -> !part.ports().isEmpty())) {
            return new Composition(combine(parts), List.of());
        }
        var nets = ShipNets.connect(parts, loaded);
        var pieces = new ArrayList<>(parts);
        wiring(nets).ifPresent(pieces::add);
        return new Composition(combine(pieces), nets);
    }

    /** Turn the temporary pieces into a single ordinary structure, including configured blocks and glue. */
    public static Draft combine(List<Part> parts) {
        var cells = new LinkedHashMap<BlockPos, Draft.Cell>();
        List<Joint> joints = new ArrayList<>();
        for (Part part : parts) {
            if (!part.draft().unloaded().isEmpty()) {
                throw new IllegalArgumentException("Missing blocks");
            }
            for (Draft.Cell cell : part.draft().cells()) {
                BlockPos at = cell.offset().offset(part.origin());
                Draft.Cell previous = cells.get(at);
                if (previous == null || previous.state().isAir()) {
                    cells.put(at, cell);
                } else if (!cell.state().isAir()) {
                    throw new IllegalArgumentException(at.toShortString());
                }
            }
            for (Joint joint : part.draft().joints()) {
                joints.add(joint.moved(part.origin()));
            }
        }
        BoundingBox box = BoundingBox.encapsulatingPositions(cells.keySet()).orElseThrow();
        BlockPos corner = new BlockPos(box.minX(), box.minY(), box.minZ());
        Extent extent = Extent.of(box.getXSpan(), box.getYSpan(), box.getZSpan()).orElseThrow();
        List<Draft.Cell> shifted = new ArrayList<>();
        cells.forEach((at, cell) -> shifted.add(new Draft.Cell(at.subtract(corner), cell.state(),
            cell.source(), cell.payload())));
        return new Draft(extent, shifted, joints.stream().map(joint -> joint.moved(BlockPos.ZERO.subtract(corner)))
            .toList());
    }

    public record Pick(ResourceLocation template, CompoundTag knobs) {
        public Pick {
            knobs = knobs.copy();
        }

        @Override
        public CompoundTag knobs() {
            return knobs.copy();
        }
    }

    public record LotView(DistrictPlan.Cell key, DistrictPlan.Rect rect, String role, Optional<Pick> pick,
            boolean locked) {
    }

    public record District(Draft draft, List<LotView> lots) {
        public District {
            lots = List.copyOf(lots);
        }
    }

    /** The sample palette is private to the preview. It never edits a kind or the server's library. */
    public record Samples(boolean visible, Map<String, ResourceLocation> choices, Map<DistrictPlan.Cell, Pick> locked,
            Map<DistrictPlan.Cell, Integer> swaps) {
        public static final Samples DEFAULT = new Samples(true, Map.of());

        public Samples(boolean visible, Map<String, ResourceLocation> choices) {
            this(visible, choices, Map.of(), Map.of());
        }

        public Samples {
            choices = Map.copyOf(choices);
            locked = Map.copyOf(locked);
            swaps = Map.copyOf(swaps);
        }

        public Samples choose(String role, ResourceLocation pattern) {
            var changed = new LinkedHashMap<>(choices);
            if (pattern == null) {
                changed.remove(role);
            } else {
                changed.put(role, pattern);
            }
            return new Samples(visible, changed, locked, swaps);
        }

        public Samples lock(DistrictPlan.Cell key, Pick pick) {
            var changed = new LinkedHashMap<>(locked);
            changed.put(key, pick);
            return new Samples(visible, choices, changed, swaps);
        }

        public Samples unlock(DistrictPlan.Cell key) {
            var changed = new LinkedHashMap<>(locked);
            changed.remove(key);
            return new Samples(visible, choices, changed, swaps);
        }

        public Samples swap(DistrictPlan.Cell key) {
            var changed = new LinkedHashMap<>(swaps);
            changed.merge(key, 1, Integer::sum);
            return new Samples(visible, choices, locked, changed);
        }
    }

    public static District district(DistrictKind kind, CompoundTag knobs, int width, int depth,
            Set<DistrictPlan.Cell> excluded, Samples samples, Map<ResourceLocation, Pattern> library, long seed) {
        String style = knobs.getString("style");
        Map<String, Pattern> patterns = new LinkedHashMap<>();
        for (String role : kind.roles().keySet()) {
            var id = samples.choices().getOrDefault(role, DistrictLayout.template(kind, role, style));
            if (id != null && library.containsKey(id)) {
                patterns.put(role, library.get(id));
            }
        }
        Set<DistrictPlan.Cell> land = new HashSet<>();
        new DistrictPlan.Rect(0, 0, width, depth).cells().filter(cell -> !excluded.contains(cell))
            .forEach(land::add);
        DistrictPlan plan = kind.roles().isEmpty() || land.isEmpty() ? DistrictPlan.EMPTY
            : DistrictPlanner.plan(land, DistrictPlan.EMPTY, DistrictLayout.parameters(kind, patterns::get), seed,
                List.of(), rect -> true);
        var lots = DistrictLayout.assign(kind, DistrictPlan.EMPTY, plan.lots(),
            (lot, role) -> {
                var choice = samples.choices().get(role);
                return choice != null && DistrictLayout.fits(library.get(choice), lot)
                    || DistrictLayout.anyFits(kind, role, style, id -> DistrictLayout.fits(library.get(id), lot));
            });
        // A parcel still shows its role when none of the available samples can illustrate it.
        if (lots.stream().anyMatch(lot -> lot.role().isEmpty())) {
            lots = DistrictLayout.assign(kind, DistrictPlan.EMPTY, lots, (lot, role) -> true);
        }
        var roles = new LinkedHashMap<DistrictPlan.Cell, String>();
        lots.forEach(lot -> lot.rect().cells().forEach(cell -> roles.put(cell, lot.role())));
        var roads = plan.roads();
        var colors = List.of(Blocks.OAK_PLANKS, Blocks.TERRACOTTA, Blocks.BRICKS, Blocks.SANDSTONE,
            Blocks.WARPED_PLANKS, Blocks.MUD_BRICKS);
        List<Draft.Cell> cells = new ArrayList<>();
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                var cell = new DistrictPlan.Cell(x, z);
                String role = roles.getOrDefault(cell, "");
                var block = excluded.contains(cell) ? Blocks.GRAY_CONCRETE
                    : roads.contains(cell) ? Blocks.STONE_BRICKS
                    : role.isEmpty() ? Blocks.GRASS_BLOCK : colors.get(Math.floorMod(role.hashCode(), colors.size()));
                cells.add(new Draft.Cell(new BlockPos(x, 0, z), block.defaultBlockState(),
                    new Draft.Source(kind.id().toString(), role, List.of())));
            }
        }
        List<LotView> views = new ArrayList<>();
        for (var lot : lots) {
            var view = sample(kind, style, lot, samples, library, seed);
            views.add(view);
            if (samples.visible()) {
                view.pick().ifPresent(pick -> illustrate(cells, lot, library.get(pick.template()), kind, knobs,
                    pick.knobs()));
            }
        }
        int height = cells.stream().mapToInt(cell -> cell.offset().getY()).max().orElse(0) + 1;
        return new District(new Draft(Extent.of(width, height, depth).orElseThrow(), cells), views);
    }

    private static LotView sample(DistrictKind kind, String style, DistrictPlan.Lot lot, Samples samples,
            Map<ResourceLocation, Pattern> library, long seed) {
        var rect = lot.rect();
        var key = new DistrictPlan.Cell(rect.x(), rect.z());
        String role = lot.role();
        if (role.isEmpty()) {
            return new LotView(key, rect, role, Optional.empty(), false);
        }
        if (!samples.locked().isEmpty()) {
            var locked = rect.cells().filter(samples.locked()::containsKey).map(samples.locked()::get)
                .filter(pick -> DistrictLayout.fits(library.get(pick.template()), lot)).findFirst();
            if (locked.isPresent()) {
                return new LotView(key, rect, role, locked, true);
            }
        }
        long salt = samples.swaps().getOrDefault(key, 0);
        long local = seed ^ ((long) key.x() << 32) ^ key.z() ^ HashCommon.mix(salt);
        var variant = DistrictLayout.variant(kind, role, style, local, samples.choices().get(role),
            id -> DistrictLayout.fits(library.get(id), lot));
        var pick = Optional.ofNullable(variant).map(draw -> new Pick(draw.template(), draw.knobs()));
        return new LotView(key, rect, role, pick, false);
    }

    private static void illustrate(List<Draft.Cell> cells, DistrictPlan.Lot lot, Pattern pattern, DistrictKind kind,
            CompoundTag knobs, CompoundTag overrides) {
        var rect = DistrictGrowth.site(lot, pattern, kind.lots());
        var min = new BlockPos(rect.x(), 0, rect.z());
        var zone = new Hint.Zone(min, min.offset(rect.width() - 1, 0, rect.depth() - 1));
        var facing = lot.facing();
        for (int turn = 0; turn < pattern.footprint().orElseThrow().turns(); turn++) {
            facing = facing.getClockWise();
        }
        var settings = DistrictGrowth.settings(knobs, pattern, overrides);
        var site = new Commission(zone, settings, FLOOR, facing, Patterns.seedOf(pattern, zone));
        // Leave the colour of a parcel visible when its template refuses this shape or lacks a dependency.
        if (!(pattern.drawOn(site) instanceof Drawn.Ready ready) || !ready.missing().isEmpty()
                || !ready.draft().unloaded().isEmpty()) {
            return;
        }
        var bounds = lot.rect();
        for (var cell : ready.draft().cells()) {
            var at = cell.offset().offset(ready.corner()).above();
            if (cell.state().isAir() || at.getY() <= 0 || at.getY() >= Extent.MAX_EDGE
                    || at.getX() < bounds.x() || at.getX() >= bounds.x() + bounds.width()
                    || at.getZ() < bounds.z() || at.getZ() >= bounds.z() + bounds.depth()) {
                continue;
            }
            var source = new Draft.Source(pattern.id().toString(), lot.role(), cell.source().labels());
            cells.add(new Draft.Cell(at, cell.state(), source));
        }
    }
}
