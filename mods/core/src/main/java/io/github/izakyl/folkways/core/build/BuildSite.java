package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.colony.api.Claim;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.PackKeeps;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.inventory.api.InventorySnapshot;
import io.github.izakyl.folkways.core.item.api.Containers;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Before;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Pack;
import io.github.izakyl.folkways.core.resident.api.RefusalKind;
import io.github.izakyl.folkways.core.work.api.ActionHandle;
import io.github.izakyl.folkways.core.work.api.Amount;
import io.github.izakyl.folkways.core.work.api.Disposition;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.HoldingContext;
import io.github.izakyl.folkways.core.work.api.HoldingStep;
import io.github.izakyl.folkways.core.work.api.Joint;
import io.github.izakyl.folkways.core.work.api.Joints;
import io.github.izakyl.folkways.core.work.api.LaborRefusal;
import io.github.izakyl.folkways.core.work.api.Need;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.PreemptReason;
import io.github.izakyl.folkways.core.work.api.Readiness;
import io.github.izakyl.folkways.core.work.api.Recourse;
import io.github.izakyl.folkways.core.work.api.SoftPreempt;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.work.api.StructureCompat;
import io.github.izakyl.folkways.core.work.api.ToolUse;
import io.github.izakyl.folkways.core.work.api.WorkHolding;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.work.support.Leaves;
import io.github.izakyl.folkways.core.world.api.Interests;
import io.github.izakyl.folkways.core.facility.api.FacilityChanges;
import io.github.izakyl.folkways.core.world.api.Closures;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.Reach;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.FolkwaysConfig;
import io.github.izakyl.folkways.core.resident.api.Breathable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/**
 * One order's work, planned once and kept. The whole of what is left is laid out by {@link Layering} as pieces in the
 * order they go in. The colony is not asked for the pieces: it is asked for hands, each a turn on the site that one
 * worker goes into, bringing what a batch of the pieces needs, and stays in while the site has a piece for it. The
 * site hands the pieces out itself, to whoever is on it and holds what a piece takes, as each comes up and where
 * the ground as it stands then lets it be done from; so a piece never waits on work queued behind something else
 * in another worker's day. From then on it is heard: a piece done, or a block set in the site by anyone, meets its
 * cells, a cell met is met for good, and what that frees comes up. The order is built when every cell has been met
 * and every joint made. While it stands the shared ways are closed over the site; residents may relocate
 * between safe standing places inside it, and walk normally outside it.
 *
 * <p>A piece that ends undone comes up again as it was, the pieces after it waiting on it meanwhile, unless its
 * cells were met some other way. Nothing is looked at again on a clock.
 */
final class BuildSite {

    interface Asks {

        default Optional<Colony> colony() {
            return Optional.empty();
        }

        default boolean hasFacility(UUID order) {
            return false;
        }

        default Optional<List<ItemStack>> pack(Worker who) {
            return pack(who.resident().id());
        }

        default Optional<List<ItemStack>> pack(UUID worker) {
            InventorySnapshot.Resident resident = colony().map(one ->
                one.inventory().snapshot().residents().get(worker)).orElse(null);
            if (resident == null || resident.state() != InventorySnapshot.State.OBSERVED) {
                colony().ifPresent(one -> one.inventory().ensureObservedResident(worker));
                return Optional.empty();
            }
            return Optional.of(resident.pack().stream().map(slot -> slot.stackCopy()).toList());
        }

        void submit(ResourceKey<Level> dimension, Grown work, BiConsumer<UUID, Ending> ended);

        void withdraw(UUID node);
    }

    static final class Piece {

        private final Layering.Work work;
        private final UUID id = UUID.randomUUID();
        private final BuildAction action;
        private int tries;
        private boolean settled;
        // The node handed out for it while someone is at it, and when it may next be handed out after a hitch.
        @Nullable
        private UUID doing;
        private long restUntil = Long.MIN_VALUE;
        // The scaffold being raised to come to it by, while that is still to raise; whether one was looked for; and
        // how often the piece was done from further off than looks near, for the site's telling.
        @Nullable
        private UUID way;
        private boolean looked;
        private boolean stanceDirty;
        private int shortOf;

        Piece(Layering.Work work, BuildAction action) {
            this.work = work;
            this.action = action;
        }

        // Every cell the piece changes, which nobody stands in to do it.
        private Set<BlockPos> cells() {
            return work.step().map(step -> step.after().keySet()).orElse(Set.of());
        }

        Layering.Work work() {
            return work;
        }

        UUID id() {
            return id;
        }

        BuildAction action() {
            return action;
        }

        int tries() {
            return tries;
        }
    }

    private record Heard(UUID node, Ending how) {
    }

    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("folkways-labor");

    private static final int TOLD_TICKS = 600;

    // Before any time the game tells, and not so far before that the ticks since overflow.
    private static final long NEVER = Long.MIN_VALUE / 2;

    static final int MOST_TRIES = 5;

    // How deep the asked work runs: a piece is asked for once fewer than this many pieces still stand before it, one
    // waiting on the next.
    static final int DEPTH = 16;

    // How far past the work the shared ways are closed, including room for its working surfaces.
    private static final int CLOSED_MARGIN = 2;
    // A holding this near the work is taken for its own, not one the residents come from.
    private static final int HOME_MARGIN = 2;

    private static final int FAR = Integer.MAX_VALUE / 2;

    // How much work one turn is: so many ticks of it at most, its goods and what it leaves in so many cells of a
    // pack; and how the plan reckons the walking between them. A turn kept small is asked for goods the colony can
    // more readily find, and the work is spread over as many hands as come; one hand takes several in a row.
    private static final int TURN_TICKS = 600;
    private static final int MOST_CELLS = 6;
    private static final ItemSpec SCAFFOLDS = ItemSpec.of(BuiltInRegistries.ITEM.getKey(Blocks.SCAFFOLDING.asItem()));
    private static final int WALK_TICKS = 40;

    // How long a worker on the site waits for a piece to come up before it leaves, how long a piece that hit a
    // hitch rests before it is handed out again, and how long the site asks for nobody after a turn that came to
    // nothing.
    private static final int PATIENCE_TICKS = 300;
    private static final int REST_TICKS = 100;
    private static final int IDLE_TICKS = 200;

    // How often the site looks for pieces nobody can come to, how many it raises a way to at once, how tall such
    // a way may be, and how far over the ground cut off it looks for where to raise one.
    private static final int ACCESS_TICKS = 40;
    private static final int MOST_WAYS_AT_ONCE = 1;
    private static final int TALLEST_WAY = 32;
    private static final int MOST_CUT_OFF = 512;

    // Temporary access raised at runtime: its support column first, followed by any horizontal walkway.
    private record Raised(List<BlockPos> column) {

        BlockPos under() {
            return column.getFirst().below();
        }
    }

    private static final int SPARE_SPAN = 2;

    // How long the ground is taken as read before it is read again, once something in it has changed.
    private static final int GROUND_TICKS = 20;

    // When a worker looks close enough to stop walking. Movement and target changes have bounded
    // retries, but neither adds time to the operation clock.
    private static final int APPROACH_TICKS = 300;
    private static final int REPATH_TICKS = 40;
    private static final int MOST_PATHS = 6;

    // A piece with nowhere to stand this near under it has a scaffold raised beside it, looked for this far round
    // and this far down.
    private static final int WAY_ROUND = 2;
    private static final int WAY_DROP = 6;
    // Scaffolds stand sparsely: no new one is raised this near one standing or going up, whatever its height. They
    // are for the look of the work, and a worker does what one does not reach from wherever it has got to.
    private static final int WAY_APART = 10;
    private static final int MOST_LOOKED_AT = 24;

    private final UUID order;
    private final Asks asks;
    private final Emptying emptying;
    private final BuildTarget target;
    private final TemporaryScaffolds temporary;
    private final Set<BlockPos> latched = new LinkedHashSet<>();
    private final Map<UUID, Piece> live = new LinkedHashMap<>();
    private final Map<UUID, Piece> held = new LinkedHashMap<>();
    private final List<Integer> keyed = new ArrayList<>();
    private final Map<Integer, UUID> nodeOf = new HashMap<>();
    private final Map<Integer, Set<Integer>> waitsOn = new HashMap<>();
    private Runnable reopen = () -> { };
    private final Map<BlockPos, UUID> pieceAt = new HashMap<>();
    private final List<Joint> joints = new ArrayList<>();
    private final Set<Joint> joined = new LinkedHashSet<>();
    private Set<BlockPos> demolition = Set.of();
    private Map<BlockPos, BlockState> demolitionStates = Map.of();
    private final Map<BlockPos, BuildRefusal> refused = new LinkedHashMap<>();
    private final Set<BlockPos> told = new LinkedHashSet<>();
    private final Map<UUID, BlockWatch.Handle> stanceWatches = new HashMap<>();
    private final Map<UUID, BlockWatch.Handle> wayWatches = new HashMap<>();
    private final Map<UUID, BlockWatch.Handle> raiseWatches = new HashMap<>();
    private final Set<UUID> dirtyRaises = new HashSet<>();
    private long facilityRevision = -1;
    private boolean terrainChanged;
    private boolean ownershipChanged;
    private Set<BlockPos> wayReads;
    private final ConcurrentLinkedQueue<Heard> endings = new ConcurrentLinkedQueue<>();
    @Nullable
    private BlockWatch.Handle listening;
    @Nullable
    private ResourceKey<Level> dimension;
    private Optional<BuildOrderView> progress = Optional.empty();
    private boolean closed;
    // Pieces the plan did not lay out, a scaffold left over or a joint, are numbered down from here.
    private int spare;
    // The turns asked for and not ended yet, and when a turn that came to nothing ended.
    private final Map<UUID, Stay> stays = new LinkedHashMap<>();
    private long idleUntil = Long.MIN_VALUE;
    private boolean staffingPending;
    private boolean scaffoldsAllowed = true;
    private final List<Raised> raised = new ArrayList<>();
    private long accessAt = NEVER;
    private long toldAt = NEVER;
    @Nullable
    private ServerLevel standing;
    @Nullable
    private BlockPos accessOrigin;
    private Layering.Planning planning;
    private Layering.Plan planned;
    @Nullable
    private BoundingBox siteBounds;
    Carving.Cache cache = new Carving.Cache(() -> { });

    private final Map<Integer, Piece> openingNodes = new LinkedHashMap<>();
    private int openingIndex;
    private int openingPhase;

    void demolition(Set<BlockPos> cells) {
        demolition = Set.copyOf(cells);
    }

    void expectDemolition(Map<BlockPos, BlockState> expected) {
        demolitionStates = Map.copyOf(expected);
    }

    private boolean preserved(ServerLevel level, BlockPos cell) {
        BlockState expected = demolitionStates.get(cell);
        return expected != null && !expected.equals(level.getBlockState(cell));
    }

    BuildSite(UUID order, Asks asks, BuildTarget target, TemporaryScaffolds temporary) {
        this.order = order;
        this.asks = asks;
        this.emptying = new Emptying(order, asks);
        this.target = target;
        this.temporary = temporary;
    }

    void accessFrom(BlockPos origin) {
        accessOrigin = origin.immutable();
        temporary.accessFrom(target.cell(accessOrigin));
    }

    /** Infrastructure work on existing floors never needs temporary access structures. */
    void withoutScaffolds() {
        scaffoldsAllowed = false;
    }

    UUID order() {
        return order;
    }

    Map<ItemSpec, Long> owed() {
        return materialNeeds(false);
    }

