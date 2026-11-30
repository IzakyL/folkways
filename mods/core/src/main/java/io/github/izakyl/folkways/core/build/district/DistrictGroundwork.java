package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.GroundReadiness.Column;
import io.github.izakyl.folkways.core.build.district.GroundReadiness.Flaw;
import io.github.izakyl.folkways.core.build.Building;
import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.build.Footprints;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * What a groundwork district does to the ground it is painted over so that districts may be painted there: fell
 * the trees standing on it, clear away what lies on it, fill its water, and grade it so no cell steps two blocks to
 * a neighbour or stands alone above or below the ground about it. The plan is read afresh from the world each time
 * it is asked for and never kept. Which of it is done follows the kind's flags of the same names
 * ({@link #FELL}, {@link #CLEAR}, {@link #FILL}, {@link #LEVEL}), each on when the kind does not declare it.
 *
 * <p>Residents do the work through the zones a gameplay module puts down under {@link #zone} ids, one stage at a time;
 * in creative it is done at once ({@link #print}). Either way, once it is done the district is let go
 * ({@link Districts#prepared}).
 */
public final class DistrictGroundwork {

    public static final String FELL = "fell";
    public static final String CLEAR = "clear";
    public static final String FILL = "fill";
    public static final String LEVEL = "level";
    public static final String HAUL = "haul";

    /** How many times lone cells are evened and steps graded before what is left is left. */
    private static final int ROUNDS = 4;
    /** How far a tree felled at once reaches from its trunk, and how much of it there may be. */
    private static final int CROWN = 7;
    private static final int MOST_TREE = 4096;

    /** The work in the order residents do it, each stage under a zone of its own. */
    public enum Stage {
        FELL, CLEAR, FILL;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public record Settings(boolean fell, boolean clear, boolean fill, boolean level, boolean haul) {

        public static Settings of(DistrictKind kind, net.minecraft.nbt.CompoundTag knobs) {
            Chosen chosen = Chosen.load(kind.knobs(), knobs);
            Set<String> declared = new HashSet<>();
            kind.knobs().settings().forEach(setting -> declared.add(setting.key()));
            return new Settings(on(chosen, declared, FELL), on(chosen, declared, CLEAR), on(chosen, declared, FILL),
                on(chosen, declared, LEVEL), on(chosen, declared, HAUL));
        }

        private static boolean on(Chosen chosen, Set<String> declared, String key) {
            return !declared.contains(key) || chosen.flag(key);
        }
    }

    /**
     * The work the ground asks for now: the foot of each trunk to fell, the blocks to clear and those to fill, and
     * where a body stands on each column, which the felling and hauling are looked for around.
     */
    public record Plan(List<BlockPos> trunks, Set<BlockPos> clear, Set<BlockPos> fill, Map<Cell, Integer> feet) {

        public Plan {
            trunks = List.copyOf(trunks);
            clear = Set.copyOf(clear);
            fill = Set.copyOf(fill);
            feet = Map.copyOf(feet);
        }
    }

    // By the very list each colony's buildings were last read into, which stands until they change.
    private static final Map<List<Building>, Map<ServerLevel, Set<Long>>> BUILT = new java.util.IdentityHashMap<>();

    private DistrictGroundwork() {
    }

    public static boolean groundwork(DistrictKind kind) {
        return kind.layer() == DistrictKind.Layer.GROUNDWORK;
    }

    /** The zone a stage of a district's groundwork is worked under. */
    public static UUID zone(UUID district, Stage stage) {
        return UUID.nameUUIDFromBytes((district + ":groundwork:" + stage.key()).getBytes(StandardCharsets.UTF_8));
    }

    static void eraseZones(Colony colony, UUID district) {
        ColonyFront front = ColonyFront.of(colony);
        for (Stage stage : Stage.values()) {
            front.erase(zone(district, stage));
        }
    }

    /** What is wrong with each column of the area that is not ready, in loaded chunks. */
    public static Map<Cell, Flaw> flaws(ServerLevel level, Set<Cell> area) {
        return flaws(level, area, at -> false);
    }

    /**
     * What is wrong with each column of the area that is not ready, leaving out the columns something of the colony
     * stands on: a building or a street is what was meant to be there, not litter.
     */
    public static Map<Cell, Flaw> flaws(ServerLevel level, Set<Cell> area, Predicate<BlockPos> held) {
        return flaws(level, area, held, GroundReadiness.of(level, area::contains));
    }

    private static Map<Cell, Flaw> flaws(ServerLevel level, Set<Cell> area, Predicate<BlockPos> held,
            GroundReadiness all) {
        Set<Cell> open = new HashSet<>();
        area.forEach(cell -> {
            if (level.hasChunkAt(cell.x(), cell.z()) && !built(all, cell, held)) {
                open.add(cell);
            }
        });
        // What the colony built is neither told nor stepped against.
        GroundReadiness ground = all.within(open::contains);
        Map<Cell, Flaw> flaws = new LinkedHashMap<>();
        open.stream().sorted().forEach(cell -> ground.flaw(cell).ifPresent(flaw -> flaws.put(cell, flaw)));
        return flaws;
    }

    /** Whether the colony holds a block at or about the top of the column's ground. */
    private static boolean built(GroundReadiness ground, Cell cell, Predicate<BlockPos> held) {
        Column column = ground.column(cell);
        if (column.debris().stream().anyMatch(held)) {
            return true;
        }
        for (int y = column.ground() - 1; y <= column.ground() + 2; y++) {
            if (held.test(new BlockPos(cell.x(), y, cell.z()))) {
                return true;
            }
        }
        return false;
    }

    public static Plan plan(ServerLevel level, Set<Cell> area, Settings settings, Predicate<BlockPos> held) {
        GroundReadiness all = GroundReadiness.of(level, area::contains);
        Set<Cell> loaded = new HashSet<>();
        area.forEach(cell -> {
            if (level.hasChunkAt(cell.x(), cell.z()) && !built(all, cell, held)) {
                loaded.add(cell);
            }
        });
        // Ground the colony built on is left as it is, and graded around rather than to.
        GroundReadiness ground = all.within(loaded::contains);
        List<BlockPos> trunks = new ArrayList<>();
        Set<BlockPos> clear = new HashSet<>();
        Set<BlockPos> fill = new HashSet<>();
        Map<Cell, Integer> feet = new HashMap<>();
        Map<Cell, Integer> targets = settings.level() ? targets(ground, loaded) : Map.of();
        for (Cell cell : loaded.stream().sorted().toList()) {
            Column column = ground.column(cell);
            int height = column.ground();
            feet.put(cell, height);
            column.trunk().filter(trunk -> settings.fell()).ifPresent(trunks::add);
            // What felling leaves of a trunk, a stump or a beam with no crown, is dug out with the litter.
            column.trunk().filter(trunk -> settings.clear()).ifPresent(trunk -> {
                for (int dy = 0; dy <= 2 && GroundReadiness.wood(level.getBlockState(trunk.above(dy))); dy++) {
                    clear.add(trunk.above(dy));
                }
            });
            if (settings.clear()) {
                clear.addAll(column.debris());
            }
            if (settings.fill()) {
                fill.addAll(column.water());
            }
            boolean built = column.obstruction().filter(flaw -> flaw == Flaw.DEBRIS).isPresent()
                && column.debris().isEmpty();
            if (!settings.level() || built || !column.water().isEmpty()) {
                continue;
            }
            int target = targets.getOrDefault(cell, height);
            if (target < height && settings.clear()) {
                for (int y = target; y <= height; y++) {
                    BlockPos at = new BlockPos(cell.x(), y, cell.z());
                    if (!level.getBlockState(at).isAir()) {
                        clear.add(at);
                    }
                }
                // Cut down onto a cave or an overhang, the new ground is filled under until it stands on rock.
                BlockPos.MutableBlockPos under = new BlockPos.MutableBlockPos(cell.x(), target - 1, cell.z());
                for (int depth = 0; depth < GroundReadiness.MOST_WATER && settings.fill()
                        && !level.getBlockState(under).isSolidRender(level, under); depth++) {
                    fill.add(under.immutable());
                    under.move(0, -1, 0);
                }
            } else if (target > height && settings.fill()) {
                for (int y = height; y < target; y++) {
                    fill.add(new BlockPos(cell.x(), y, cell.z()));
                }
            }
        }
        clear.removeAll(fill);
        clear.removeIf(held);
        fill.removeIf(held);
        return new Plan(trunks, clear, fill, feet);
    }

    /**
     * The heights the ground is graded to: lone cells evened to the ground about them, then every step graded to
     * one block at most, as gently as the heights allow ({@link #graded}), until nothing is wrong or the rounds run
     * out.
     */
    static Map<Cell, Integer> targets(GroundReadiness ground, Set<Cell> area) {
        Map<Cell, Integer> heights = new HashMap<>();
        for (Cell cell : area) {
            Column column = ground.column(cell);
            heights.put(cell, column.ground());
        }
        for (int round = 0; round < ROUNDS; round++) {
            Map<Cell, Integer> evened = new HashMap<>(heights);
            Map<Cell, Integer> seen = heights;
            for (Cell cell : area) {
                if (ground.shape(cell, seen::get).filter(flaw -> flaw == Flaw.UNEVEN).isPresent()) {
                    List<Integer> around = Direction.Plane.HORIZONTAL.stream().map(cell::move)
                        .filter(seen::containsKey).map(seen::get).sorted().toList();
                    evened.put(cell, around.get(around.size() / 2));
                }
            }
            heights = graded(evened);
            Map<Cell, Integer> now = heights;
            if (area.stream().noneMatch(cell -> ground.shape(cell, now::get).isPresent())) {
                break;
            }
        }
        return heights;
    }

    /**
     * Heights no step of which is more than a block: halfway between the lowest the ground may stand at under the
     * heights about it and the highest it may stand at over them, so ground that already steps gently keeps its
     * height and a cliff becomes a slope cut as much as it is filled.
     */
    static Map<Cell, Integer> graded(Map<Cell, Integer> heights) {
        Map<Cell, Integer> low = envelope(heights, 1);
        Map<Cell, Integer> high = envelope(heights, -1);
        Map<Cell, Integer> graded = new HashMap<>();
        heights.keySet().forEach(cell -> graded.put(cell, Math.floorDiv(low.get(cell) + high.get(cell), 2)));
        return graded;
    }

    private record Reached(int value, Cell cell) {
    }

    /** For sign 1, the least of each height plus its distance; for -1, the greatest less its distance. */
    private static Map<Cell, Integer> envelope(Map<Cell, Integer> heights, int sign) {
        Map<Cell, Integer> best = new HashMap<>();
        PriorityQueue<Reached> queue = new PriorityQueue<>(java.util.Comparator.comparingInt(Reached::value));
        heights.forEach((cell, height) -> {
            best.put(cell, sign * height);
            queue.add(new Reached(sign * height, cell));
        });
        while (!queue.isEmpty()) {
            Reached next = queue.poll();
            if (next.value() != best.get(next.cell())) {
                continue;
            }
            for (Direction side : Direction.Plane.HORIZONTAL) {
                Cell beside = next.cell().move(side);
                Integer known = best.get(beside);
                if (known != null && next.value() + 1 < known) {
                    best.put(beside, next.value() + 1);
                    queue.add(new Reached(next.value() + 1, beside));
                }
            }
        }
        best.replaceAll((cell, value) -> sign * value);
        return best;
    }

    /**
     * Does the groundwork at once, as a creative player's paint is printed: fells the trees standing on the ground
     * whole, clears and fills what the plan says, then lets the district go for the ones under it.
     */
    static void print(ServerLevel level, Colony colony, District district, Consumer<String> report) {
        DistrictKind kind = DistrictKinds.find(district.kind()).orElseThrow();
        Settings settings = Settings.of(kind, district.knobs());
        Set<Cell> area = district.floorCells();
        Predicate<BlockPos> held = held(colony, level);
        if (settings.fell()) {
            Set<BlockPos> felled = new HashSet<>();
            for (BlockPos trunk : plan(level, area, settings, held).trunks()) {
                fell(level, held, trunk, felled);
            }
        }
        Plan plan = plan(level, area, settings, held);
        int flags = Block.UPDATE_CLIENTS;
        for (BlockPos at : plan.clear()) {
            if (!held.test(at)) {
                level.setBlock(at, Blocks.AIR.defaultBlockState(), flags);
            }
        }
        List<BlockPos> filling = plan.fill().stream().sorted(java.util.Comparator.comparingInt(BlockPos::getY))
            .toList();
        for (BlockPos at : filling) {
            if (!held.test(at)) {
                level.setBlock(at, Blocks.DIRT.defaultBlockState(), flags);
            }
        }
        Districts.prepared(colony, district.id());
    }

    /**
     * What of the ground the colony built on: the blocks it holds, and every column a building of it stands over, so
     * groundwork neither digs nor fills them and the tool does not tell them as litter.
     */
    public static Predicate<BlockPos> held(Colony colony, ServerLevel level) {
        List<Building> buildings = Buildings.all(colony);
        // Read once for each list of buildings the colony keeps: lots ask on every card refresh.
        if (!BUILT.containsKey(buildings) && BUILT.size() >= 16) {
            BUILT.clear();
        }
        Set<Long> columns = BUILT.computeIfAbsent(buildings, any -> new HashMap<>()).computeIfAbsent(level, any -> {
            Set<Long> found = new HashSet<>();
            for (Building building : buildings) {
                if (building.anchor().in(level)) {
                    building.cells().forEach(at -> found.add(ChunkPos.asLong(at.getX(), at.getZ())));
                }
            }
            return found;
        });
        return at -> {
            if (columns.contains(ChunkPos.asLong(at.getX(), at.getZ()))
                    || colony.claimAt(WorldPos.of(level, at)).isPresent()) {
                return true;
            }
            // A holding can name one part of a multi-block facility (for example, the foot of a bed).
            if (!level.isLoaded(at)) {
                return false;
            }
            var state = level.getBlockState(at);
            if (state.isAir()) {
                return false;
            }
            return Footprints.of(cell -> level.isLoaded(cell) ? level.getBlockState(cell) : Blocks.AIR.defaultBlockState(),
                at, state).cells().entrySet().stream()
                .anyMatch(part -> !part.getKey().equals(at) && level.isLoaded(part.getKey())
                    && level.getBlockState(part.getKey()).equals(part.getValue())
                    && colony.claimAt(WorldPos.of(level, part.getKey())).isPresent());
        };
    }

    private static void fell(ServerLevel level, Predicate<BlockPos> held, BlockPos trunk, Set<BlockPos> felled) {
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(trunk);
        Set<BlockPos> tree = new HashSet<>();
        while (!queue.isEmpty() && tree.size() < MOST_TREE) {
            BlockPos at = queue.poll();
            if (felled.contains(at) || !tree.add(at)) {
                continue;
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        BlockPos next = at.offset(dx, dy, dz);
                        if (next.getY() >= trunk.getY() && Math.abs(next.getX() - trunk.getX()) <= CROWN
                                && Math.abs(next.getZ() - trunk.getZ()) <= CROWN
                                && !tree.contains(next) && level.isLoaded(next)
                                && GroundReadiness.wood(level.getBlockState(next)) && !held.test(next)) {
                            queue.add(next);
                        }
                    }
                }
            }
        }
        for (BlockPos at : tree) {
            level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        felled.addAll(tree);
    }

    /** Whether a plan leaves anything for residents to do of a stage. */
    public static boolean asks(Plan plan, Stage stage) {
        return switch (stage) {
            case FELL -> !plan.trunks().isEmpty();
            case CLEAR -> !plan.clear().isEmpty();
            case FILL -> !plan.fill().isEmpty();
        };
    }
}
