package io.github.izakyl.folkways.core.world.api;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.WallHangingSignBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;

// Shared by a colony: one bounded, incremental survey at a time, never a room scan per resident.
public final class HousingRooms {
    public enum Grade {
        PENDING(-1, 0), NOT_A_ROOM(0, -6), MODEST(1, 0), DECENT(2, 3), FINE(3, 6), SPLENDID(4, 10);
        public final int tier;
        public final int mood;

        Grade(int tier, int mood) {
            this.tier = tier;
            this.mood = mood;
        }

        static Grade ofTier(int tier) {
            return values()[tier + 1];
        }

        Component title() {
            return Component.translatable("folkways.housing." + name().toLowerCase(Locale.ROOT));
        }
    }

    public record Room(Grade grade, int area, int beds, int furnishings, boolean lit, boolean entrance,
                boolean mixed, String problem, int completeness, int spaciousness, int beauty, BlockPos mixedBlock,
                Component use, Component suggestion) {
        public Component title() {
            return Component.translatable("folkways.housing.title", grade.title(), use, Math.max(0, grade.tier));
        }

        public Component scores() {
            int cap = Math.min(completeness, Math.min(spaciousness, beauty)) + 1;
            boolean capped = grade.tier == cap && (completeness + spaciousness + beauty) / 3 > cap;
            var scores = Component.translatable("folkways.housing.details", completeness, spaciousness, beauty);
            if (capped) {
                scores.append(Component.translatable("folkways.housing.cap"));
            }
            return scores;
        }

        public Component description() {
            return title().copy().append(" · ").append(scores());
        }

        public Component advice() {
            return suggestion;
        }
    }

    public record Cached(Room room, BlockPos anchor, Set<BlockPos> beds, Set<BlockPos> cells, Set<BlockPos> signs,
                  Set<BlockPos> attached, Vec3 center, long checked, Set<String> uses, BlockPos door) { }
    private final Map<ResourceKey<Level>, Map<BlockPos, Cached>> rooms = new HashMap<>();
    // A cell can belong to more than one room, e.g. a barrel in a shared partition wall; each room counts it.
    private final Map<ResourceKey<Level>, Map<BlockPos, Set<Cached>>> interiors = new HashMap<>();
    private Survey survey;
    private static final Map<ServerLevel, Map<BlockPos, Cached>> CARDS = new WeakHashMap<>();

    public static Optional<Cached> card(ServerLevel level, BlockPos anchor) {
        return Optional.ofNullable(CARDS.getOrDefault(level, Map.of()).get(anchor));
    }

    public static List<Cached> cards(ServerLevel level) {
        return CARDS.getOrDefault(level, Map.of()).values().stream().distinct().toList();
    }

    private static final Room PENDING = new Room(Grade.PENDING, 0, 0, 0, false, false, false, "pending",
        0, 0, 0, null, Component.translatable("folkways.housing.use.unknown"),
        Component.translatable("folkways.housing.reason.pending"));

    public Room get(ServerLevel level, BlockPos bed) {
        Cached cached = rooms.getOrDefault(level.dimension(), Map.of()).get(bed);
        return cached == null ? PENDING : cached.room();
    }

    public Room request(ServerLevel level, BlockPos bed) {
        Cached cached = rooms.getOrDefault(level.dimension(), Map.of()).get(bed);
        if (RoomUses.all().stream().anyMatch(use -> level.isLoaded(bed) && level.getBlockState(bed).is(use.anchor()))
                && (cached == null || level.getGameTime() - cached.checked() >= 600)
                && survey == null && level.isLoaded(bed)) {
            survey = new Survey(level, bed);
        }
        return get(level, bed);
    }

    public List<Cached> surveyed(ServerLevel level) {
        Set<Cached> kept = Collections.newSetFromMap(new IdentityHashMap<>());
        kept.addAll(rooms.getOrDefault(level.dimension(), Map.of()).values());
        return kept.stream()
            .filter(cached -> cached.room().grade() != Grade.PENDING)
            .sorted(Comparator.comparing(Cached::anchor)).toList();
    }