    private Map<ItemSpec, Long> materialNeeds(boolean includeScaffolds) {
        Map<ItemSpec, Long> owed = new LinkedHashMap<>();
        List<Carving.Quote> carving = new ArrayList<>();
        for (Piece piece : Stream.concat(live.values().stream(), held.values().stream()).toList()) {
            if (piece.settled) {
                continue;
            }
            if (piece.action() instanceof CarveAction node) {
                carving.add(node.quotation());
            } else if (includeScaffolds || piece.work().kind() != Layering.Kind.SCAFFOLD) {
                piece.action().spec().needs().forEach(need -> owed.merge(need.spec(), need.count(), Long::sum));
            }
        }
        List<Need> carved = includeScaffolds ? Carving.funding(carving, cache) : Carving.combined(carving, cache);
        carved.forEach(need -> owed.merge(need.spec(), need.count(), Long::sum));
        Map<ItemSpec, Integer> stock = cache.stock();
        Map<ItemSpec, Integer> covered = new LinkedHashMap<>();
        owed.replaceAll((item, count) -> count - allocate(stock, item, count, covered));
        owed.values().removeIf(count -> count == 0);
        return owed;
    }

    private static int allocate(Map<ItemSpec, Integer> stock, ItemSpec spec, long count,
            Map<ItemSpec, Integer> drawn) {
        int total = 0;
        for (var entry : stock.entrySet()) {
            if (total == count) {
                break;
            }
            if (entry.getValue() > 0 && Goods.matches(Goods.display(entry.getKey()), spec)) {
                int used = (int) Math.min(count - total, entry.getValue());
                entry.setValue(entry.getValue() - used);
                drawn.merge(entry.getKey(), used, Integer::sum);
                total += used;
            }
        }
        return total;
    }

    private static boolean material(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof BlockItem && !stack.has(DataComponents.FOOD) && !stack.isDamageableItem();
    }

    private int cacheMaterial(ItemStack stack, Map<ItemSpec, Long> owed, int limit) {
        int stored = 0;
        for (var entry : owed.entrySet()) {
            if (stored == limit) {
                break;
            }
            if (entry.getValue() > 0 && Goods.matches(stack, entry.getKey())) {
                int count = cache.deposit(stack, (int) Math.min(limit - stored, entry.getValue()));
                entry.setValue(entry.getValue() - count);
                stored += count;
            }
        }
        return stored;
    }

    private Outcome.Done cacheDrops(Piece piece, Outcome.Done done) {
        piece.settled = true;
        if (closed || done.made().stream().noneMatch(BuildSite::material)) {
            return done;
        }
        Map<ItemSpec, Long> owed = materialNeeds(true);
        List<ItemStack> left = new ArrayList<>();
        for (ItemStack stack : done.made()) {
            int stored = material(stack) ? cacheMaterial(stack, owed, stack.getCount()) : 0;
            if (stored < stack.getCount()) {
                left.add(stack.copyWithCount(stack.getCount() - stored));
            }
        }
        return new Outcome.Done(done.noises(), left, done.xp(), done.unused());
    }

    BuildTarget target() {
        return target;
    }

    /**
     * Plans what is left and asks for all of it. {@code met} are the cells met before, kept as the realm has them;
     * every cell that holds what the target wants right now is met as well.
     */
    void start(ServerLevel level, Set<BlockPos> met) {
        start(level, met, Set.of());
    }

    void start(ServerLevel level, Set<BlockPos> met, Set<Joint> metJoints) {
        begin(level, met, metJoints);
        while (!advanceStart(level)) {
            // Tests and small synchronous callers finish the same staged opener.
        }
    }

    void begin(ServerLevel level, Set<BlockPos> met, Set<Joint> metJoints) {
        dimension = level.dimension();
        standing = level;
        listen(level);
        met.forEach(cell -> latched.add(cell.offset(target.storageOrigin())));
        for (Map.Entry<BlockPos, BlockState> cell : target.cells().entrySet()) {
            if (!latched.contains(cell.getKey()) && level.hasChunkAt(cell.getKey())
                && (target.satisfied(level, cell.getKey()) || preserved(level, cell.getKey()))) {
                latched.add(cell.getKey());
            }
        }
        latched.retainAll(target.cells().keySet());
        metJoints.forEach(joint -> joined.add(joint.moved(target.storageOrigin())));
        joined.retainAll(target.joints());
        planning = Layering.planning(level, target, latched, home());
    }

    /**
     * The height residents come to the site from: that of the colony's nearest other holding, beside the site rather
     * than in it. Nearest by ground distance alone, since its height is what is asked.
     */
    private OptionalInt home() {
        if (target.cells().isEmpty()) {
            return OptionalInt.empty();
        }
        // Holdings are kept as their realm has them; on a ship the height comes back to its storage.
        BlockPos min = null;
        BlockPos max = null;
        for (BlockPos stored : target.cells().keySet()) {
            BlockPos cell = target.cell(stored).cell();
            min = min == null ? cell : BlockPos.min(min, cell);
            max = max == null ? cell : BlockPos.max(max, cell);
        }
        BlockPos low = min.offset(-HOME_MARGIN, -HOME_MARGIN, -HOME_MARGIN);
        BlockPos high = max.offset(HOME_MARGIN, HOME_MARGIN, HOME_MARGIN);
        long best = Long.MAX_VALUE;
        OptionalInt height = OptionalInt.empty();
        for (Claim claim : asks.colony().map(Colony::claims).orElse(List.of())) {
            List<WorldPos> cells = claim.what().cells();
            if (cells.stream().anyMatch(at -> at.realm().equals(target.realm()) && inside(at.cell(), low, high))) {
                continue;
            }
            for (WorldPos at : cells) {
                if (!at.realm().equals(target.realm())) {
                    continue;
                }
                BlockPos cell = at.cell();
                long dx = Math.max(0, Math.max(min.getX() - cell.getX(), cell.getX() - max.getX()));
                long dz = Math.max(0, Math.max(min.getZ() - cell.getZ(), cell.getZ() - max.getZ()));
                if (dx * dx + dz * dz < best) {
                    best = dx * dx + dz * dz;
                    height = OptionalInt.of(cell.getY() + target.storageOrigin().getY());
                }
            }
        }
        return height;
    }

    private static boolean inside(BlockPos cell, BlockPos low, BlockPos high) {
        return cell.getX() >= low.getX() && cell.getX() <= high.getX() && cell.getY() >= low.getY()
            && cell.getY() <= high.getY() && cell.getZ() >= low.getZ() && cell.getZ() <= high.getZ();
    }

    String startingStage() {
        return planned == null ? planning.stage() : "nodes:" + openingPhase + ":" + openingIndex;
    }

    boolean advanceStart(ServerLevel level) {
        if (!told.isEmpty()) {
            boolean replan = told.stream().anyMatch(cell -> !latched.contains(cell));
            for (BlockPos cell : told) {
                if (level.isLoaded(cell) && (target.satisfied(level, cell) || preserved(level, cell))) {
                    latched.add(cell);
                }
            }
            told.clear();
            if (replan) {
                // Nothing has been submitted yet; discard the staging graph rather than publish work quoted from
                // a world that has changed since its first read.
                reopen.run();
                reopen = () -> { };
                held.clear();
                openingNodes.clear();
                keyed.clear();
                nodeOf.clear();
                waitsOn.clear();
                pieceAt.clear();
                joints.clear();
                refused.clear();
                openingPhase = 0;
                openingIndex = 0;
                planned = null;
                planning = Layering.planning(level, target, latched, home());
            }
        }
        if (planned == null) {
            if (!planning.advance()) {
                return false;
            }
            planned = planning.result();
            refused.putAll(planned.refused());
            return false;
        }
        Layering.Plan plan = planned;
        Map<Integer, Piece> nodes = openingNodes;
        if (openingPhase == 0) {
            long until = System.nanoTime() + 8_000_000L;
            while (openingIndex < plan.works().size() && System.nanoTime() < until) {
                Layering.Work work = plan.works().get(openingIndex++);
                if (work.kind() == Layering.Kind.JOIN) {
                    work.joint().filter(joint -> !joined.contains(joint)).ifPresent(joints::add);
                    continue;
                }
                Optional<Stances> footings = Stances.of(level, work.stances());
                Step step = work.step().orElseThrow();
                // Where the plan would have a body stand is only where the piece is reckoned from: it is done from
                // wherever near it the worker has come to.
                if (footings.isEmpty()) {
                    footings = Optional.of(Stances.at(level, work.focus()));
                }
                if (footings.isEmpty()) {
                    step.after().keySet().forEach(cell -> refused.put(cell, BuildRefusal.NO_STANCE));
                    continue;
                }
                Piece piece = new Piece(work, action(level, step, footings.get()));
                nodes.put(work.id(), piece);
                held.put(piece.id(), piece);
                keyed.add(work.id());
                nodeOf.put(work.id(), piece.id());
                step.after().keySet().stream().filter(target.cells()::containsKey)
                    .forEach(cell -> pieceAt.put(cell, piece.id()));
            }
            if (openingIndex < plan.works().size()) {
                return false;
            }
            plan.after().forEach((id, befores) -> {
                if (nodes.containsKey(id)) {
                    for (int before : befores) {
                        if (nodes.containsKey(before)) {
                            waitsOn.computeIfAbsent(id, key -> new LinkedHashSet<>()).add(before);
                        }
                    }
                }
            });
            openingPhase++;
            return false;
        }
        if (openingPhase == 1) {
            closeOff(level);
            openingPhase++;
            return false;
        }
        release();
        lowerSpare(level);
        joinWhatIsLaid(level);
        planning = null;
        planned = null;
        openingNodes.clear();
        return true;
    }

    // The shared ways are closed over the site and a little past it while it stands. Residents use ordinary
    // travel outside it and may relocate inside it; the changing work does not become a route through the shared graph.
    private void closeOff(ServerLevel level) {
        if (!(target.realm() instanceof Realm.Dimension) || target.cells().isEmpty()) {
            return;
        }
        BlockPos min = null;
        BlockPos max = null;
        for (BlockPos cell : target.cells().keySet()) {
            min = min == null ? cell : BlockPos.min(min, cell);
            max = max == null ? cell : BlockPos.max(max, cell);
        }
        siteBounds = BoundingBox.fromCorners(min, max).inflatedBy(CLOSED_MARGIN);
        reopen = Closures.close(level, this, siteBounds);
    }

    /**
     * Brings up every piece held back that fewer than {@link #DEPTH} pieces still stand before, one waiting on the
     * next: hands are asked for only so far ahead. A failed cell is reported locally and does not hold the rest of the
     * site forever.
     */
    private void release() {
        if (held.isEmpty() || closed) {
            return;
        }
        Map<Integer, Integer> depth = new HashMap<>();
        List<Integer> going = new ArrayList<>();
        for (int id : keyed) {
            if (held.containsKey(nodeOf.get(id)) && depth(id, depth) < DEPTH) {
                going.add(id);
            }
        }
        if (going.isEmpty()) {
            return;
        }
        for (int id : going) {
            UUID node = nodeOf.get(id);
            live.put(node, held.remove(node));
        }
        staff();
    }

    // One worker's stay on the site, as the colony is asked for it: come to where its first piece is done, bringing
    // what a
    // batch of the pieces up takes, and stayed in while the site has a piece for the worker. The goods are for
    // whichever pieces they suit, not for the batch they were counted from.
    private final class Stay implements Node {

        private final NodeSpec spec;
        private final Set<UUID> batch;
        private final Map<ItemSpec, Long> brought = new LinkedHashMap<>();
        private final UUID first;
        private boolean positionsDirty;
        private long recheckPositionsAt;
        private boolean approachFailed;
        private int did;
        private boolean retired;
        private boolean refunded;
        private boolean released;

