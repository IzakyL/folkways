package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.facility.api.Appointment;
import io.github.izakyl.folkways.core.facility.api.Post;
import io.github.izakyl.folkways.core.facility.api.Posts;
import io.github.izakyl.folkways.core.facility.api.control.PostKey;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.Participations;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.work.api.Disposition;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.NodeState;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** How a resident comes to hold a post, and when needs, the clock and the player take them from it. */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PostTenureGameTests {
    private static final ResourceLocation OWNER = ResourceLocation.fromNamespaceAndPath("folkways_core", "tenure_test");
    // Longer than any deadline ordinary work has to be put down.
    private static final int A_WHILE = 120;
    private static final Map<UUID, Place> PLACES = new HashMap<>();
    private static final Map<UUID, Urge> FELT = new HashMap<>();

    @SubscribeEvent
    public static void declare(Declaring event) {
        event.urges(OWNER, (colony, who, view) -> Optional.ofNullable(FELT.get(who.resident().id())).stream().toList());
        Participations.register(PersonBody.ID, Stake.urge(OWNER), Participation.ALWAYS);
        Posts.register((level, colony) -> Optional.ofNullable(PLACES.get(colony.id()))
            .filter(place -> place.exists).map(place -> place.post).stream().toList());
        Posts.appoint(OWNER, (colony, who, view) -> Optional.ofNullable(PLACES.get(colony.id()))
            .filter(place -> who.resident().id().equals(place.appointed))
            .map(place -> new Appointment(OWNER, () -> place.posts().duty(place.post, () -> place.exists),
                Urge.Priority.ORDINARY, Appointment.LOWEST, Urge.Hours.WORK)).stream().toList());
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(PostTenureGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 800)
    public static void theEndOfTheShiftWaitsForAStoppingPoint(GameTestHelper helper) {
        Place place = new Place(helper, Post.Staffing.STANDING);
        Body body = place.resident(3);
        place.staffed(helper.startSequence(), body)
            .thenExecute(() -> {
                place.underWay = true;
                place.scene.offDuty(body);
            })
            .thenExecuteFor(A_WHILE, () -> place.assertHeld(body, "off duty the resident finishes what is under way"))
            .thenExecute(() -> place.underWay = false)
            .thenWaitUntil(() -> helper.assertTrue(place.holder().isEmpty(), "then the resident leaves the post"))
            .thenExecuteFor(40, () -> helper.assertTrue(place.holder().isEmpty(), "and is not sent back off duty"))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 800)
    public static void backOnDutyTheResidentNoLongerLeaves(GameTestHelper helper) {
        Place place = new Place(helper, Post.Staffing.STANDING);
        Body body = place.resident(3);
        place.staffed(helper.startSequence(), body)
            .thenExecute(() -> {
                place.underWay = true;
                place.scene.offDuty(body);
            })
            .thenIdle(40)
            .thenExecute(() -> place.scene.onDuty(body))
            .thenIdle(2)
            .thenExecute(() -> place.underWay = false)
            .thenExecuteFor(40, () -> place.assertHeld(body, "the shift began again before the stopping point"))
            .thenExecute(() -> helper.assertValueEqual(place.left, 0, "the post was never left"))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1000)
    public static void aNeedThatCanWaitIsSeenToAtAStoppingPointAndThePostIsKept(GameTestHelper helper) {
        Place place = new Place(helper, Post.Staffing.STANDING);
        Body body = place.resident(3);
        Body other = place.resident(1);
        place.scene.offDuty(other);
        Errand errand = new Errand(place.at(9));
        place.staffed(helper.startSequence(), body)
            .thenExecute(() -> {
                place.underWay = true;
                place.scene.onDuty(other);
                FELT.put(body.id(), errand.urge(Urge.SPARE, Disposition.SUSPEND));
            })
            .thenExecuteFor(A_WHILE, () -> {
                place.assertHeld(body, "the need waits");
                helper.assertFalse(errand.begun, "the need waits");
            })
            .thenExecute(() -> place.underWay = false)
            .thenWaitUntil(() -> {
                helper.assertFalse(place.holder().filter(other.id()::equals).isPresent(), "nobody else takes the post");
                helper.assertTrue(errand.done, "the resident sees to the need");
            })
            .thenExecute(() -> FELT.remove(body.id()))
            .thenWaitUntil(() -> {
                helper.assertFalse(place.holder().filter(other.id()::equals).isPresent(), "nobody else takes the post");
                place.assertHeld(body, "and comes back to the same post");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 600)
    public static void aPressingNeedDoesNotWait(GameTestHelper helper) {
        Place place = new Place(helper, Post.Staffing.STANDING);
        Body body = place.resident(3);
        Errand errand = new Errand(place.at(9));
        long[] felt = {0};
        place.staffed(helper.startSequence(), body)
            .thenExecute(() -> {
                place.underWay = true;
                felt[0] = helper.getTick();
                FELT.put(body.id(), errand.urge(Urge.DIRE, Disposition.SUSPEND));
            })
            .thenWaitUntil(() -> helper.assertTrue(place.holder().isEmpty(), "the resident leaves at once"))
            .thenExecute(() -> helper.assertTrue(helper.getTick() - felt[0] <= 5, "danger waits for nothing"))
            .thenWaitUntil(() -> helper.assertTrue(errand.done, "the resident gets to safety"))
            .thenExecute(() -> FELT.remove(body.id()))
            .thenWaitUntil(() -> place.assertHeld(body, "and comes back to the same post"))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1000)
    public static void whoeverStepsDownForRestIsReplaced(GameTestHelper helper) {
        Place place = new Place(helper, Post.Staffing.STANDING);
        Body body = place.resident(3);
        Body other = place.resident(1);
        place.scene.offDuty(other);
        Errand errand = new Errand(place.at(9));
        errand.length = 400;
        place.staffed(helper.startSequence(), body)
            .thenExecute(() -> {
                place.scene.onDuty(other);
                FELT.put(body.id(), errand.urge(Urge.SPARE, Disposition.END));
            })
            .thenWaitUntil(() -> place.assertHeld(other, "somebody else is found for the post"))
            .thenExecute(() -> helper.assertTrue(errand.begun && !errand.done, "while the first still rests"))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 600)
    public static void aPostNoLongerWantedWaitsAndOneThatIsGoneDoesNot(GameTestHelper helper) {
        Place place = new Place(helper, Post.Staffing.ON_DEMAND);
        Body body = place.resident(3);
        Runnable[] asked = {place.posts().request(place.post.key())};
        place.staffed(helper.startSequence(), body)
            .thenExecute(() -> {
                place.underWay = true;
                asked[0].run();
            })
            .thenExecuteFor(A_WHILE, () -> place.assertHeld(body, "nobody is wanted, but something is under way"))
            .thenExecute(() -> place.underWay = false)
            .thenWaitUntil(() -> helper.assertTrue(place.holder().isEmpty(), "then the resident leaves"))
            .thenExecute(() -> asked[0] = place.posts().request(place.post.key()))
            .thenWaitUntil(() -> place.assertHeld(body, "asked for again, the post is taken again"))
            .thenExecute(() -> {
                place.underWay = true;
                place.exists = false;
            })
            .thenIdle(5)
            .thenExecute(() -> helper.assertTrue(place.holder().isEmpty(), "a post that is gone holds nobody"))
            .thenSucceed();
    }

    // The offer is dropped while nobody can take it, and a fresh one is made. The dropped one must not come back to
    // hold the only resident there is.
    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 800)
    public static void aPostNobodyCouldTakeForAWhileIsTakenAfterwards(GameTestHelper helper) {
        Place place = new Place(helper, Post.Staffing.STANDING);
        Body body = place.resident(1);
        UUID[] offered = {null};
        helper.startSequence()
            .thenWaitUntil(() -> {
                offered[0] = place.posts().offered(place.post.key()).orElse(null);
                helper.assertTrue(offered[0] != null && place.scene.told().contains("walking"),
                    "the resident is on the way to the post" + place.scene.told());
            })
            .thenExecute(() -> {
                helper.assertTrue(place.holder().isEmpty(), "nobody has taken the post yet");
                place.scene.offDuty(body);
            })
            .thenWaitUntil(() -> helper.assertFalse(place.posts().offered(place.post.key())
                .filter(offered[0]::equals).isPresent(), "the offer is dropped" + place.scene.told()))
            .thenIdle(40)
            .thenExecute(() -> place.scene.onDuty(body))
            .thenWaitUntil(() -> place.assertHeld(body, "back on duty the resident takes the post"))
            .thenExecuteFor(40, () -> helper.assertValueEqual(
                place.scene.census().phases().getOrDefault(NodeState.PENDING, 0), 0,
                "duties still planned beside the one held:" + place.scene.told()))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 600)
    public static void whatTheOccupantCarriesOutKeepsThemThere(GameTestHelper helper) {
        Place place = new Place(helper, Post.Staffing.STANDING);
        Body body = place.resident(3);
        Runnable[] done = {() -> { }};
        place.staffed(helper.startSequence(), body)
            .thenExecute(() -> {
                done[0] = place.posts().engage(place.post.key());
                place.scene.offDuty(body);
            })
            .thenExecuteFor(A_WHILE, () -> place.assertHeld(body, "a run in progress is finished first"))
            .thenExecute(() -> done[0].run())
            .thenWaitUntil(() -> helper.assertTrue(place.holder().isEmpty(), "then the resident leaves"))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 600)
    public static void anAppointedResidentTakesThePostHoweverFarOff(GameTestHelper helper) {
        Place place = new Place(helper, Post.Staffing.ON_DEMAND);
        Body far = place.resident(1);
        place.resident(12);
        place.appointed = far.id();
        place.staffed(helper.startSequence(), far)
            .thenExecute(() -> {
                place.underWay = true;
                place.appointed = null;
            })
            .thenExecuteFor(A_WHILE, () -> place.assertHeld(far, "no longer appointed, the resident still finishes"))
            .thenExecute(() -> place.underWay = false)
            .thenWaitUntil(() -> helper.assertTrue(place.holder().isEmpty(), "then leaves the post"))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 600)
    public static void whoeverIsFoundInThePostOffDutyFinishesWhatIsUnderWay(GameTestHelper helper) {
        Place place = new Place(helper, Post.Staffing.STANDING, false);
        Body body = place.resident(15);
        place.scene.offDuty(body);
        place.found = body.id();
        place.underWay = true;
        place.open();
        place.staffed(helper.startSequence(), body)
            .thenExecuteFor(A_WHILE, () -> place.assertHeld(body, "a driver found on the way drives on"))
            .thenExecute(() -> place.underWay = false)
            .thenWaitUntil(() -> helper.assertTrue(place.holder().isEmpty(), "then the resident leaves"))
            .thenExecuteFor(40, () -> helper.assertTrue(place.holder().isEmpty(), "and stays off the post"))
            .thenSucceed();
    }

    /** One post along the scene, whose occupant is busy while something is under way there. */
    private static final class Place implements Post.Station {
        final ShiftScene scene;
        final Post post;
        final GameTestHelper helper;
        boolean exists = true;
        boolean underWay;
        int left;
        UUID appointed;
        UUID found;

        Place(GameTestHelper helper, Post.Staffing staffing) {
            this(helper, staffing, true);
        }

        Place(GameTestHelper helper, Post.Staffing staffing, boolean open) {
            this.helper = helper;
            scene = new ShiftScene(helper);
            WorldPos at = at(15);
            post = new Post(new PostKey(OWNER, scene.colony.id(), "post"), new WorkSite.AtBlock(at), Stances.at(at),
                ref -> false, new Post.Demand(staffing), this);
            if (open) {
                open();
            }
            Cleanup.on(helper, () -> PLACES.remove(scene.colony.id()));
        }

        void open() {
            PLACES.put(scene.colony.id(), this);
        }

        WorldPos at(int x) {
            return WorldPos.of(scene.level, helper.absolutePos(new BlockPos(x, 1, 3)));
        }

        Posts posts() {
            return Posts.of(scene.colony).orElseThrow();
        }

        Body resident(int x) {
            ResidentEntity mob = PersonBody.RESIDENT.get().create(scene.level);
            Body body = scene.join(mob, PersonContent.ID, x);
            mob.joinColony(scene.colony.id());
            scene.onDuty(body);
            Cleanup.on(helper, () -> FELT.remove(body.id()));
            return body;
        }

        Optional<UUID> holder() {
            return posts().occupant(scene.level, post).map(worker -> worker.resident().id());
        }

        void assertHeld(Body body, String why) {
            helper.assertValueEqual(holder(), Optional.of(body.id()), why + scene.told());
        }

        GameTestSequence staffed(GameTestSequence sequence, Body body) {
            return sequence.thenWaitUntil(() -> assertHeld(body, "the resident takes the post"));
        }

        @Override
        public Optional<UUID> worker() {
            return Optional.ofNullable(found);
        }

        @Override
        public boolean atStoppingPoint(ServerLevel level, Post post, Mob body) {
            return !underWay;
        }

        @Override
        public void leave(Mob body) {
            left++;
        }
    }

    /** Something a resident goes and does for themselves. */
    private static final class Errand {
        final WorldPos at;
        int length = 20;
        boolean begun;
        boolean done;

        Errand(WorldPos at) {
            this.at = at;
        }

        Urge urge(double weight, Disposition disposition) {
            return new Urge(OWNER, weight, true, () -> new Node() {
                private final NodeSpec spec = NodeSpec.of(UUID.randomUUID(), OWNER, new WorkSite.AtBlock(at),
                    Stances.at(at), Workload.Once.of(length)).done();

                {
                    begun = true;
                }

                @Override
                public NodeSpec spec() {
                    return spec;
                }

                @Override
                public Outcome commit(ServerLevel world, Worker worker) {
                    done = true;
                    return Outcome.done();
                }
            }).withPreemption(disposition);
        }
    }
}