    public Map<Cached, Set<BlockPos>> signsOf(ServerLevel level) {
        List<Cached> surveyed = surveyed(level);
        Map<BlockPos, Cached> owners = new HashMap<>();
        Map<Cached, Set<BlockPos>> signs = new LinkedHashMap<>();
        for (Cached room : surveyed) {
            signs.put(room, new HashSet<>());
            for (BlockPos at : room.signs()) { owners.putIfAbsent(at, room); }
        }
        Set<BlockPos> inside = Set.copyOf(owners.keySet());
        for (Cached room : surveyed) {
            for (BlockPos at : room.attached()) {
                if (inside.contains(at) || !level.isLoaded(at)) { continue; }
                BlockState state = level.getBlockState(at);
                Direction facing;
                if (state.getBlock() instanceof WallSignBlock) {
                    facing = state.getValue(WallSignBlock.FACING);
                } else if (state.getBlock() instanceof WallHangingSignBlock) {
                    facing = state.getValue(WallHangingSignBlock.FACING);
                } else {
                    continue;
                }
                Vec3 right = Vec3.atLowerCornerOf(facing.getOpposite().getClockWise().getNormal());
                Vec3 center = Vec3.atCenterOf(at);
                Comparator<Cached> order = Comparator.<Cached>comparingDouble(
                    candidate -> candidate.center().subtract(center).dot(right)).reversed()
                    .thenComparingDouble(candidate -> candidate.center().distanceToSqr(center)).thenComparing(Cached::anchor);
                Cached previous = owners.get(at);
                if (previous == null || order.compare(room, previous) < 0) { owners.put(at, room); }
            }
        }
        owners.forEach((at, room) -> signs.get(room).add(at));
        signs.replaceAll((room, owned) -> Set.copyOf(owned));
        return signs;
    }

    public void tick() {
        if (survey == null || !survey.step(64)) {
            return;
        }
        Cached result = survey.result();
        Map<BlockPos, Cached> in = rooms.computeIfAbsent(survey.level.dimension(), ignored -> new HashMap<>());
        var inside = interiors.computeIfAbsent(survey.level.dimension(), ignored -> new HashMap<>());
        Cached previous = in.get(survey.anchor);
        if (previous != null) {
            leave(inside, previous);
            Fields.room(survey.level, previous.cells(), false);
            CARDS.computeIfAbsent(survey.level, unused -> new HashMap<>()).values().removeIf(cached -> cached == previous);
            in.entrySet().removeIf(entry -> entry.getValue() == previous);
        }
        for (BlockPos bed : survey.anchors.keySet()) {
            in.put(bed, result);
            CARDS.computeIfAbsent(survey.level, unused -> new HashMap<>()).put(bed, result);
        }
        in.put(survey.anchor, result);
        enter(inside, result);
        Fields.room(survey.level, result.cells(), !survey.pending && !survey.exposed && survey.entrance && survey.lit,
            survey.sources);
        survey = null;
    }

    public boolean comfortableAt(ServerLevel level, BlockPos at) {
        Set<Cached> by = interiors.getOrDefault(level.dimension(), Map.of()).getOrDefault(at, Set.of());
        return by.stream().anyMatch(cached -> cached.room().grade().tier >= Grade.DECENT.tier);
    }

    private static void enter(Map<BlockPos, Set<Cached>> inside, Cached cached) {
        cached.cells().forEach(at -> inside.computeIfAbsent(at, ignored -> Collections.newSetFromMap(new IdentityHashMap<>()))
            .add(cached));
    }

    private static void leave(Map<BlockPos, Set<Cached>> inside, Cached cached) {
        cached.cells().forEach(at -> inside.computeIfPresent(at, (ignored, by) -> {
            by.remove(cached);
            return by.isEmpty() ? null : by;
        }));
    }

    public void retain(ServerLevel level, Set<BlockPos> registered) {
        Map<BlockPos, Cached> in = rooms.get(level.dimension());
        if (in != null) {
            Set<Cached> before = new HashSet<>(in.values());
            if (!in.keySet().removeIf(at -> !registered.contains(at)
                    && level.isLoaded(at) && level.getBlockState(at).is(BlockTags.BEDS))) {
                return;
            }
            before.removeAll(in.values());
            before.forEach(cached -> Fields.room(level, cached.cells(), false));
            CARDS.computeIfAbsent(level, unused -> new HashMap<>()).values().removeIf(before::contains);
            var inside = interiors.computeIfAbsent(level.dimension(), ignored -> new HashMap<>());
            inside.clear();
            Set<Cached> kept = Collections.newSetFromMap(new IdentityHashMap<>());
            kept.addAll(in.values());
            kept.forEach(cached -> enter(inside, cached));
        }
    }

    public void clear() {
        for (var level : CARDS.keySet()) {
            var owned = rooms.getOrDefault(level.dimension(), Map.of()).values();
            owned.forEach(cached -> Fields.room(level, cached.cells(), false));
            CARDS.get(level).values().removeIf(owned::contains);
        }
        rooms.clear();
        interiors.clear();
        survey = null;
    }