        Stay(ServerLevel level, List<Piece> batch, Stances positions) {
            Set<UUID> ids = new LinkedHashSet<>();
            Map<ItemSpec, Long> goods = new LinkedHashMap<>();
            List<Amount> left = new ArrayList<>();
            List<ToolUse> tools = new ArrayList<>();
            int ticks = WALK_TICKS;
            List<Carving.Quote> carving = new ArrayList<>();
            for (Piece piece : batch) {
                ids.add(piece.id());
                BuildAction.Spec one = piece.action().spec();
                if (piece.action() instanceof CarveAction node) {
                    carving.add(node.quotation());
                } else {
                    one.needs().forEach(need -> goods.merge(need.spec(), need.count(), Long::sum));
                }
                left.addAll(one.leaves());
                one.tools().stream().filter(use -> !tools.contains(use)).forEach(tools::add);
                ticks += one.estimate();
            }
            // Never fund a turn with excavation that has not happened yet.
            Carving.funding(carving, cache).forEach(need -> goods.merge(need.spec(), need.count(), Long::sum));
            this.batch = ids;
            int reserve = batch.stream().anyMatch(piece -> piece.work().id() >= 0) ? accessReserve(level,
                positions) : 0;
            if (reserve > 0) {
                goods.merge(SCAFFOLDS, (long) reserve, Math::max);
            }
            List<Need> needs = new ArrayList<>();
            // Brought in the pack: the pieces are done all over the site, not beside a store at its edge.
            UUID id = UUID.randomUUID();
            Map<ItemSpec, Integer> available = cache.available(id, true);
            Map<ItemSpec, Integer> reserved = new LinkedHashMap<>();
            goods.forEach((item, count) -> {
                long leftToBring = count - allocate(available, item, count, reserved);
                if (leftToBring > 0) {
                    needs.add(new Need(item, leftToBring, true));
                }
            });
            cache.reserve(id, reserved);
            needs.forEach(need -> brought.put(need.spec(), need.count()));
            Piece first = batch.getFirst();
            this.first = first.id();
            first.stanceDirty = false;
            positionsDirty = false;
            recheckPositionsAt = level.getGameTime() + GROUND_TICKS;
            this.spec = NodeSpec.of(id, BuildContent.ID,
                    new WorkSite.AtBlock(target.cell(first.work().focus())), positions, new Workload.Custom())
                .needs(needs)
                .leaves(Leaves.merged(left))
                .tools(tools)
                .vocation(BuildContent.trade())
                .estimate(ticks)
                .doing(first.action().spec().doing())
                .done();
        }

        @Override
        public NodeSpec spec() {
            return spec;
        }

        @Override
        public Readiness readiness(ServerLevel level) {
            return Readiness.of(!closed && !retired);
        }

        @Override
        public boolean arrived(ServerLevel level, Body body, Stances positions, boolean atStance) {
            if (!FolkwaysConfig.simpleConstruction()) {
                return atStance;
            }
            return Breathable.canStay(body.mob(), body.mob().blockPosition())
                && (atStance || Closures.in(level).stream().anyMatch(site -> site.holds(body.mob().blockPosition())
                    && positions.cells().stream().anyMatch(site::holds)));
        }

        @Override
        public WorkHolding acquire(HoldingContext context) {
            return new StayHolding(this);
        }

        @Override
        public Outcome commit(ServerLevel level, Worker who) {
            return Outcome.done();
        }

        @Override
        public void released(ServerLevel level, Worker who, Ending how) {
            if (!released) {
                released = true;
                if (!closed && onSite(level, who.body())) {
                    deposit(who);
                }
            }
            ScaffoldAction.releaseReturn(who.body(), temporary);
            who.body().getNavigation().stop();
            finish(how);
        }

        private boolean onSite(ServerLevel level, Mob body) {
            return body.level() == level && (spec.stances().cells().contains(WorldPos.of(level, body.blockPosition()))
                || siteBounds != null && siteBounds.isInside(body.blockPosition()))
                && (!FolkwaysConfig.simpleConstruction() || Breathable.canStay(body, body.blockPosition()));
        }

        private void deposit(Worker who) {
            Container pack = who.pack();
            // What the resident keeps for themselves stays with them, whatever this turn brought.
            List<Amount> keeps = new ArrayList<>(asks.colony().flatMap(colony -> Bodies.of(who.body())
                .map(body -> PackKeeps.of(colony, body))).orElse(List.of()));
            List<ItemStack> cargo = new ArrayList<>();
            for (int slot = 0; slot < pack.getContainerSize(); slot++) {
                ItemStack stack = pack.getItem(slot).copy();
                for (int at = 0; at < keeps.size() && !stack.isEmpty(); at++) {
                    Amount kept = keeps.get(at);
                    if (kept.count() > 0 && Goods.matches(stack, kept.spec())) {
                        int spared = (int) Math.min(stack.getCount(), kept.count());
                        stack.shrink(spared);
                        keeps.set(at, new Amount(kept.spec(), kept.count() - spared));
                    }
                }
                if (!stack.isEmpty()) {
                    cargo.add(stack);
                }
            }
            if (brought.isEmpty() || cargo.stream().noneMatch(BuildSite::material)) {
                return;
            }
            Map<ItemSpec, Long> eligible = new LinkedHashMap<>(brought);
            Map<ItemSpec, Long> owed = materialNeeds(true);
            boolean changed = false;
            for (ItemStack stack : cargo) {
                if (!material(stack)) {
                    continue;
                }
                int stored = cacheMaterial(stack, owed, allocateCargo(eligible, stack));
                if (stored == 0) {
                    continue;
                }
                int left = stored;
                for (int slot = pack.getContainerSize() - 1; slot >= 0 && left > 0; slot--) {
                    ItemStack held = pack.getItem(slot);
                    if (ItemStack.isSameItemSameComponents(held, stack)) {
                        left -= pack.removeItem(slot, Math.min(held.getCount(), left)).getCount();
                    }
                }
                changed = true;
            }
            if (changed) {
                pack.setChanged();
            }
        }

        private int allocateCargo(Map<ItemSpec, Long> eligible, ItemStack stack) {
            int count = 0;
            for (var entry : eligible.entrySet()) {
                if (Goods.matches(stack, entry.getKey())) {
                    int matched = (int) Math.min(stack.getCount() - count, entry.getValue());
                    entry.setValue(entry.getValue() - matched);
                    count += matched;
                }
            }
            return count;
        }

        @Override
        public void ended(ServerLevel level, Ending how) {
            finish(how);
        }

        private void finish(Ending how) {
            if (!retired) {
                retired = true;
                endings.add(new Heard(id(), how));
                if (!closed && (how instanceof Ending.Dropped || how instanceof Ending.Revoked)) {
                    // Withdraw while the colony still has the submission, before the next site tick
                    // refunds the retired turn.
                    asks.withdraw(id());
                }
            }
        }

        // A turn nobody could come to the site for is asked for again in a while: the site stands where it does.
        @Override
        public Recourse failing(ServerLevel level, RefusalKind why) {
            if (why == LaborRefusal.NO_WAY_THERE) {
                approachFailed = true;
                positionsDirty = true;
            }
            return Recourse.FAIL;
        }
    }

    private enum Turn {
        WORK, WAIT, LEAVE
    }

    private final class StayHolding implements WorkHolding {
        private final Stay stay;
        private long waitingSince = Long.MIN_VALUE;
        @Nullable
        private Piece piece;
        @Nullable
        private BuildAction operation;
        @Nullable
        private ActionHandle action;
        @Nullable
        private Piece toward;
        private long towardSince;
        private long repathAt;
        private long progressAt;
        @Nullable
        private Vec3 progressFrom;
        @Nullable
        private BlockPos aim;
        @Nullable
        private BlockPos last;
        @Nullable
        private Path walking;
        private boolean closing;
        private boolean released;

        StayHolding(Stay stay) {
            this.stay = stay;
        }

        @Override
        public HoldingStep tick(HoldingContext context) {
            if (closing || released) {
                HoldingStep step = action == null ? new HoldingStep.Yielded() : action.tick(context);
                stopMoving(context);
                return step;
            }
            if (closed || stay.retired) {
                return done(context);
            }
            tickApproach(this, context.level(), context.worker().body());
            present(this, context.worker().body());
            if (action == null) {
                Turn turn = hand(this, context.level(), context.worker());
                if (turn == Turn.LEAVE) {
                    return done(context);
                }
                if (turn == Turn.WAIT) {
                    return new HoldingStep.Running();
                }
                action = context.action(context.worker().placement().draws().isEmpty()
                    ? operation : new BuildAction.FromPack(operation));
                tickApproach(this, context.level(), context.worker().body());
            }
            if (!operation.ready(context.level())) {
                return new HoldingStep.Running();
            }
            HoldingStep step = action.tick(context);
            if (step instanceof HoldingStep.Done || step instanceof HoldingStep.Failed) {
                action.reportEffort(context.body());
                Ending how = step instanceof HoldingStep.Failed failed
                    ? new Ending.Failed(stay.id(), failed.why()) : Ending.DONE;
                ended(context.level(), how);
            }
            return new HoldingStep.Running();
        }

        private void ended(ServerLevel level, Ending how) {
            if (piece == null) {
                return;
            }
            if (how instanceof Ending.Done) {
                stay.did++;
                if (lowering(piece)) {
                    stopApproach(this);
                }
            }
            endings.add(new Heard(piece.id(), how));
            piece = null;
            operation = null;
            action = null;
        }

        private HoldingStep done(HoldingContext context) {
            if (action != null) {
                action.hardRelease(context, Disposition.END, PreemptReason.OTHER);
            }
            stopMoving(context);
            return new HoldingStep.Done();
        }

        private void stopMoving(HoldingContext context) {
            Mob body = context.worker().body();
            ScaffoldAction.releaseReturn(body, temporary);
            body.getNavigation().stop();
            walking = null;
            context.body().clearDoing();
            context.body().clearHandPresentation();
        }

        @Override
        public void requestSoftPreempt(HoldingContext context, SoftPreempt request) {
            closing = true;
            if (action != null) {
                action.requestSoftPreempt(context, request);
            }
        }

        @Override
        public void hardRelease(HoldingContext context, Disposition result, PreemptReason reason) {
            if (released) {
                return;
            }
            released = true;
            if (action != null) {
                action.hardRelease(context, result, reason);
            }
            stopMoving(context);
        }

        @Override
        public void suspended(HoldingContext context, PreemptReason reason) {
        }

        @Override
        public void resumed(HoldingContext context) {
            closing = false;
            released = false;
            waitingSince = Long.MIN_VALUE;
            towardSince = context.level().getGameTime();
            repathAt = 0;
            if (action != null) {
                action.resumed(context);
            }
        }
    }

    private boolean retained(Stay stay) {
        return asks.colony().map(colony -> colony.isHeld(stay.id()) || colony.isSuspended(stay.id()))
            .orElse(false);
    }

    private boolean entered(Stay stay) {
        return asks.colony().map(colony -> colony.isSuspended(stay.id())
            || colony.isHeld(stay.id()) && !colony.isApproaching(stay.id())).orElse(false);
    }

    private Optional<Stances> positions(ServerLevel level, Piece piece) {
        Set<BlockPos> reads = new HashSet<>();
        java.util.function.Predicate<BlockPos> stands = feet -> {
            reads.add(feet.immutable());
            reads.add(feet.above());
            reads.add(feet.below());
            return SiteApproach.stands(level, feet, piece.cells());
        };
        List<BlockPos> current = SiteApproach.stances(level, piece.work().focus(), piece.cells(),
            piece.work().stances(), stands);
        if (current.isEmpty()) {
            current = piece.work().stances().stream().filter(stands).toList();
        }
        if (current.isEmpty()) {
            current = SiteApproach.below(piece.work().focus(), stands);
        }
        watch(stanceWatches, piece.id(), level, reads, geometryInterest(), () -> {
            terrainChanged = true;
            piece.stanceDirty = true;
        });
        return Stances.of(level, current);
    }

