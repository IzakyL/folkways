package io.github.izakyl.folkways.core;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.ColonyContext;
import io.github.izakyl.folkways.core.colony.api.ColonyLifecycle;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.colony.internal.Contributions;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.front.api.Delegation;
import io.github.izakyl.folkways.core.front.api.DrawnFacilities;
import io.github.izakyl.folkways.core.front.api.Enrollment;
import io.github.izakyl.folkways.core.front.api.Fronts;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.ResidentLines;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import io.github.izakyl.folkways.core.front.engine.Enrollments;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.resident.api.Conveyance;
import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.Participations;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.store.api.ColonyStores;
import io.github.izakyl.folkways.core.testing.Proxies;
import io.github.izakyl.folkways.core.travel.api.Hop;
import io.github.izakyl.folkways.core.travel.api.Passage;
import io.github.izakyl.folkways.core.vocation.api.VocationSpec;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ExtensionGameTests {

    private static final ResourceLocation LATE_TRADE = id("late_trade");
    private static final ResourceLocation DECLINED_TRADE = id("declined_trade");
    private static final ResourceLocation LATE_PASSAGE = id("late_passage");
    private static final ResourceLocation FRONT = id("standalone_front");
    private static final Delegation ZONE = new Delegation(id("zone"), new Shape.Volume(64));
    private static final Delegation PATH = new Delegation(id("route"), new Shape.Path(3),
        new Schema(List.of(new Schema.Setting.Count("pace", "", id("pace"), 1, 5, 2))));
    private static final ResourceLocation SOURCES = id("direct_sources");
    private static final ResourceLocation SCOPED = id("scoped_state");
    private static final Map<UUID, List<Urge>> URGES = new HashMap<>();
    private static Declaring declarations;
    private static final class State {
        ColonyContext context;
        final AtomicInteger ticks = new AtomicInteger();
        final AtomicInteger closed = new AtomicInteger();
    }
    private static Registering sharedEvent;
    private static RegisteringUi uiEvent;

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ExtensionGameTests.class);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void declareLate(Declaring event) {
        declarations = event;
        event.urges(SOURCES, (colony, who, view) -> URGES.getOrDefault(colony.id(), List.of()));
        event.colony(SCOPED, scope -> {
            State state = new State();
            state.context = scope;
            scope.share(state);
            scope.tick(server -> state.ticks.incrementAndGet());
            scope.closed(why -> state.closed.incrementAndGet());
        });
        event.vocation(VocationSpec.of(LATE_TRADE));
        event.vocation(VocationSpec.of(DECLINED_TRADE));
        Participations.register(PersonBody.ID, Stake.vocation(DECLINED_TRADE), Participation.NONE);
        event.passage(new Passage() {
            public ResourceLocation id() { return LATE_PASSAGE; }
            public Conveyance aboard(Hop hop) { throw new UnsupportedOperationException(); }
        });
    }

    @SubscribeEvent
    public static void front(Registering event) {
        sharedEvent = event;
        event.enrollment(FRONT, new Enrollment(List.of(ZONE, PATH), Schema.none()));
        event.residentLines(FRONT, colony -> Optional.of(new ResidentLines() {}));
    }

    @SubscribeEvent
    public static void ui(RegisteringUi event) {
        uiEvent = event;
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void participationIncludesLateContentAndKeepsExplicitNone(GameTestHelper helper) {
        helper.assertTrue(Participations.between(PersonBody.ID, Stake.vocation(LATE_TRADE))
            == Participation.OPTIONAL, "late professions must participate in resident defaults");
        helper.assertTrue(Participations.between(PersonBody.ID, Stake.passage(LATE_PASSAGE))
            == Participation.OPTIONAL, "late passages must participate in resident defaults");
        helper.assertTrue(Participations.between(PersonBody.ID, Stake.vocation(DECLINED_TRADE))
            == Participation.NONE, "resident defaults must preserve an explicit NONE");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void frontAndUiCanRegisterWithoutWork(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var colony = Colonies.mint(server);
        try {
            helper.assertTrue(!Contributions.ids().contains(FRONT), "fixture must have no work contribution");
            helper.assertTrue(Enrollments.residentLines(colony).containsKey(FRONT),
                "standalone resident lines must resolve");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void frontRegistrationWindowsClose(GameTestHelper helper) {
        boolean sharedClosed = false;
        boolean uiClosed = false;
        try {
            sharedEvent.enrollment(id("too_late"), Enrollment.none());
        } catch (IllegalStateException expected) {
            sharedClosed = true;
        }
        try {
            uiEvent.page(id("too_late"), () -> player -> new UIElement());
        } catch (IllegalStateException expected) {
            uiClosed = true;
        }
        helper.assertTrue(sharedClosed && uiClosed, "retained events must reject late registration");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void anExtensionDrawsZonesAndPathsWithoutAPlayer(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        try {
            var front = Fronts.of(colony);
            BlockPos start = helper.absolutePos(new BlockPos(1, 1, 1));
            BlockPos end = start.east(2);
            var box = DrawnFacilities.zone(colony, level, ZONE.id(), end, start, Map.of()).orElseThrow();
            helper.assertTrue(box.cells().equals(Set.of(start, start.east(), end)),
                "a box must include both corners in either order");
            var cells = Set.of(start.south(), end.south());
            var sparse = DrawnFacilities.zone(colony, level, ZONE.id(), cells, Map.of()).orElseThrow();
            helper.assertTrue(front.zone(sparse.id()).orElseThrow().cells().equals(cells),
                "a zone drawn cell by cell must keep the gap");
            var points = List.of(end, end.south(), start);
            var route = DrawnFacilities.path(colony, level, PATH.id(), points, Map.of("pace", Value.of(4)))
                .orElseThrow();
            helper.assertTrue(front.path(route.id()).orElseThrow().points().equals(points)
                    && front.drawn(route.id()).orElseThrow().count("pace") == 4,
                "a route must keep its point order and chosen settings");
            helper.assertTrue(front.erase(box.id()) && front.zone(box.id()).isEmpty()
                    && front.erase(route.id()) && front.drawn(route.id()).isEmpty(),
                "the usual erase operation must remove drawings and their settings");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void extensionsCanReuseMatchingDrawingsWithoutChangingThem(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        try {
            BlockPos start = helper.absolutePos(new BlockPos(1, 1, 1));
            BlockPos end = start.east(2);
            var zone = DrawnFacilities.ensureZone(colony, level, ZONE.id(), end, start, Map.of()).orElseThrow();
            var points = List.of(start, end);
            var path = DrawnFacilities.path(colony, level, PATH.id(), points, Map.of()).orElseThrow();
            long revision = colony.keptRevision(ColonyFront.KEEP);
            ColonyFront.forget(colony.id());
            var cells = Set.of(start, start.east(), end);
            var sameZone = DrawnFacilities.ensureZone(colony, level, ZONE.id(), cells, Map.of()).orElseThrow();
            var samePath = DrawnFacilities.ensurePath(colony, level, PATH.id(), points, Map.of("pace", Value.of(2)))
                .orElseThrow();
            helper.assertTrue(zone.created() && !sameZone.created() && sameZone.view().id().equals(zone.view().id()),
                "the same cells must reuse a box after reopening the front");
            helper.assertTrue(!samePath.created() && samePath.view().id().equals(path.id()),
                "an explicit default must match an existing route with its default settings");
            helper.assertTrue(colony.claims().size() == 2 && colony.keptRevision(ColonyFront.KEEP) == revision,
                "reusing drawings must neither add holdings nor write settings");
            var reversed = DrawnFacilities.ensurePath(colony, level, PATH.id(), List.of(end, start), Map.of())
                .orElseThrow();
            var faster = DrawnFacilities.ensurePath(colony, level, PATH.id(), points, Map.of("pace", Value.of(4)))
                .orElseThrow();
            helper.assertTrue(reversed.created() && faster.created() && colony.claims(PATH.id()).size() == 3
                    && Fronts.of(colony).drawn(path.id()).orElseThrow().count("pace") == 2,
                "different settings or point order must create distinct routes and leave the original untouched");
            helper.assertTrue(Fronts.of(colony).erase(zone.view().id())
                    && DrawnFacilities.ensureZone(colony, level, ZONE.id(), cells, Map.of()).orElseThrow().created(),
                "erasing a drawing must allow it to be created again");
            DrawnFacilities.zone(colony, level, ZONE.id(), cells, Map.of()).orElseThrow();
            DrawnFacilities.path(colony, level, PATH.id(), points, Map.of()).orElseThrow();
            helper.assertTrue(colony.claims(ZONE.id()).size() == 2 && colony.claims(PATH.id()).size() == 4,
                "ordinary drawing must still allow identical zones and routes");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void extensionDrawingsRespectTheRegisteredShapeAndLimits(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        try {
            BlockPos start = helper.absolutePos(new BlockPos(1, 1, 1));
            helper.assertTrue(DrawnFacilities.zone(colony, level, ZONE.id(), start, start.east(64), Map.of()).isEmpty()
                    && DrawnFacilities.zone(colony, level, ZONE.id(), Set.of(), Map.of()).isEmpty()
                    && DrawnFacilities.zone(colony, level, PATH.id(), Set.of(start), Map.of()).isEmpty(),
                "oversized, empty and wrongly shaped zones must be refused");
            var points = List.of(start, start.east(), start.south(), start.west());
            helper.assertTrue(DrawnFacilities.path(colony, level, PATH.id(), points, Map.of()).isEmpty()
                    && DrawnFacilities.path(colony, level, PATH.id(), List.of(start), Map.of()).isEmpty()
                    && DrawnFacilities.path(colony, level, ZONE.id(), points, Map.of()).isEmpty(),
                "oversized, short and wrongly shaped paths must be refused");
            helper.assertTrue(colony.claims().isEmpty(), "refused drawings must leave no holding");
            var path = DrawnFacilities.path(colony, level, PATH.id(), points.subList(0, 2), Map.of()).orElseThrow();
            helper.assertTrue(path.settings().count("pace") == 2, "missing parameters take the registered default");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void relocationCarriesDrawnZonesAndReopensTheFront(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var colony = Colonies.mint(server);
        BlockPos old = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos next = helper.absolutePos(new BlockPos(3, 1, 1));
        level.setBlockAndUpdate(old, Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(next, Blocks.CHEST.defaultBlockState());
        colony.hold(ColonyStores.ID, new Claimed.Block(WorldPos.of(level, old)));
        ColonyFront previous = ColonyFront.of(colony);
        UUID zone = previous.addZone(level, ZONE.id(), Set.of(old), ColonySettings.empty()).orElseThrow().id();
        boolean[] remapped = {false};
        Runnable remove = ColonyLifecycle.listen(new ColonyLifecycle.Listener() {
            @Override
            public Runnable relocating(net.minecraft.server.MinecraftServer host,
                    io.github.izakyl.folkways.core.colony.api.Colony moving,
                    Map<WorldPos, WorldPos> moved) {
                if (!moving.id().equals(colony.id())) {
                    return () -> { };
                }
                return () -> remapped[0] = Fronts.of(moving).zonesIn(level).getFirst().cells().contains(next);
            }
        });
        try {
            ColonyData.find(server, colony.id()).orElseThrow().relocate(server,
                Map.of(WorldPos.of(level, old), WorldPos.of(level, next)));
            helper.assertTrue(remapped[0], "a drawn zone must move with the cells it covers");
            helper.assertTrue(ColonyFront.of(colony) != previous, "relocation must invalidate the front cache");
            helper.assertTrue(Fronts.of(colony).zonesIn(level).getFirst().id().equals(zone),
                "relocation must preserve zone identity");
        } finally {
            remove.run();
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void submittedWorkAndDirectUrgesReachTheColonyAndScopesClose(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        State state = colony.service(SCOPED, State.class).orElseThrow();
        var body = PersonBody.RESIDENT.get().create(level);
        try {
            var data = ColonyData.find(level.getServer(), colony.id()).orElseThrow();
            Urge urge = new Urge(SOURCES, Urge.NOW, true, () -> { throw new AssertionError("not executing"); });
            URGES.put(colony.id(), List.of(urge));
            var spec = io.github.izakyl.folkways.core.work.api.NodeSpec.of(UUID.randomUUID(), SOURCES,
                io.github.izakyl.folkways.core.work.api.WorkSite.at(level, helper.absolutePos(BlockPos.ZERO)),
                io.github.izakyl.folkways.core.world.api.Stances.WHEREVER,
                io.github.izakyl.folkways.core.work.api.Workload.Once.of(0)).done();
            var node = new io.github.izakyl.folkways.core.work.api.Node() {
                public io.github.izakyl.folkways.core.work.api.NodeSpec spec() { return spec; }
                public io.github.izakyl.folkways.core.work.api.Outcome commit(
                        net.minecraft.server.level.ServerLevel at,
                        io.github.izakyl.folkways.core.work.api.Worker who) {
                    return io.github.izakyl.folkways.core.work.api.Outcome.done();
                }
            };
            Grown work = Grown.of(node);
            List<io.github.izakyl.folkways.core.work.api.Ending> ended = new java.util.ArrayList<>();
            colony.submit(SOURCES, level.dimension(), work, (any, how) -> ended.add(how));
            helper.assertTrue(ended.isEmpty(), "submitted work must stand without a state hierarchy");
            var worker = Proxies.of(io.github.izakyl.folkways.core.work.api.Worker.class, (proxy, method, args) -> switch (method.getName()) {
                case "resident" -> body.resident();
                case "body" -> body;
                case "pack" -> body.pack();
                case "route" -> List.of(node);
                default -> throw new AssertionError(method.getName());
            });
            helper.assertTrue(data.works().urges(worker, colony.view(level)).stream()
                .anyMatch(felt -> felt.owner().equals(SOURCES) && felt.urge() == urge),
                "direct urge source must run without shared state");
            helper.assertTrue(colony.service(SOURCES, Object.class).isEmpty(),
                "direct contributions do not need a state object");
            data.works().pulse(level.getServer());
            helper.assertTrue(state.ticks.get() == 1, "optional tick callback runs");
            boolean setupClosed = false;
            try {
                state.context.tick(server -> { });
            } catch (IllegalStateException expected) {
                setupClosed = true;
            }
            helper.assertTrue(setupClosed, "retained setup context must reject late callbacks");
            boolean declaringClosed = false;
            try {
                declarations.urges(id("after_setup"), (owner, who, view) -> List.of());
            } catch (IllegalStateException expected) {
                declaringClosed = true;
            }
            helper.assertTrue(declaringClosed, "retained declaring event must reject late urges");
        } finally {
            URGES.remove(colony.id());
            body.discard();
            colony.raze();
        }
        helper.assertTrue(state.closed.get() == 1, "scope closes exactly once");
        helper.assertTrue(colony.service(SCOPED, State.class).isEmpty(), "closed state must be removed");
        helper.succeed();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("folkways_test", path);
    }
}