    public void changed(ServerLevel level, BlockPos at) {
        var inside = interiors.get(level.dimension());
        Map<BlockPos, Cached> in = rooms.get(level.dimension());
        if (in != null) {
            Set<Cached> invalid = Collections.newSetFromMap(new IdentityHashMap<>());
            in.forEach((bed, cached) -> { if (near(bed, at)) { invalid.add(cached); } });
            if (inside != null) { invalid.forEach(cached -> leave(inside, cached)); }
            invalid.forEach(cached -> Fields.room(level, cached.cells(), false));
            CARDS.computeIfAbsent(level, unused -> new HashMap<>()).values().removeIf(invalid::contains);
            in.entrySet().removeIf(entry -> invalid.contains(entry.getValue()));
        }
        if (survey != null && survey.level == level && near(survey.anchor, at)) {
            survey = null;
        }
    }

    private static boolean near(BlockPos a, BlockPos b) {
        return Math.abs(a.getX() - b.getX()) <= 34 && Math.abs(a.getZ() - b.getZ()) <= 34
            && Math.abs(a.getY() - b.getY()) <= 14;
    }

    public static int grade(int completeness, int spaciousness, int beauty, boolean valid, boolean mixed) {
        if (!valid) {
            return 0;
        }
        int lowest = Math.min(completeness, Math.min(spaciousness, beauty));
        return Math.min(mixed ? 1 : 4, Math.min(lowest + 1, (completeness + spaciousness + beauty) / 3));
    }

    public static String validityHint(boolean roof, boolean entrance, boolean lit) {
        return !roof ? "roof" : !entrance ? "entrance" : !lit ? "light" : "complete";
    }