    // A hand descending into excavated air must bring its temporary access materials before the descent;
    // fetching them after the surrounding walls close would itself require that same access column.
    private int accessReserve(ServerLevel level, Stances positions) {
        if (FolkwaysConfig.simpleConstruction()) {
            return 0;
        }
        int arrival = positions.cells().stream().filter(feet -> feet.in(level))
            .mapToInt(feet -> feet.block(level).getY()).max().orElse(Integer.MIN_VALUE);
        int bottom = target.cells().entrySet().stream().filter(entry -> entry.getValue().isAir())
            .mapToInt(entry -> entry.getKey().getY()).min().orElse(arrival);
        boolean upperStructure = target.cells().entrySet().stream()
            .anyMatch(entry -> !entry.getValue().isAir() && entry.getKey().getY() >= arrival - 1);
        int depth = arrival - bottom;
        return upperStructure && depth >= 3 ? Math.min(TALLEST_WAY, depth + 1) : 0;
    }

    // A turn not yet entered can outlive the floor it was sent to. Geometry changes or an actual native approach
    // failure prompt reconsideration; material shortages and unchanged failed destinations keep ordinary retries.
    private boolean refreshPositions(ServerLevel level) {
        boolean changed = false;
        for (Stay stay : List.copyOf(stays.values())) {
            if (entered(stay) || level.getGameTime() < stay.recheckPositionsAt) {
                continue;
            }
            Piece first = stay.batch.stream().map(live::get).filter(java.util.Objects::nonNull).findFirst()
                .orElse(null);
            if (first == null || !stay.positionsDirty && !first.stanceDirty && stay.first.equals(first.id())) {
                continue;
            }
            stay.positionsDirty = false;
            first.stanceDirty = false;
            stay.recheckPositionsAt = level.getGameTime() + GROUND_TICKS;
            if (stay.first.equals(first.id())) {
                boolean usable = stay.spec().stances().cells().stream()
                    .anyMatch(feet -> feet.in(level) && SiteApproach.stands(level, feet.block(level), first.cells()));
                if (usable && (!stay.approachFailed || positions(level, first)
                        .filter(stay.spec().stances()::equals).isPresent())) {
                    continue;
                }
            }
            stay.finish(Ending.REVOKED);
            changed = true;
        }
        return changed;
    }

    /**
     * Asks for hands: a turn for each piece up that nobody is bringing the goods for, which brings them for that
     * piece and for the pieces that come up behind it as it is done, so far as one pack and one turn's time hold. So
     * whoever comes
     * finds its work up, or brings it up itself, and nobody stands on the site holding goods for work that waits
     * on someone else. A turn ended, or a piece nobody on the site can do, is asked for again here.
     */
    private void staff() {
        ServerLevel level = standing;
        if (closed || level == null) {
            return;
        }
        if (level.getGameTime() < idleUntil) {
            staffingPending = true;
            return;
        }
        // New inventory or geometry can arrive after an earlier staffing pass in the same tick.
        staffingPending = false;
        // A turn nothing is left for is called off while its worker is still on the way; one whose worker is here
        // ends when that one has done what it holds the goods for. Hands are asked for everything that is up, as
        // many as that takes: how many come is for the colony to say.
        for (Stay stay : List.copyOf(stays.values())) {
            stay.batch.removeIf(id -> !live.containsKey(id));
            if (stay.batch.isEmpty() && !retained(stay)) {
                stay.finish(Ending.REVOKED);
            }
        }
        Set<UUID> spoken = new HashSet<>();
        stays.values().forEach(stay -> spoken.addAll(stay.batch));
        // Each piece not spoken for, by what it still waits on, and what waits on each.
        Map<UUID, Set<UUID>> waits = new HashMap<>();
        Map<UUID, List<Piece>> after = new HashMap<>();
        List<Piece> seeds = new ArrayList<>();
        for (Piece piece : live.values()) {
            UUID id = piece.id();
            if (spoken.contains(id) || piece.work().step().isEmpty()) {
                continue;
            }
            Set<UUID> before = before(piece);
            waits.put(id, before);
            before.forEach(first -> after.computeIfAbsent(first, key -> new ArrayList<>()).add(piece));
            if (before.isEmpty()) {
                seeds.add(piece);
            }
        }
        // A way to raise comes first: other work waits on it, whatever order it came up in.
        seeds.sort(Comparator.comparingInt(piece -> piece.work().id() < 0 ? 0 : 1));
        Set<UUID> taken = new HashSet<>();
        long until = System.nanoTime() + 8_000_000L;
        for (Piece seed : seeds) {
            if (System.nanoTime() >= until) {
                staffingPending = true;
                break;
            }
            if (!taken.add(seed.id()) || !up(seed)) {
                continue;
            }
            Optional<Stances> positions = positions(level, seed);
            if (positions.isEmpty()) {
                continue;
            }
            List<Piece> batch = new ArrayList<>(List.of(seed));
            Set<UUID> ids = new HashSet<>(Set.of(seed.id()));
            Load load = new Load(seed, seed.work().id() >= 0 ? accessReserve(level, positions.get()) : 0);
            // What comes up behind the piece first, then more of what is up at once that takes the same goods, a
            // floor to lay or a face to clear: never another kind of goods, which the colony may be short of.
            for (int at = 0; at < batch.size(); at++) {
                for (Piece next : after.getOrDefault(batch.get(at).id(), List.of())) {
                    UUID id = next.id();
                    if (taken.contains(id) || !ids.containsAll(waits.get(id)) || !load.takes(next, false)) {
                        continue;
                    }
                    taken.add(id);
                    ids.add(id);
                    batch.add(next);
                }
            }
            for (Piece more : seeds) {
                if (System.nanoTime() >= until) {
                    staffingPending = true;
                    break;
                }
                if (more.work().id() < 0 || taken.contains(more.id()) || !up(more) || !load.takes(more, true)) {
                    continue;
                }
                taken.add(more.id());
                batch.add(more);
            }
            Stay stay = new Stay(level, batch, positions.get());
            stays.put(stay.id(), stay);
            Grown work = Grown.of(stay);
            if (asks.hasFacility(order)) {
                work = work.atFacility(order);
            }
            asks.submit(dimension, work, this::ended);
        }
    }

    // What one turn takes on as it is batched: its goods, what its work leaves, and how long the work is.
    private static final class Load {

        private final Map<ItemSpec, Long> goods = new LinkedHashMap<>();
        private List<Amount> left = List.of();
        private long ticks;
        private final int reserve;

        Load(Piece first, int reserve) {
            this.reserve = reserve;
            add(first);
        }

        // Takes the piece on when the turn stays within its time and its pack, and, {@code alike}, when the piece
        // takes no goods the turn does not take already.
        boolean takes(Piece piece, boolean alike) {
            BuildAction.Spec spec = piece.action().spec();
            if (ticks + spec.estimate() > TURN_TICKS
                || alike && spec.needs().stream().anyMatch(need -> !goods.containsKey(need.spec()))) {
                return false;
            }
            Map<ItemSpec, Long> with = new LinkedHashMap<>(goods);
            spec.needs().forEach(need -> with.merge(need.spec(), need.count(), Long::sum));
            if (reserve > 0) {
                with.merge(SCAFFOLDS, (long) reserve, Math::max);
            }
            if (cells(with) + Leaves.cells(withLeaves(left, piece)) > MOST_CELLS) {
                return false;
            }
            add(piece);
            return true;
        }

        private void add(Piece piece) {
            BuildAction.Spec spec = piece.action().spec();
            spec.needs().forEach(need -> goods.merge(need.spec(), need.count(), Long::sum));
            left = withLeaves(left, piece);
            ticks += spec.estimate();
        }
    }

    private static List<Amount> withLeaves(List<Amount> left, Piece piece) {
        List<Amount> with = new ArrayList<>(left);
        with.addAll(piece.action().spec().leaves());
        return Leaves.merged(with);
    }

    private static int cells(Map<ItemSpec, Long> goods) {
        int cells = 0;
        for (long count : goods.values()) {
            cells += (int) ((count + 63) / 64);
        }
        return cells;
    }

    /**
     * The dependency frontier says what may be done; each hand chooses a nearby piece it has the goods for.
     * Movement continues beside the fixed work clock; a route or a prettier order never delays an operation.
     */
    private Turn hand(StayHolding stay, ServerLevel level, Worker who) {
        long now = level.getGameTime();
        Mob body = who.body();
        // A worker must reach a breathable stance before beginning remote site work.
        if (FolkwaysConfig.simpleConstruction() && !Breathable.canStay(body, body.blockPosition())) {
            return Turn.WAIT;
        }
        boolean coming = false;
        boolean full = false;
        boolean unknown = false;
        List<Piece> choices = new ArrayList<>();
        Map<Piece, Map<ItemSpec, Integer>> draws = new HashMap<>();
        for (Piece piece : live.values()) {
            if (piece.doing != null || piece.work().step().isEmpty()) {
                continue;
            }
            Optional<Boolean> hasGoods = supplied(who, piece);
            if (hasGoods.isEmpty()) {
                unknown = true;
                continue;
            }
            if (!hasGoods.get()) {
                Map<ItemSpec, Integer> draw = cachedDraw(stay.stay, who.pack(), piece);
                if (draw.isEmpty()) {
                    continue;
                }
                draws.put(piece, draw);
            }
            Optional<Boolean> room = roomFor(who, piece);
            if (room.isEmpty()) {
                unknown = true;
                continue;
            }
            if (!room.get()) {
                full = true;
                continue;
            }
            if (!up(piece) || now < piece.restUntil) {
                coming = true;
                continue;
            }
            choices.add(piece);
        }
        // Distance keeps a worker on one patch. The previous piece breaks ties in favour of a continuous run,
        // while each claimed piece disappears from the other hands' choices.
        choices.sort(Comparator.comparingInt((Piece piece) ->
                piece.work().step().orElseThrow().kind() == BuildJob.Kind.RAISE ? 0 : 1)
            .thenComparingDouble(piece -> score(stay, body, piece))
            .thenComparingLong(piece -> piece.work().key()).thenComparingInt(piece -> piece.work().id()));
        if (!choices.isEmpty()) {
            Piece chosen = choices.getFirst();
            draws.getOrDefault(chosen, Map.of()).forEach((item, count) -> {
                ItemStack stack = Goods.display(item).copyWithCount(count);
                int moved = count - Containers.insert(who.pack(), stack).getCount();
                if (moved > 0) {
                    cache.take(stay.stay.id(), item, moved);
                    stay.stay.brought.merge(item, (long) moved, Long::sum);
                }
            });
            chosen.doing = stay.stay.id();
            stay.waitingSince = Long.MIN_VALUE;
            // Walking dresses the work; it never gates the next operation. Keep a destination long enough to
            // reach it instead of resetting the walk for every block laid on the way there.
            if (FolkwaysConfig.simpleConstruction()) {
                stay.toward = chosen;
            } else if (stay.toward == null || stay.aim == null
                || !SiteApproach.stands(level, stay.aim, chosen.cells())
                || !Breathable.canStay(body, stay.aim)
                || !Reach.withinReach(stay.aim, chosen.work().focus())
                || Math.abs(chosen.work().focus().getY() - stay.toward.work().focus().getY()) > 1
                || now - stay.towardSince >= APPROACH_TICKS || lowering(chosen)) {
                stay.toward = chosen;
                stay.towardSince = now;
                approach(stay, level, body, chosen);
            }
            stay.last = chosen.work().focus();
            stay.piece = chosen;
            stay.operation = action(level, chosen.work().step().orElseThrow(), Stances.WHEREVER)
                .settling(done -> cacheDrops(chosen, done));
            present(stay, body);
            return Turn.WORK;
        }
        if (unknown) {
            return Turn.WAIT;
        }
        if (!coming || full) {
            return Turn.LEAVE;
        }
        if (stay.waitingSince == Long.MIN_VALUE) {
            stay.waitingSince = now;
        }
        return now - stay.waitingSince < PATIENCE_TICKS ? Turn.WAIT : Turn.LEAVE;
    }

    private Map<ItemSpec, Integer> cachedDraw(Stay stay, Container pack, Piece piece) {
        // Carving already prices the shared balance. Only its reserved blocks need to go through the pack.
        Map<ItemSpec, Integer> stock = cache.available(stay.id(), !(piece.action() instanceof CarveAction));
        if (stock.isEmpty()) {
            return Map.of();
        }
        Map<ItemSpec, Integer> draw = new LinkedHashMap<>();
        Map<ItemSpec, Long> needs = new LinkedHashMap<>();
        piece.action().spec().needs().forEach(need -> needs.merge(need.spec(), need.count(), Long::sum));
        for (var entry : needs.entrySet()) {
            long missing = entry.getValue() - Goods.countIn(pack, entry.getKey());
            if (missing > 0 && allocate(stock, entry.getKey(), missing, draw) != missing) {
                return Map.of();
            }
        }
        return fits(pack, draw) ? draw : Map.of();
    }

    private static boolean fits(Container pack, Map<ItemSpec, Integer> draw) {
        List<ItemStack> slots = new ArrayList<>();
        for (int slot = 0; slot < pack.getContainerSize(); slot++) {
            slots.add(pack.getItem(slot).copy());
        }
        for (var entry : draw.entrySet()) {
            ItemStack stack = Goods.display(entry.getKey());
            int left = entry.getValue();
            for (int pass = 0; pass < 2 && left > 0; pass++) {
                for (int slot = 0; slot < slots.size() && left > 0; slot++) {
                    ItemStack there = slots.get(slot);
                    if ((pass == 0 ? !ItemStack.isSameItemSameComponents(there, stack) : !there.isEmpty())
                        || !Containers.accepts(pack, slot, stack)) {
                        continue;
                    }
                    int limit = pack instanceof Pack carried ? carried.slotLimit(slot, stack)
                        : pack.getMaxStackSize(stack);
                    int moved = Math.min(left, Math.max(0, limit - there.getCount()));
                    if (moved > 0) {
                        slots.set(slot, stack.copyWithCount(there.getCount() + moved));
                        left -= moved;
                    }
                }
            }
            if (left > 0) {
                return false;
            }
        }
        return true;
    }

    private static boolean lowering(Piece piece) {
        return piece.work().step().map(step -> step.kind() == BuildJob.Kind.LOWER).orElse(false);
    }

    private void tickApproach(StayHolding stay, ServerLevel level, Mob body) {
        Piece toward = stay.toward;
        if (FolkwaysConfig.simpleConstruction()) {
            body.getNavigation().stop();
            if (toward != null) {
                present(stay, body);
            }
            return;
        }
        if (closed || toward == null) {
            return;
        }
        if (lowering(toward) && !live.containsKey(toward.id())) {
            stopApproach(stay);
            return;
        }
        if (ScaffoldAction.returning(body, temporary)) {
            return;
        }
        boolean arrived = near(level, body, stay);
        if (arrived) {
            body.getNavigation().stop();
            stay.walking = null;
            // Finished floors become available during the shift. Reconsider the working surface at a bounded
            // rate even after arrival, so a worker can leave the ground when an upper floor opens up.
            if (level.getGameTime() < stay.repathAt) {
                return;
            }
        }
        if (!arrived && stay.aim != null && stalled(stay, level, body)) {
            stay.progressAt = level.getGameTime();
            if (SiteTravel.place(level, body, stay.aim)) {
                stay.walking = null;
                return;
            }
        }
        if (body.getNavigation().isDone()) {
            if (stay.walking != null && !stay.walking.isDone()
                && level.getGameTime() < stay.repathAt) {
                body.getNavigation().moveTo(stay.walking, toward.action().spec().pace());
            } else if (level.getGameTime() >= stay.repathAt) {
                approach(stay, level, body, toward);
            }
        }
    }

    private static boolean stalled(StayHolding stay, ServerLevel level, Mob body) {
        // A route can detour away from its aim. Give it a full repath interval without movement before relocating.
        if (stay.progressFrom == null || body.position().distanceToSqr(stay.progressFrom) >= 0.25D * 0.25D) {
            stay.progressFrom = body.position();
            stay.progressAt = level.getGameTime();
        }
        return level.getGameTime() - stay.progressAt >= REPATH_TICKS;
    }

    private static double score(StayHolding stay, Mob body, Piece piece) {
        BlockPos focus = piece.work().focus();
        double distance = body.distanceToSqr(focus.getX() + 0.5D, focus.getY(), focus.getZ() + 0.5D);
        return distance + Math.abs(focus.getY() - body.getY()) * 4.0D
            + (stay.last == null ? 0.0D : stay.last.distSqr(focus) * 0.25D);
    }

    private static void present(StayHolding stay, Mob body) {
        if (stay.toward == null) {
            return;
        }
        BlockPos focus = stay.toward.work().focus();
        body.getLookControl().setLookAt(focus.getX() + 0.5D, focus.getY() + 0.5D, focus.getZ() + 0.5D);
    }

    // Test only a bounded number of nearby poses per approach. Geometry is read again on a retry because the
    // preceding pieces may have changed both the floor and the space to stand in.
    private record Approach(@Nullable BlockPos aim, @Nullable Path path) {
    }

    private void approach(StayHolding stay, ServerLevel level, Mob body, Piece piece) {
        if (!ScaffoldAction.returning(body, temporary)) {
            walk(stay, level, body, piece, route(level, body, piece, MOST_PATHS));
        }
    }

    // A completed cleanup has no destination left. Its old route into the access column must not restart
    // after the resident has safely left it and the supporting scaffold has been removed.
    private void stopApproach(StayHolding stay) {
        stay.toward = null;
        stay.aim = null;
        stay.walking = null;
        stay.progressFrom = null;
    }

    private Approach route(ServerLevel level, Mob body, Piece piece, int budget) {
        List<BlockPos> tops = scaffoldTops(level, piece);
        List<BlockPos> preferred = new ArrayList<>(tops);
        preferred.addAll(piece.work().stances());
        List<BlockPos> poses = new ArrayList<>(SiteApproach.stances(level, piece.work().focus(), piece.cells(), preferred));
        poses.removeIf(feet -> !Breathable.canStay(body, feet));
        poses.sort(Comparator.comparingInt((BlockPos feet) -> SiteApproach.heightGap(piece.work().focus(), feet))
            .thenComparingInt(feet -> level.getBlockState(feet).is(Blocks.SCAFFOLDING)
                || level.getBlockState(feet.below()).is(Blocks.SCAFFOLDING) ? 1 : 0)
            .thenComparingInt(feet -> tops.contains(feet) ? 0 : 1)
            .thenComparingDouble(feet -> SiteApproach.score(body.blockPosition(), feet)));
        // Reserve one attempt for the nearest current floor if the preferred upper surface is inaccessible.
        BlockPos nearest = poses.stream().min(Comparator.comparingDouble(feet ->
            SiteApproach.score(body.blockPosition(), feet))).orElse(null);
        BlockPos scaffold = poses.stream().filter(tops::contains).findFirst().orElse(null);
        List<BlockPos> attempts = new ArrayList<>(poses.subList(0,
            Math.min(Math.max(0, budget - (scaffold == null ? 1 : 2)), poses.size())));
        if (scaffold != null && !attempts.contains(scaffold)) {
            attempts.add(scaffold);
        }
        if (nearest != null && !attempts.contains(nearest)) {
            attempts.add(nearest);
        }
        for (BlockPos pose : poses) {
            if (attempts.size() >= budget) {
                break;
            }
            if (!attempts.contains(pose)) {
                attempts.add(pose);
            }
        }
        Approach fallback = new Approach(null, null);
        for (int at = 0; at < attempts.size(); at++) {
            BlockPos feet = attempts.get(at);
            Path path = body.getNavigation().createPath(feet, 0);
            if (path != null && path.canReach()) {
                improveAccess(level, body, piece, feet);
                return new Approach(feet, path);
            }
            if (at == 0 || fallback.path() == null && path != null) {
                fallback = new Approach(feet, path);
            }
        }
        improveAccess(level, body, piece, null);
        return fallback;
    }

    // Prepare a way up before the upper layers are underway. Seeing an upper floor is not evidence of a route
    // onto it; temporary access remains independent of the clock of ordinary construction operations.
    private void improveAccess(ServerLevel level, Mob body, Piece piece, @Nullable BlockPos reachable) {
        if (piece.work().step().orElseThrow().kind() != BuildJob.Kind.LAY) {
            return;
        }
        BlockPos focus = piece.work().focus();
        if (raised.stream().anyMatch(way -> serves(way, focus))) {
            return;
        }
        // Look ahead within this patch so an early low layer does not receive a column that is already too
        // short when the next layer is built. This uses only pending geometry, not building identities.
        int height = focus.getY();
        int remaining = 0;
        int round = WAY_ROUND + 2;
        // Bounded local lookahead: do not rescan the whole blueprint on every approach route.
        for (BlockPos at : BlockPos.betweenClosed(focus.offset(-round, 0, -round),
                focus.offset(round, TALLEST_WAY, round))) {
            BlockState wanted = target.cells().get(at);
            if (wanted != null && !wanted.isAir() && !latched.contains(at)) {
                height = Math.max(height, at.getY());
                remaining++;
            }
        }
        if (remaining < 4 || height < body.blockPosition().getY() + 3
            || reachable != null && SiteApproach.heightGap(focus.atY(height), reachable) == 0) {
            return;
        }
        // Access reaches the top of the working floor, rather than stopping two cells below it. In a pit a
        // short column can reach the work but leaves its resident unable to climb back over the surrounding wall.
        Optional<List<BlockPos>> column = way(level, focus.atY(height + 2), true, body.blockPosition().getY() + 1);
        if (column.isEmpty()) {
            return;
        }
        BlockPos foot = column.get().getFirst();
        Step raise = Step.raise(column.get());
        Piece added = new Piece(new Layering.Work(--spare, Layering.Kind.SCAFFOLD, foot, Optional.of(raise),
            Optional.empty(), true, 0, 0L, List.of()), action(level, raise, Stances.at(level, foot)));
        live.put(added.id(), added);
        raised.add(new Raised(column.get()));
        staff();
    }

    private void walk(StayHolding stay, ServerLevel level, Mob body, Piece piece, Approach route) {
        stay.repathAt = level.getGameTime() + REPATH_TICKS;
        if (!Objects.equals(stay.aim, route.aim())) {
            stay.progressFrom = body.position();
            stay.progressAt = level.getGameTime();
        }
        stay.aim = route.aim();
        if (route.aim() != null && (route.path() == null || !route.path().canReach())
            && SiteTravel.place(level, body, route.aim())) {
            stay.walking = null;
            return;
        }
        stay.walking = route.path();
        // Reuse a partial route when none reaches a pose; do not launch another unbudgeted path search.
        if (route.path() != null) {
            body.getNavigation().moveTo(route.path(), piece.action().spec().pace());
        } else {
            body.getNavigation().stop();
        }
    }

    private BuildAction action(ServerLevel level, Step step, Stances footings) {
        BuildAction node = BuildAction.of(step.job(level, target, footings, latched), temporary)
            .demolition(cell -> step.kind() == BuildJob.Kind.STRIP && demolition.contains(cell))
            .emptying(emptying);
        node.cache = cache;
        if (step.kind() == BuildJob.Kind.RAISE || step.kind() == BuildJob.Kind.LOWER || step.kind() == BuildJob.Kind.JOIN) {
            return node;
        }
        if (!scaffoldsAllowed) {
            node.onlyReplaceable();
        }
        return node.keeping(cell -> latched.contains(cell) || preserved(level, cell));
    }