    public void requestNearby(ServerLevel level, BlockPos at) {
        if (survey != null || interiors.getOrDefault(level.dimension(), Map.of()).containsKey(at)) {
            return;
        }
        for (BlockPos candidate : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(2, 1, 2))) {
            request(level, candidate.immutable());
            if (survey != null) {
                return;
            }
        }
    }

    public double homeBeauty(ServerLevel level, BlockPos bed) {
        Cached cached = rooms.getOrDefault(level.dimension(), Map.of()).get(bed);
        if (cached == null || cached.door() == null) {
            return 0;
        }
        double total = 0;
        int count = 0;
        for (BlockPos at : BlockPos.betweenClosed(cached.door().offset(-3, 0, -3),
                cached.door().offset(3, 0, 3))) {
            if (cached.cells().contains(at) || !level.isLoaded(at)) {
                continue;
            }
            total += Fields.value(level, Fields.BEAUTY, at);
            count++;
        }
        return count == 0 ? 0 : total / count;
    }

    public int tierAt(ServerLevel level, BlockPos at, String serves) {
        return interiors.getOrDefault(level.dimension(), Map.of()).getOrDefault(at, Set.of()).stream()
            .filter(cached -> cached.uses().contains(serves))
            .mapToInt(cached -> Math.max(0, cached.room().grade().tier)).max().orElse(0);
    }

    private static final class Survey {
        final ServerLevel level;
        final BlockPos anchor;
        final ArrayDeque<BlockPos> open = new ArrayDeque<>();
        final Set<BlockPos> seen = new HashSet<>();
        final Set<BlockPos> cells = new HashSet<>();
        final Set<BlockPos> beds = new HashSet<>();
        final Set<BlockPos> signs = new HashSet<>();
        final Set<BlockPos> attached = new HashSet<>();
        final Set<TagKey<Block>> furnishings = new HashSet<>();
        final Map<BlockPos, RoomUses.Use> anchors = new HashMap<>();
        boolean exposed, pending, lit = true, entrance, mixed;
        BlockPos door;
        List<Fields.Source> sources = List.of();

        Survey(ServerLevel level, BlockPos bed) {
            this.level = level;
            this.anchor = bed.immutable();
            open.add(anchor);
        }

        boolean step(int budget) {
            while (budget-- > 0 && !open.isEmpty()) {
                BlockPos at = open.removeFirst();
                if (!seen.add(at)) { continue; }
                if (!level.isLoaded(at) || !level.isLoaded(at.above(12))) { pending = true; open.clear(); break; }
                if (Math.abs(at.getX() - anchor.getX()) > 32 || Math.abs(at.getZ() - anchor.getZ()) > 32
                        || cells.size() >= 1024) { pending = true; open.clear(); break; }
                BlockState state = level.getBlockState(at);
                sign(at);
                if (state.getBlock() instanceof DoorBlock) {
                    Direction facing = state.getValue(DoorBlock.FACING);
                    if (!level.isLoaded(at.relative(facing)) || !level.isLoaded(at.relative(facing.getOpposite()))) {
                        pending = true;
                        open.clear();
                        break;
                    }
                    if (Footing.withFeetAt(level, at.relative(facing))
                            && Footing.withFeetAt(level, at.relative(facing.getOpposite()))) {
                        entrance = true;
                        door = at;
                    }
                    boundary(at);
                    continue;
                }
                collect(at, state);
                boolean furniture = furniture(state) || state.getBlock() instanceof BedBlock;
                if (furniture && Footing.nearlyFullHeight(state.getCollisionShape(level, at))) {
                    // Full-height furniture counts as room area but forms a boundary like a wall.
                    if (Footing.holdsAbove(level, at.below())) {
                        cells.add(at);
                        if (!roof(at)) {
                            exposed = true;
                            open.clear();
                            break;
                        }
                        BlockPos lightAt = at.above();
                        // A stacked cabinet shares a floor cell with its bottom block. Read the light above
                        // the stack, not inside the opaque upper cabinet.
                        while (lightAt.getY() - at.getY() < 3
                                && furniture(level.getBlockState(lightAt))
                                && Footing.nearlyFullHeight(level.getBlockState(lightAt).getCollisionShape(level, lightAt))) {
                            lightAt = lightAt.above();
                        }
                        if (level.getMaxLocalRawBrightness(lightAt) < 8) {
                            lit = false;
                        }
                    }
                    if (at.equals(anchor)) {
                        for (Direction side : Direction.Plane.HORIZONTAL) {
                            open.add(at.relative(side));
                        }
                    }
                    boundary(at);
                    continue;
                }
                if (!furniture && !state.getCollisionShape(level, at).isEmpty()) { boundary(at); continue; }
                if (!furniture && !level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()) {
                    boundary(at); continue;
                }
                if (!Footing.holdsAbove(level, at.below())) {
                    // An open stairwell is a boundary between floors; an opening to the outdoors has no roof.
                    if (!roof(at)) { exposed = true; open.clear(); break; }
                    continue;
                }
                cells.add(at);
                if (!roof(at)) { exposed = true; open.clear(); break; }
                if (level.getMaxLocalRawBrightness(at) < 8) { lit = false; }
                for (Direction side : Direction.Plane.HORIZONTAL) { open.add(at.relative(side)); }
            }
            return open.isEmpty();
        }

        boolean roof(BlockPos at) {
            for (int y = 1; y <= 12; y++) {
                BlockPos above = at.above(y);
                BlockState state = level.getBlockState(above);
                if (state.is(tag("lighting"))) { furnishings.add(tag("lighting")); }
                // Small fixtures and signs hang below the roof.
                boolean fixture = state.is(tag("lighting"))
                    && !Footing.nearlyFullHeight(state.getCollisionShape(level, above));
                boolean sign = level.getBlockEntity(above) instanceof SignBlockEntity;
                if (y >= 2 && !state.is(BlockTags.LEAVES) && !state.is(Blocks.BARRIER)
                        && !fixture && !sign
                        && !state.getCollisionShape(level, above).isEmpty()) { return true; }
                if (sign) { signs.add(above.immutable()); }
            }
            return false;
        }

        void sign(BlockPos at) {
            if (level.getBlockEntity(at) instanceof SignBlockEntity) { signs.add(at.immutable()); }
        }

        void boundary(BlockPos at) {
            for (int y = 0; y <= 2; y++) {
                BlockPos support = at.above(y);
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    BlockPos neighbour = support.relative(side);
                    if (!level.isLoaded(neighbour)) { continue; }
                    BlockState state = level.getBlockState(neighbour);
                    if (state.getBlock() instanceof WallSignBlock
                            && state.getValue(WallSignBlock.FACING) == side) {
                        attached.add(neighbour);
                    } else if (state.getBlock() instanceof WallHangingSignBlock
                            && state.getValue(WallHangingSignBlock.FACING).getAxis() != side.getAxis()) {
                        // Hanging signs attach along their crossbar, on either side of their facing.
                        attached.add(neighbour);
                    }
                }
            }
        }

        void collect(BlockPos at, BlockState state) {
            for (RoomUses.Use use : RoomUses.all()) {
                for (TagKey<Block> need : use.needs()) {
                    if (state.is(need)) {
                        furnishings.add(need);
                    }
                }
                if (state.is(use.anchor()) && (!(state.getBlock() instanceof BedBlock)
                        || state.getValue(BedBlock.PART) == BedPart.FOOT)) {
                    anchors.put(at, use);
                }
            }
            if (state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.FOOT) {
                beds.add(at);
            }
        }

        Cached result() {
            Set<RoomUses.Use> uses = Set.copyOf(anchors.values());
            RoomUses.Use primary = anchors.get(anchor);
            if (primary == null) {
                primary = uses.stream().findFirst().orElse(null);
            }
            RoomUses.Use own = primary;
            BlockPos offending = anchors.entrySet().stream().filter(entry -> !entry.getValue().equals(own))
                .map(Map.Entry::getKey).sorted().findFirst().orElse(null);
            mixed = uses.size() > 1;
            int completeness = primary == null ? 0 : primary.needs().isEmpty() ? 4
                : 4 * (int) primary.needs().stream().filter(furnishings::contains).count() / primary.needs().size();
            int area = cells.size() / Math.max(1, anchors.size());
            int spaciousness = area >= 12 ? 4 : area >= 9 ? 3 : area >= 6 ? 2 : area >= 4 ? 1 : 0;
            sources = Fields.roomSources(level, cells);
            int beauty = Fields.roomBeauty(level, cells, sources);
            beauty = Math.clamp(beauty, 0, 4);
            int tier = HousingRooms.grade(completeness, spaciousness, beauty, !pending && !exposed && lit && entrance, mixed);
            Grade grade = pending ? Grade.PENDING : Grade.ofTier(tier);
            String reason = pending ? "pending" : validityHint(!exposed, entrance, lit);
            if (mixed) {
                reason = "mixed";
            } else if (reason.equals("complete") && tier < 4) {
                reason = beauty <= completeness && beauty <= spaciousness ? "beauty"
                    : completeness <= spaciousness ? "furnishings" : "area";
            }
            Component use = Component.translatable("folkways.housing.use." + (primary == null ? "unknown" : primary.serves()));
            Component suggestion = Component.translatable("folkways.housing.reason." + reason);
            if (reason.equals("mixed") && offending != null) {
                suggestion = Component.translatable("folkways.housing.reason.mixed", level.getBlockState(offending).getBlock().getName());
            } else if (reason.equals("furnishings") && primary != null) {
                var missing = primary.needs().stream().filter(need -> !furnishings.contains(need)).findFirst().orElseThrow();
                Block block = BuiltInRegistries.BLOCK.getTag(missing).flatMap(tag -> tag.stream().findFirst())
                    .map(holder -> holder.value()).orElse(Blocks.AIR);
                int next = 4 * ((int) primary.needs().stream().filter(furnishings::contains).count() + 1) / primary.needs().size();
                suggestion = Component.translatable("folkways.housing.reason.furnishings", block.getName(), next,
                    Grade.ofTier(HousingRooms.grade(next, spaciousness, beauty, true, false)).title());
            } else if (reason.equals("area")) {
                int required = new int[]{4, 6, 9, 12}[spaciousness] * anchors.size() - cells.size();
                suggestion = Component.translatable("folkways.housing.reason.area", required, spaciousness + 1,
                    Grade.ofTier(HousingRooms.grade(completeness, spaciousness + 1, beauty, true, false)).title());
            } else if (reason.equals("beauty")) {
                var improvement = Fields.improvement(level, cells, sources, beauty);
                suggestion = Component.translatable("folkways.housing.reason.beauty", improvement.block().getName(),
                    improvement.score(), Grade.ofTier(HousingRooms.grade(completeness, spaciousness,
                        improvement.score(), true, false)).title());
            }
            Vec3 center = Vec3.ZERO;
            for (BlockPos at : cells) { center = center.add(Vec3.atCenterOf(at)); }
            center = cells.isEmpty() ? Vec3.atCenterOf(anchor) : center.scale(1.0 / cells.size());
            Room room = new Room(grade, cells.size(), beds.size(), furnishings.size(), lit, entrance,
                mixed, reason, completeness, spaciousness, beauty, offending, use, suggestion);
            return new Cached(room,
                anchor, Set.copyOf(beds), Set.copyOf(cells), Set.copyOf(signs), Set.copyOf(attached), center,
                level.getGameTime(), uses.stream().map(RoomUses.Use::serves).collect(Collectors.toSet()), door);
        }
    }

    private static TagKey<Block> tag(String category) {
        return TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("folkways_core", "housing/" + category));
    }

    private static boolean furniture(BlockState state) {
        return RoomUses.all().stream().anyMatch(use -> state.is(use.anchor())
            || use.needs().stream().anyMatch(state::is)) || Fields.decorative(state);
    }
}