    private boolean near(ServerLevel level, Mob body, StayHolding stay) {
        BlockPos aim = stay.aim;
        return aim != null && stay.toward != null
            && body.distanceToSqr(aim.getX() + 0.5D, body.getY(), aim.getZ() + 0.5D) <= 0.65D * 0.65D
            && Math.abs(body.getY() - aim.getY()) <= 0.6D
            && SiteApproach.stands(level, aim, stay.toward.cells()) && Breathable.canStay(body, aim);
    }

    // Every exposed scaffold surface can be a destination, including the end of a horizontal walkway.
    private List<BlockPos> scaffoldTops(ServerLevel level, Piece piece) {
        List<BlockPos> tops = new ArrayList<>();
        Step step = piece.work().step().orElseThrow();
        if (step.kind() == BuildJob.Kind.RAISE || step.kind() == BuildJob.Kind.LOWER) {
            return tops;
        }
        for (WorldPos cell : temporary.cells()) {
            if (!cell.in(level) || temporary.contains(cell.above())) {
                continue;
            }
            BlockPos top = cell.block(level).above();
            if (Reach.withinReach(top, piece.work().focus()) && SiteApproach.stands(level, top, piece.cells())) {
                tops.add(top);
            }
        }
        return tops;
    }

    // Now and then, where the site stands: how many pieces are up, and what keeps the rest of those from being done.
    private void tell(ServerLevel level) {
        long now = level.getGameTime();
        if (now - toldAt < TOLD_TICKS || live.isEmpty()) {
            return;
        }
        toldAt = now;
        List<UUID> present = stays.values().stream().filter(this::entered)
            .flatMap(stay -> asks.colony().flatMap(colony -> colony.holder(stay.id())).stream()).toList();
        int up = 0;
        int doing = 0;
        int resting = 0;
        int unstood = 0;
        int unheld = 0;
        int spoken = 0;
        Map<String, Integer> wanting = new java.util.TreeMap<>();
        for (Piece piece : live.values()) {
            UUID id = piece.id();
            spoken += stays.values().stream().anyMatch(stay -> stay.batch.contains(id)) ? 1 : 0;
            if (piece.doing != null) {
                doing++;
                continue;
            }
            if (!up(piece)) {
                continue;
            }
            up++;
            resting += now < piece.restUntil ? 1 : 0;
            unstood += piece.shortOf > 0 ? 1 : 0;
            if (present.stream().allMatch(who -> supplied(asks.pack(who), piece).equals(Optional.of(false)))) {
                unheld++;
                piece.action().spec().needs().forEach(need ->
                    wanting.merge(String.valueOf(need.spec()), 1, Integer::sum));
            }
        }
        LOGGER.info("site {} live={} held={} up={} doing={} resting={} unstood={} unheld={} wanting={} spoken={} "
            + "turns={} "
            + "present={} raised={} left={}", order.toString().substring(0, 8), live.size(), held.size(), up, doing,
            resting, unstood, unheld, wanting, spoken, stays.size(), present.size(), raised.size(), left());

    }

    /**
     * Raises scaffolds by what is too high to look reached from the ground, and takes them down when the work is
     * done. A piece up with nowhere to stand within a few blocks under it, and no scaffold anywhere near, has a
     * supported access structure raised beside it, with horizontal extensions when nearby vertical shafts
     * are blocked. What a scaffold stands on is not cleared from under it. With nothing else left to do,
     * whole connected structures come down, and what they stood on is cleared last.
     */
    private boolean access(ServerLevel level) {
        if (!scaffoldsAllowed) {
            return false;
        }
        long now = level.getGameTime();
        if (now - accessAt < ACCESS_TICKS) {
            return false;
        }
        accessAt = now;
        tell(level);
        boolean changed = false;
        trackRaises(level);
        if (accessOrigin != null) {
            long revision = FacilityChanges.revision(level);
            if (facilityRevision != revision) {
                facilityRevision = revision;
                dirtyRaises.addAll(raiseWatches.keySet());
                live.values().forEach(piece -> piece.looked = false);
            }
        }
        if (ownershipChanged) {
            ownershipChanged = false;
            for (Piece piece : List.copyOf(live.values())) {
                if (piece.doing == null && piece.work().step().filter(step -> step.kind() == BuildJob.Kind.LOWER
                        && (step.after().keySet().stream().noneMatch(cell -> temporary.contains(target.cell(cell)))
                            || step.after().keySet().stream().anyMatch(cell -> !temporary.contains(target.cell(cell))
                                && level.isLoaded(cell) && level.getBlockState(cell).is(Blocks.SCAFFOLDING))))
                        .isPresent()) {
                    live.remove(piece.id());
                    changed = true;
                }
            }
        }
        // A neighboring street may have occupied a proposed access column while its order was waiting.
        // Discard an unraised, now blocked request, so its dependent pieces can look for a fresh approach.
        for (Piece piece : List.copyOf(live.values())) {
            if (piece.doing != null || piece.work().id() >= 0 || !dirtyRaises.remove(piece.id())) {
                continue;
            }
            var step = piece.work().step().filter(work -> work.kind() == BuildJob.Kind.RAISE);
            if (step.isEmpty() || step.get().after().keySet().stream().anyMatch(cell ->
                    temporary.contains(target.cell(cell))) || step.get().after().keySet().stream().allMatch(cell ->
                    clearFor(level, cell))) {
                continue;
            }
            live.remove(piece.id());
            raised.removeIf(way -> {
                if (!way.column().contains(step.get().focus())) {
                    return false;
                }
                live.values().stream().filter(dependent -> near(way, dependent.work().focus()))
                    .forEach(dependent -> dependent.looked = false);
                return true;
            });
            for (Piece dependent : live.values()) {
                if (piece.id().equals(dependent.way)) {
                    dependent.way = null;
                    dependent.looked = false;
                }
            }
            changed = true;
        }
        if (latched.size() == target.cells().size() && joined.containsAll(target.joints())) {
            for (Piece piece : List.copyOf(live.values())) {
                if (piece.doing == null && piece.work().id() < 0 && piece.work().step()
                        .filter(step -> step.kind() == BuildJob.Kind.RAISE
                            && step.after().keySet().stream().noneMatch(cell -> temporary.contains(target.cell(cell)))
                            && !neededForReturn(level, step))
                        .isPresent()) {
                    // No scaffold was placed and no materials spent. Finished work no longer needs this request.
                    live.remove(piece.id());
                    changed = true;
                }
            }
        }
        changed |= raised.removeIf(way -> !temporary.contains(target.cell(way.column().getFirst()))
            && live.values().stream().noneMatch(piece -> piece.work().step()
                .filter(step -> step.kind() == BuildJob.Kind.RAISE && step.after().containsKey(way.column().getFirst()))
                .isPresent()));
        int raising = 0;
        boolean others = !held.isEmpty();
        for (Piece piece : live.values()) {
            if (piece.way != null && !live.containsKey(piece.way)) {
                piece.way = null;
            }
            raising += piece.way != null ? 1 : 0;
            if (accessOrigin != null) {
                // A mounted support can be behind several dependent pieces. If none can proceed, lower the
                // temporary access before trying the support, rather than waiting on its blocked dependants.
                others |= piece.work().id() >= 0 && (piece.way != null || up(piece));
                others |= piece.work().step().filter(step -> step.kind() == BuildJob.Kind.RAISE).isPresent();
            } else {
                others |= piece.work().id() >= 0
                    && raised.stream().noneMatch(way -> piece.cells().contains(way.under()));
            }
        }
        // Clean each owned connected structure together, including horizontal decks and remnants
        // whose original support has since disappeared.
        if (!others && (!raised.isEmpty() || !temporary.isEmpty())) {
            for (List<WorldPos> structure : temporary.structures()) {
                if (structure.stream().anyMatch(cell -> !cell.in(level))) {
                    continue;
                }
                List<BlockPos> cells = structure.stream().map(cell -> cell.block(level)).toList();
                BlockPos foot = cells.getFirst();
                boolean lowering = live.values().stream().anyMatch(piece -> piece.work().step()
                    .filter(step -> step.kind() == BuildJob.Kind.LOWER
                        && cells.stream().anyMatch(step.after()::containsKey)).isPresent());
                if (!lowering) {
                    Step lower = Step.lower(cells);
                    Piece added = new Piece(new Layering.Work(--spare, Layering.Kind.SCAFFOLD, foot,
                        Optional.of(lower), Optional.empty(), true, 0, 0L, List.of()), action(level, lower,
                            Stances.at(level, foot)));
                    live.put(added.id(), added);
                    changed = true;
                }
            }
            if (changed) {
                staff();
            }
            return changed;
        }
        // Cleanup still runs above; simple construction needs no new access structures.
        if (FolkwaysConfig.simpleConstruction()) {
            return changed;
        }
        int looked = 0;
        for (Piece piece : List.copyOf(live.values())) {
            if (raising >= MOST_WAYS_AT_ONCE || looked >= MOST_LOOKED_AT) {
                break;
            }
            if (piece.looked || piece.work().id() < 0 || !up(piece)) {
                continue;
            }
            piece.looked = true;
            looked++;
            BlockPos focus = piece.work().focus();
            if (raised.stream().anyMatch(way -> serves(way, focus))) {
                continue;
            }
            Optional<List<BlockPos>> column = way(level, piece);
            if (column.isEmpty()) {
                continue;
            }
            BlockPos foot = column.get().getFirst();
            Step raise = Step.raise(column.get());
            Piece added = new Piece(new Layering.Work(--spare, Layering.Kind.SCAFFOLD, foot, Optional.of(raise),
                Optional.empty(), true, 0, 0L, List.of()), action(level, raise, Stances.at(level, foot)));
            live.put(added.id(), added);
            raised.add(new Raised(column.get()));
            piece.way = added.id();
            raising++;
            changed = true;
        }
        if (changed) {
            staff();
        }
        return changed;
    }

    private static boolean near(Raised way, BlockPos focus) {
        BlockPos foot = way.column().getFirst();
        return Math.abs(foot.getX() - focus.getX()) <= WAY_APART
            && Math.abs(foot.getZ() - focus.getZ()) <= WAY_APART;
    }

    private boolean serves(Raised way, BlockPos focus) {
        return near(way, focus) && (way.column().stream().allMatch(cell -> temporary.contains(target.cell(cell)))
            || live.values().stream().anyMatch(piece -> piece.work().step().filter(step ->
                step.kind() == BuildJob.Kind.RAISE && step.after().containsKey(way.column().getFirst())).isPresent()));
    }

    private boolean neededForReturn(ServerLevel level, Step step) {
        List<BlockPos> column = List.copyOf(step.after().keySet());
        if (column.isEmpty()) {
            return false;
        }
        net.minecraft.world.phys.AABB bounds = new net.minecraft.world.phys.AABB(column.getFirst());
        for (BlockPos cell : column) {
            bounds = bounds.minmax(new net.minecraft.world.phys.AABB(cell.above()));
        }
        return level.getEntitiesOfClass(Mob.class, bounds.inflate(6.0D, 0.0D, 6.0D)).stream()
            .anyMatch(mob -> ScaffoldAction.neededForReturn(level, mob, column));
    }

    // The column to raise by a piece too high over any floor near it to look reached from there: beside the
    // piece, up from the nearest floor through open air to just under it. None when there is somewhere to stand
    // within a few blocks under the piece, or no open column near it.
    private Optional<List<BlockPos>> way(ServerLevel level, Piece piece) {
        Set<BlockPos> reads = new HashSet<>();
        wayReads = reads;
        try {
            return way(level, piece.work().focus(), false);
        } finally {
            wayReads = null;
            watch(wayWatches, piece.id(), level, reads, geometryInterest() | Interests.NON_AIR,
                () -> piece.looked = false);
        }
    }

    private Optional<List<BlockPos>> way(ServerLevel level, BlockPos focus, boolean access) {
        return way(level, focus, access, Integer.MAX_VALUE);
    }

    private Optional<List<BlockPos>> way(ServerLevel level, BlockPos focus, boolean access, int highestBase) {
        Set<BlockPos> bases = accessBases(level);
        List<BlockPos> best = null;
        for (int dx = -WAY_ROUND; dx <= WAY_ROUND; dx++) {
            for (int dz = -WAY_ROUND; dz <= WAY_ROUND; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                List<BlockPos> column = new ArrayList<>();
                BlockPos cell = focus.offset(dx, -1, dz);
                // A floor level with the piece, or just under it, is somewhere to do it from: no scaffold is wanted.
                readWay(cell);
                readWay(cell.above());
                if (level.getBlockState(cell).isFaceSturdy(level, cell, Direction.UP)
                        && level.getBlockState(cell.above()).getCollisionShape(level, cell.above()).isEmpty()
                        && (accessOrigin == null || bases.contains(cell.above()))) {
                    if (!access) {
                        return Optional.empty();
                    }
                    continue;
                }
                if (!clearFor(level, cell) || !clearFor(level, cell.above())) {
                    continue;
                }
                cell = cell.below();
                while (column.size() < TALLEST_WAY && clearFor(level, cell)) {
                    column.add(cell);
                    cell = cell.below();
                }
                readWay(cell);
                if (column.size() >= TALLEST_WAY || !level.getBlockState(cell).isFaceSturdy(level, cell,
                    Direction.UP) || (accessOrigin != null && !bases.contains(cell.above()))) {
                    continue;
                }
                // A floor this near under the piece is near enough to do it from: no scaffold is wanted at all.
                if (column.size() < (access ? 1 : WAY_DROP)) {
                    if (access) {
                        continue;
                    }
                    return Optional.empty();
                }
                // Runtime access must start on the resident's lower working layer, not on the very
                // wall or isolated platform it is meant to reach.
                if (column.getLast().getY() > highestBase) {
                    continue;
                }
                if (best == null || column.size() < best.size()) {
                    best = column;
                }
            }
        }
        if (best != null) {
            return Optional.of(List.copyOf(best.reversed()));
        }
        return ScaffoldAccess.find(level, focus, cell -> clearFor(level, cell), access ? 1 : WAY_DROP, TALLEST_WAY,
            cell -> accessOrigin == null || bases.contains(cell), this::readWay)
            .filter(column -> column.getFirst().getY() <= highestBase);
    }

    private Set<BlockPos> accessBases(ServerLevel level) {
        Set<BlockPos> reached = new HashSet<>();
        if (accessOrigin == null) {
            return reached;
        }
        var pending = new ArrayDeque<BlockPos>();
        pending.add(accessOrigin);
        while (!pending.isEmpty()) {
            BlockPos at = pending.removeFirst();
            if (at.distManhattan(accessOrigin) > 16) {
                continue;
            }
            readWay(at);
            readWay(at.above());
            readWay(at.below());
            if (!level.hasChunkAt(at)
                    || !Footing.withFeetAt(level, at) || !reached.add(at)) {
                continue;
            }
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                for (int dy = -1; dy <= 1; dy++) {
                    pending.add(at.relative(direction).offset(0, dy, 0));
                }
            }
        }
        reached.removeIf(at -> target.cells().containsKey(at.below()) && !target.satisfied(level, at.below()));
        return reached;
    }

    // Open air a scaffold may stand in: nothing there now, and nothing the order still has to put there.
    private boolean clearFor(ServerLevel level, BlockPos cell) {
        readWay(cell);
        BlockState wanted = target.cells().get(cell);
        return level.hasChunkAt(cell) && level.getBlockState(cell).isAir()
            && (accessOrigin == null || !Facilities.protectedAt(level, cell))
            && (wanted == null || wanted.isAir() || latched.contains(cell));
    }

    // Whether every piece this one waits for is done.
    private boolean up(Piece piece) {
        if (piece.way != null && live.containsKey(piece.way)) {
            return false;
        }
        // A cleanup removes a connected access structure together, including temporary cells supporting other
        // temporary columns. Only permanent target pieces must wait for that support to be released.
        if (piece.work().id() >= 0) {
            for (Raised way : raised) {
                if (piece.cells().contains(way.under()) && temporary.contains(target.cell(way.column().getFirst()))) {
                    return false;
                }
            }
        }
        for (int before : waitsOn.getOrDefault(piece.work().id(), Set.of())) {
            UUID first = nodeOf.get(before);
            if (first != null && (live.containsKey(first) || held.containsKey(first))) {
                return false;
            }
        }
        if (standing != null) {
            Optional<BuildRefusal> blocked = piece.action().obstruction(standing);
            for (BlockPos cell : piece.cells()) {
                if (blocked.isPresent()) {
                    refused.put(cell, blocked.get());
                } else if (refused.get(cell) == BuildRefusal.EMPTYING_CONTAINER
                    || refused.get(cell) == BuildRefusal.NO_ROOM_TO_EMPTY
                    || refused.get(cell) == BuildRefusal.UNREADABLE_CONTAINER
                    || refused.get(cell) == BuildRefusal.PROTECTED_FACILITY) {
                    refused.remove(cell);
                }
            }
            if (blocked.isPresent()) {
                return false;
            }
        }
        return true;
    }

    // Whether the pack takes what the piece leaves. A piece that spends goods frees room in the doing, so it is let
    // be: the worker brought those goods in for it, and turned away it would carry them off again.
    private Optional<Boolean> roomFor(Worker who, Piece piece) {
        BuildAction.Spec spec = piece.action().spec();
        if (spec.leaves().isEmpty() || !spec.needs().isEmpty()) {
            return Optional.of(true);
        }
        return asks.pack(who).map(pack -> Leaves.cells(spec.leaves())
            <= pack.stream().filter(ItemStack::isEmpty).count());
    }

    // Whether the worker holds what the piece takes, in its pack.
    private Optional<Boolean> supplied(Worker who, Piece piece) {
        if (piece.action().spec().needs().isEmpty()) {
            return Optional.of(true);
        }
        return supplied(asks.pack(who), piece);
    }

    private Optional<Boolean> supplied(Optional<List<ItemStack>> pack, Piece piece) {
        if (pack.isEmpty()) {
            return Optional.empty();
        }
        for (Need need : piece.action().spec().needs()) {
            long count = pack.get().stream().filter(stack -> Goods.matches(stack, need.spec()))
                .mapToLong(ItemStack::getCount).sum();
            if (count < need.count()) {
                return Optional.of(false);
            }
        }
        return Optional.of(true);
    }

    // Remaining physical prerequisite depth, walked without recursion for tall builds. A cycle is defensive
    // infinity here; Layering resolves cycles before exposing its executable dependency graph.
    private int depth(int id, Map<Integer, Integer> known) {
        Integer had = known.get(id);
        if (had != null) {
            return had;
        }
        Set<Integer> open = new HashSet<>();
        ArrayDeque<Integer> stack = new ArrayDeque<>();
        stack.push(id);
        while (!stack.isEmpty()) {
            int at = stack.peek();
            if (known.containsKey(at)) {
                stack.pop();
                continue;
            }
            UUID node = nodeOf.get(at);
            if (!held.containsKey(node) && !live.containsKey(node)) {
                known.put(at, -1);
                stack.pop();
                continue;
            }
            if (open.add(at)) {
                for (int before : waitsOn.getOrDefault(at, Set.of())) {
                    if (open.contains(before) && !known.containsKey(before)) {
                        known.put(before, FAR);
                    } else if (!known.containsKey(before)) {
                        stack.push(before);
                    }
                }
                continue;
            }
            int deep = 0;
            for (int before : waitsOn.getOrDefault(at, Set.of())) {
                int under = known.getOrDefault(before, FAR);
                if (under >= 0) {
                    deep = Math.max(deep, Math.min(FAR, under + 1));
                }
            }
            known.put(at, deep);
            open.remove(at);
            stack.pop();
        }
        return known.get(id);
    }

    // Scaffolds an earlier build left standing come down, each column as one piece of its own.
    private void lowerSpare(ServerLevel level) {
        for (List<WorldPos> column : temporary.structures()) {
            List<BlockPos> cells = new ArrayList<>();
            for (WorldPos cell : column) {
                if (cell.in(level)) {
                    cells.add(cell.block(level));
                }
            }
            if (cells.size() != column.size() || cells.isEmpty()) {
                continue;
            }
            Optional<Stances> footings = Stances.of(level, besideFoot(level, cells.getFirst()));
            if (footings.isEmpty()) {
                continue;
            }
            Step lower = Step.lower(cells);
            Piece added = new Piece(new Layering.Work(--spare, Layering.Kind.SCAFFOLD, cells.getFirst(),
                Optional.of(lower), Optional.empty(), true, 0, 0L, List.of()), action(level, lower, footings.get()));
            live.put(added.id(), added);
        }
        staff();
    }

    private static List<BlockPos> besideFoot(ServerLevel level, BlockPos foot) {
        List<BlockPos> found = new ArrayList<>();
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -SPARE_SPAN; dx <= SPARE_SPAN; dx++) {
                for (int dz = -SPARE_SPAN; dz <= SPARE_SPAN; dz++) {
                    BlockPos feet = foot.offset(dx, dy, dz);
                    if ((dx != 0 || dz != 0) && level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                        && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()
                        && level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)) {
                        found.add(feet);
                    }
                }
            }
        }
        return found;
    }

    private static long geometryInterest() {
        return Interests.SOLID | Interests.PASSABLE | Interests.SCAFFOLDING | Interests.FOOTING;
    }

    private void readWay(BlockPos cell) {
        if (wayReads != null) {
            wayReads.add(cell.immutable());
        }
    }

    private static void watch(Map<UUID, BlockWatch.Handle> watches, UUID id, ServerLevel level,
            Set<BlockPos> cells, long interest, Runnable dirty) {
        var shape = BlockWatch.Shape.cells(cells);
        var present = watches.get(id);
        if (present == null) {
            watches.put(id, BlockWatch.immediate(level, shape, interest, changes -> dirty.run()));
        } else {
            present.reshape(shape);
        }
    }

    private void trackRaises(ServerLevel level) {
        for (Piece piece : live.values()) {
            if (!raiseWatches.containsKey(piece.id())) {
                piece.work().step().filter(step -> step.kind() == BuildJob.Kind.RAISE).ifPresent(step -> {
                    dirtyRaises.add(piece.id());
                    watch(raiseWatches, piece.id(), level, step.after().keySet(), Interests.NON_AIR,
                        () -> dirtyRaises.add(piece.id()));
                });
            }
        }
    }

    private void pruneWatches(Map<UUID, BlockWatch.Handle> watches) {
        watches.keySet().removeIf(id -> {
            if (!live.containsKey(id) && !held.containsKey(id)) {
                watches.get(id).close();
                return true;
            }
            return false;
        });
    }

    private void listen(ServerLevel level) {
        listening = BlockWatch.immediate(level, BlockWatch.Shape.cells(target.cells().keySet()),
            Interests.ANY, changes -> {
                for (var change : changes) {
                    if (change.rebuild()) {
                        target.cells().keySet().stream().filter(cell -> change.section() == null
                            || change.section().equals(net.minecraft.core.SectionPos.of(cell))).forEach(told::add);
                    } else {
                        told.add(change.cell());
                    }
                }
            });
    }

    void scaffoldsChanged() {
        ownershipChanged = true;
        live.values().forEach(piece -> piece.looked = false);
        terrainChanged = true;
    }

    void recheckRaised() {
        told.addAll(target.cells().keySet());
        scaffoldsChanged();
        stays.values().forEach(stay -> stay.positionsDirty = true);
    }

    void ended(UUID node, Ending how) {
        Stay stay = stays.get(node);
        if (stay == null) {
            endings.add(new Heard(node, how));
        } else {
            stay.finish(how);
        }
    }

    /** The pieces still to do that the piece waits for, by their nodes. */
    Set<UUID> before(Piece piece) {
        Set<UUID> before = new LinkedHashSet<>();
        for (int id : waitsOn.getOrDefault(piece.work().id(), Set.of())) {
            UUID first = nodeOf.get(id);
            if (first != null && (live.containsKey(first) || held.containsKey(first))) {
                before.add(first);
            }
        }
        return before;
    }

    /** The turns on the site asked for and not ended yet. */
    int turns() {
        return stays.size();
    }

    /**
     * Takes in what was heard since the last tick: pieces ended, blocks set. Answers whether any cell was met, or
     * any piece came or went.
     */
    boolean tick(ServerLevel level) {
        if (closed) {
            return false;
        }
        standing = level;
        emptying.removed(level);
        boolean changed = access(level);
        // Inventories change without a block update, so a waiting collection must be heard here as well.
        boolean wasBlocked = refused.values().stream().anyMatch(why -> why == BuildRefusal.EMPTYING_CONTAINER
            || why == BuildRefusal.NO_ROOM_TO_EMPTY || why == BuildRefusal.UNREADABLE_CONTAINER);
        if (wasBlocked) {
            staffingPending = true;
        }
        for (Heard heard; (heard = endings.poll()) != null; ) {
            changed |= end(level, heard);
        }
        boolean geometryChanged = terrainChanged || !told.isEmpty();
        terrainChanged = false;
        if (!told.isEmpty()) {
            Set<UUID> touched = new LinkedHashSet<>();
            for (BlockPos cell : List.copyOf(told)) {
                BlockState wanted = target.cells().get(cell);
                if (wanted != null && level.isLoaded(cell) && !latched.contains(cell)
                    && (target.satisfied(level, cell) || preserved(level, cell))) {
                    latched.add(cell);
                    refused.remove(cell);
                    changed = true;
                    UUID piece = pieceAt.get(cell);
                    if (piece != null) {
                        touched.add(piece);
                    }
                }
            }
            told.clear();
            touched.forEach(this::dropIfMet);
        }
        changed |= refreshPositions(level);
        for (Heard heard; (heard = endings.poll()) != null; ) {
            changed |= end(level, heard);
        }
        if (changed || geometryChanged || staffingPending && level.getGameTime() >= idleUntil) {
            joinWhatIsLaid(level);
            release();
            staff();
        }
        // With nothing left to do, the turns still asked for are for nothing.
        if (live.isEmpty() && held.isEmpty() && !stays.isEmpty()) {
            stays.values().forEach(this::refund);
            stays.keySet().forEach(asks::withdraw);
            stays.clear();
        }
        trackRaises(level);
        pruneWatches(stanceWatches);
        pruneWatches(wayWatches);
        pruneWatches(raiseWatches);
        dirtyRaises.retainAll(raiseWatches.keySet());
        return changed;
    }

    // A terminal stay gives its unspent batch and reservations back once.
    private void refund(Stay stay) {
        if (stay.refunded) {
            return;
        }
        stay.refunded = true;
        // Blocks a turn kept for itself and never drew go back to the site for the turns batched after it. A turn
        // already asked for is not asked for again with less: whoever fetches for it may be on the way.
        cache.release(stay.id());
        stay.retired = true;
        stay.batch.clear();
        for (Piece piece : live.values()) {
            if (stay.id().equals(piece.doing)) {
                piece.doing = null;
            }
        }
    }

    private boolean end(ServerLevel level, Heard heard) {
        Stay stay = stays.remove(heard.node());
        if (stay != null) {
            refund(stay);
            // The only turn out, and it came to nothing: hands are not asked for again at once, since whatever
            // kept its worker from every piece is likely still so.
            if (stay.did == 0 && stays.isEmpty() && !(heard.how() instanceof Ending.Revoked)) {
                idleUntil = level.getGameTime() + IDLE_TICKS;
            }
            return true;
        }
        Piece piece = live.get(heard.node());
        if (piece == null) {
            return false;
        }
        UUID id = piece.id();
        piece.doing = null;
        Step step = piece.work().step().orElse(null);
        boolean done = heard.how() instanceof Ending.Done;
        // A piece that lays none of the target's cells, a scaffold taken down, is met only by being done.
        boolean met = step != null && step.after().keySet().stream().anyMatch(target.cells()::containsKey);
        if (step != null) {
            for (BlockPos cell : step.after().keySet()) {
                BlockState wanted = target.cells().get(cell);
                if (wanted == null || latched.contains(cell)) {
                    continue;
                }
                // A shot fired is a shot done, as for the cannon: what the world makes of the cell afterwards
                // never undoes it.
                if (done && step.kind() != BuildJob.Kind.CARVE && BuildPlanner.satisfied(step.after().get(cell), wanted)
                    || target.satisfied(level, cell) || preserved(level, cell)) {
                    latched.add(cell);
                    refused.remove(cell);
                } else {
                    met = false;
                }
            }
        }
        if (piece.work().joint().isPresent()) {
            Joint joint = piece.work().joint().get();
            met = joined.contains(joint) || Joints.joiner().joined(level, joint.from(), joint.to());
            if (met) {
                joined.add(joint);
            } else if (done) {
                joints.add(joint);
            }
        }
        if (done || met) {
            live.remove(id);
            return true;
        }
        // A hitch that passes, someone in the way or the walk giving out, rests the piece a while and no more;
        // only a piece that cannot be built is counted against, and at last given up.
        if (piece.action() instanceof CarveAction carve) {
            try {
                carve.requote(level);
            } catch (StructureCompat.Failure invalid) {
                live.remove(id);
                if (step != null) {
                    step.after().keySet().stream().filter(target.cells()::containsKey)
                        .forEach(cell -> refused.put(cell, BuildRefusal.NO_WAY_TO_BUILD));
                }
                return true;
            }
        }
        piece.restUntil = level.getGameTime() + REST_TICKS;
        boolean hitch = heard.how() instanceof Ending.Failed failed && failed.why() != BuildRefusal.NO_WAY_TO_BUILD
            || heard.how() instanceof Ending.Dropped;
        if (hitch || ++piece.tries < MOST_TRIES) {
            return true;
        }
        live.remove(id);
        RefusalKind why = heard.how() instanceof Ending.Failed failed ? failed.why() : BuildRefusal.NO_WAY_TO_BUILD;
        BuildRefusal named = why instanceof BuildRefusal refusal ? refusal : BuildRefusal.NO_WAY_TO_BUILD;
        if (step != null) {
            step.after().keySet().stream().filter(target.cells()::containsKey).forEach(cell -> refused.put(cell,
                named));
        }
        return true;
    }

    // A piece whose every cell someone else met is not to be done again: it is withdrawn, and what comes after it
    // goes on without it.
    private void dropIfMet(UUID id) {
        boolean asked = live.containsKey(id);
        Piece piece = asked ? live.get(id) : held.get(id);
        if (piece == null || piece.work().step().isEmpty()) {
            return;
        }
        for (BlockPos cell : piece.work().step().get().after().keySet()) {
            if (target.cells().containsKey(cell) && !latched.contains(cell)) {
                return;
            }
        }
        if (asked) {
            live.remove(id);
        } else {
            held.remove(id);
        }
    }

    // A joint goes in once both its ends are laid: what it costs is read off the blocks it joins.
    private void joinWhatIsLaid(ServerLevel level) {
        for (Joint joint : List.copyOf(joints)) {
            if (!latched.contains(joint.from()) || !latched.contains(joint.to())) {
                continue;
            }
            joints.remove(joint);
            if (joined.contains(joint) || Joints.joiner().joined(level, joint.from(), joint.to())) {
                joined.add(joint);
                continue;
            }
            Optional<List<ItemStack>> cost = Joints.joiner().cost(level, joint.from(), joint.to());
            if (cost.isEmpty()) {
                refused.put(joint.from(), BuildRefusal.NO_WAY_TO_BUILD);
                continue;
            }
            List<Need> needs = new ArrayList<>();
            for (ItemStack stack : cost.get()) {
                needs.add(new Need(ItemSpec.of(BuiltInRegistries.ITEM.getKey(stack.getItem())), stack.getCount()));
            }
            Step step = Step.join(level, joint, needs);
            Optional<Stances> footings = Stances.of(level, besideFoot(level, joint.from()));
            if (footings.isEmpty()) {
                refused.put(joint.from(), BuildRefusal.NO_STANCE);
                continue;
            }
            Piece added = new Piece(new Layering.Work(--spare, Layering.Kind.JOIN, joint.from(), Optional.of(step),
                Optional.of(joint), true, 0, 0L, List.of()), action(level, step, footings.get()));
            live.put(added.id(), added);
        }
        staff();
    }

    /** Every cell met, every joint made, every piece ended: scaffolds left over included. */
    boolean complete() {
        return !closed && stays.isEmpty() && live.isEmpty() && held.isEmpty() && joints.isEmpty()
            && latched.size() == target.cells().size() && joined.containsAll(target.joints()) && temporary.isEmpty();
    }

    boolean idle() {
        return live.isEmpty() && held.isEmpty();
    }

    /** The cells met so far, as the realm has them, to be kept with the order. */
    Set<BlockPos> met() {
        Set<BlockPos> kept = new LinkedHashSet<>();
        latched.forEach(cell -> kept.add(cell.subtract(target.storageOrigin())));
        return kept;
    }

    Set<Joint> joined() {
        Set<Joint> kept = new LinkedHashSet<>();
        joined.forEach(joint -> kept.add(joint.moved(target.storageOrigin().multiply(-1))));
        return Set.copyOf(kept);
    }

    Map<WorldPos, BlockState> targets() {
        Map<WorldPos, BlockState> states = new LinkedHashMap<>();
        target.cells().forEach((pos, state) -> states.put(
            new WorldPos(target.realm(), pos.subtract(target.storageOrigin())), state));
        return states;
    }

    Set<BlockPos> metCells() {
        return Set.copyOf(latched);
    }

    Set<Joint> metJoints() {
        return Set.copyOf(joined);
    }

    int left() {
        return target.cells().size() - latched.size();
    }

    List<Piece> pieces() {
        return List.copyOf(live.values());
    }

    Map<BlockPos, BuildRefusal> refusals() {
        return Map.copyOf(refused);
    }

    Optional<BuildOrderView> progress() {
        return progress;
    }

    void progress(Optional<BuildOrderView> seen) {
        progress = seen;
    }

    /** Gives the order's work up: every piece still out is withdrawn, and the site hears no more. */
    void close() {
        if (closed) {
            return;
        }
        closed = true;
        stays.keySet().forEach(asks::withdraw);
        forget();
    }

    /** Stops hearing and lifts the storage exclusions, the colony closing. */
    void forget() {
        closed = true;
        emptying.close();
        live.clear();
        held.clear();
        reopen.run();
        reopen = () -> { };
        stays.values().forEach(this::refund);
        stays.clear();
        for (var watches : List.of(stanceWatches, wayWatches, raiseWatches)) {
            watches.values().forEach(BlockWatch.Handle::close);
            watches.clear();
        }
        if (listening != null) {
            listening.close();
            listening = null;
        }
    }
}
