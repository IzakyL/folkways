package io.github.izakyl.folkways.vanilla.carts;

import com.jusipat.astikorcartsredux.entity.AbstractCargoCart;
import io.github.izakyl.folkways.core.colony.api.ClaimRelease;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.command.combat.command.ResidentCommands;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.resident.api.Locomotions;
import io.github.izakyl.folkways.core.resident.api.WorkingHours;
import io.github.izakyl.folkways.core.runtime.LaborFixture;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.testing.Levels;
import io.github.izakyl.folkways.core.work.api.WorkExertion;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import io.github.izakyl.folkways.vanilla.person.living.LivingContent;
import io.github.izakyl.folkways.vanilla.person.walk.BreathingPresence;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.level.SleepFinishedTimeEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A hand cart's puller has something else to see to halfway along the line. Each test sets the clock, so each has its own batch. */
@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class CartRestGameTests {
    private static final TicketType<UUID> TICKING =
        TicketType.create("folkways_vanilla_cart_rest_test", Comparator.<UUID>naturalOrder());
    private static final int LENGTH = 24;
    private static final int LOAD = 40;
    private static final long NOON = 6000;
    private static final long NIGHT = 13500;

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(CartRestGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", batch = "cart_rest_fixed", timeoutTicks = 3000)
    public static void aPullerOnFixedHoursLeavesTheCartAndCarriesOnNextShift(GameTestHelper helper) {
        sleepHalfway(new Scene(helper), WorkingHours.DEFAULT);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", batch = "cart_rest_flexible", timeoutTicks = 3000)
    public static void aPullerOnFlexibleHoursLeavesTheCartAndCarriesOnAfterSleep(GameTestHelper helper) {
        sleepHalfway(new Scene(helper), WorkingHours.FLEXIBLE);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", batch = "cart_rest_meal", timeoutTicks = 2000)
    public static void aMealLeavesTheCartStandingAndTheLapGoesOnAfterIt(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        scene.body.pack().setItem(0, new ItemStack(Items.BREAD));
        int[] lap = {0};
        helper.startSequence()
            .thenWaitUntil(scene::assertHalfway)
            .thenExecute(() -> {
                lap[0] = scene.state.lapNumber;
                WorkExertion.performed(scene.body, 1000, 0, 0);
            })
            .thenWaitUntil(() -> helper.assertTrue(scene.doing(LivingContent.EATING), "hunger interrupts" + scene.told()))
            .thenExecute(() -> {
                helper.assertFalse(CartLinks.hitched(scene.cart), "the cart is let go for the meal" + scene.told());
                scene.assertLoaded();
            })
            .thenWaitUntil(() -> scene.assertCarriedOn(lap[0]))
            .thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", batch = "cart_rest_shift", timeoutTicks = 2000)
    public static void theEndOfAShiftLeavesTheCartToTheNextHauler(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        int[] lap = {0};
        ResidentEntity[] next = {null};
        helper.startSequence()
            .thenWaitUntil(scene::assertHalfway)
            .thenExecute(() -> {
                lap[0] = scene.state.lapNumber;
                Levels.hours(scene.colony, scene.body.id(), Optional.of(new WorkingHours(12500, 23500)));
                next[0] = scene.join(scene.start.offset(4, 0, 2));
            })
            .thenIdle(2)
            .thenExecute(() -> helper.assertTrue(scene.cart.getPulling() != scene.body,
                "nobody off duty keeps a cart in hand" + scene.told()))
            .thenWaitUntil(() -> helper.assertTrue(scene.cart.getPulling() == next[0],
                "another hauler takes the cart in hand" + scene.told()))
            .thenWaitUntil(() -> scene.assertCarriedOn(lap[0]))
            .thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", batch = "cart_rest_return", timeoutTicks = 2000)
    public static void thePullerTurnsRoundPastItsOwnCart(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(scene.state.lapNumber == 1 && scene.along() < LineState.AT_STATION,
                "the cart is drawn back to the first station" + scene.told()))
            .thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", batch = "cart_rest_order", timeoutTicks = 1000)
    public static void thePlayersOrderKeepsTheCartInHand(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        BlockPos goal = scene.start.offset(4, 0, 0);
        helper.startSequence()
            .thenWaitUntil(scene::assertHalfway)
            .thenExecute(() -> ResidentCommands.of(scene.colony).move(scene.body, WorldPos.of(scene.level, goal)))
            .thenWaitUntil(() -> {
                helper.assertTrue(scene.pulled(), "the ordered resident goes on drawing the cart" + scene.told());
                helper.assertTrue(scene.body.blockPosition().distSqr(goal) <= 2, "the order is carried out" + scene.told());
            })
            .thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", batch = "cart_rest_reload", timeoutTicks = 1000)
    public static void aPullerOffDutyLetsGoOfTheCartItWasSavedWith(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        helper.startSequence()
            .thenWaitUntil(scene::assertHalfway)
            .thenExecute(() -> {
                scene.reload();
                Levels.hours(scene.colony, scene.body.id(), Optional.of(new WorkingHours(12500, 23500)));
            })
            .thenWaitUntil(() -> helper.assertTrue(scene.pulled(), "the cart is hitched again on loading" + scene.told()))
            .thenExecute(scene::resume)
            .thenIdle(3)
            .thenExecute(() -> {
                helper.assertFalse(CartLinks.hitched(scene.cart), "off duty it lets go of the cart" + scene.told());
                helper.assertTrue(scene.body.locomotion().id().equals(Locomotions.WALKING), "and walks bare again");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", batch = "cart_rest_drowning", timeoutTicks = 1000)
    public static void aDrowningPullerLetsGoOfTheCart(GameTestHelper helper) {
        drown(new Scene(helper), false);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", batch = "cart_rest_drowning_order", timeoutTicks = 1000)
    public static void aDrowningPullerLetsGoOfTheCartUnderAnOrderToo(GameTestHelper helper) {
        drown(new Scene(helper), true);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", batch = "cart_rest_departure", timeoutTicks = 1000)
    public static void aPullerLeavingTheColonyLeavesTheCart(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        helper.startSequence()
            .thenWaitUntil(scene::assertHalfway)
            .thenExecute(() -> scene.colony.release(scene.colony.claimOf(scene.body.id()).orElseThrow().id(),
                ClaimRelease.LET_GO))
            .thenIdle(3)
            .thenExecute(() -> helper.assertFalse(CartLinks.hitched(scene.cart), "the cart stays behind" + scene.told()))
            .thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", batch = "cart_rest_wall", timeoutTicks = 1000)
    public static void aPullerAgainstAWallDrawsTheCartOn(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        int[] lap = {0};
        helper.startSequence()
            .thenWaitUntil(scene::assertHalfway)
            .thenExecute(() -> {
                lap[0] = scene.state.lapNumber;
                // Between the house and the line: the cart cannot follow along the wall, only out from it.
                scene.body.getNavigation().stop();
                scene.body.moveTo(scene.start.offset(12, 0, 3).getBottomCenter());
                scene.cart.moveTo(scene.start.offset(11, 0, 2).getBottomCenter());
                scene.replan();
                helper.assertTrue(scene.pulled(), "the cart is still in hand" + scene.told());
            })
            .thenWaitUntil(() -> scene.assertCarriedOn(lap[0]))
            .thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", batch = "cart_rest_alley", timeoutTicks = 1000)
    public static void aPullerComingOutOfAnAlleyDrawsTheCartOn(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        BlockPos alley = scene.start.offset(8, 0, 5);
        for (BlockPos at : BlockPos.betweenClosed(alley.offset(-1, 0, -3), alley.offset(1, 2, 1))) {
            if (at.getX() != alley.getX() || at.getZ() > alley.getZ()) {
                scene.level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
            }
        }
        int[] lap = {0};
        helper.startSequence()
            .thenWaitUntil(scene::assertHalfway)
            .thenExecute(() -> {
                lap[0] = scene.state.lapNumber;
                scene.cart.setPulling(null);
                scene.body.getNavigation().stop();
                scene.body.moveTo(alley.getBottomCenter());
            })
            .thenWaitUntil(() -> helper.assertFalse(scene.pulled(), "the cart is let go" + scene.told()))
            .thenWaitUntil(() -> helper.assertTrue(scene.pulled(), "the cart is taken in hand again" + scene.told()))
            // The work laid out before the hitch may carry the puller off; a plan made after it has to as well.
            .thenExecute(scene::replan)
            .thenWaitUntil(() -> scene.assertCarriedOn(lap[0]))
            .thenSucceed();
    }

    private static void drown(Scene scene, boolean ordered) {
        GameTestHelper helper = scene.helper;
        boolean[] escaping = {false};
        helper.onEachTick(() -> escaping[0] |= scene.doing(BreathingPresence.ID));
        helper.startSequence()
            .thenWaitUntil(scene::assertHalfway)
            .thenExecute(() -> {
                if (ordered) {
                    ResidentCommands.of(scene.colony).move(scene.body, WorldPos.of(scene.level, scene.body.blockPosition()));
                }
            })
            .thenIdle(5)
            .thenExecute(() -> {
                helper.assertTrue(scene.pulled(), "the cart is in hand" + scene.told());
                BlockPos at = scene.body.blockPosition();
                for (BlockPos wet : BlockPos.betweenClosed(at.offset(-3, 0, -3), at.offset(3, 2, 3))) {
                    scene.level.setBlock(wet, Blocks.WATER.defaultBlockState(), 2 | 16);
                }
                scene.body.setAirSupply(100);
            })
            .thenWaitUntil(() -> helper.assertTrue(escaping[0], "the resident makes for air" + scene.told()))
            .thenExecute(() -> helper.assertFalse(CartLinks.hitched(scene.cart), "without the cart" + scene.told()))
            .thenSucceed();
    }

    private static void sleepHalfway(Scene scene, WorkingHours hours) {
        GameTestHelper helper = scene.helper;
        Levels.hours(scene.colony, scene.body.id(), Optional.of(hours));
        int[] lap = {0};
        Vec3[] left = {Vec3.ZERO};
        helper.startSequence()
            .thenWaitUntil(scene::assertHalfway)
            .thenExecute(() -> {
                lap[0] = scene.state.lapNumber;
                left[0] = scene.cart.position();
                scene.tire();
                scene.level.setDayTime(NIGHT);
            })
            .thenWaitUntil(() -> helper.assertTrue(scene.body.isSleeping(), "the puller goes to bed" + scene.told()))
            .thenIdle(5)
            .thenExecute(() -> {
                helper.assertTrue(scene.body.isSleeping() && scene.cart.getPulling() == null
                    && CartLinks.pulling(scene.body).isEmpty(), "nobody in bed has a cart in hand" + scene.told());
                helper.assertTrue(scene.body.locomotion().id().equals(Locomotions.WALKING), "the puller walks bare again");
                helper.assertTrue(scene.cart.position().distanceTo(left[0]) < 3,
                    "the cart stays where it was let go: " + left[0] + scene.told());
                scene.assertLoaded();
                long morning = 24000 + NOON;
                NeoForge.EVENT_BUS.post(new SleepFinishedTimeEvent(scene.level, morning, morning));
                scene.level.setDayTime(morning);
            })
            .thenWaitUntil(() -> helper.assertTrue(scene.pulled(), "the cart is taken in hand again" + scene.told()))
            .thenWaitUntil(() -> scene.assertCarriedOn(lap[0]))
            .thenSucceed();
    }

    /** A line past a house whose door lets a resident through, but no cart. */
    private static final class Scene {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final BlockPos start;
        private final Colony colony;
        private ResidentEntity body;
        private AbstractCargoCart cart;
        private final LineState state;
        private LaborFixture labor;
        private final List<ResidentEntity> residents = new ArrayList<>();
        private boolean open = true;

        private Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            start = helper.absolutePos(new BlockPos(2, 1, 2)).above(40);
            BlockPos low = start.offset(-4, -1, -4);
            BlockPos high = start.offset(LENGTH + 4, 3, 10);
            for (BlockPos at : BlockPos.betweenClosed(low, high)) {
                level.setBlockAndUpdate(at, at.getY() == low.getY() ? Blocks.STONE.defaultBlockState()
                    : Blocks.AIR.defaultBlockState());
            }
            // The line runs on past the chunks the template keeps ticking.
            UUID ticket = UUID.randomUUID();
            List<ChunkPos> chunks = ChunkPos.rangeClosed(new ChunkPos(low), new ChunkPos(high)).toList();
            chunks.forEach(chunk -> level.getChunkSource().addRegionTicket(TICKING, chunk, 2, ticket, true));
            BlockPos bed = start.offset(12, 0, 7);
            for (BlockPos at : BlockPos.betweenClosed(bed.offset(-2, 0, -3), bed.offset(2, 2, 3))) {
                boolean wall = Math.abs(at.getX() - bed.getX()) == 2 || Math.abs(at.getZ() - bed.getZ()) == 3
                    || at.getY() == bed.getY() + 2;
                if (wall) {
                    level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
                }
            }
            var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
            level.setBlockAndUpdate(bed.north(3), door);
            level.setBlockAndUpdate(bed.north(3).above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
            var bedding = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
            level.setBlockAndUpdate(bed, bedding.setValue(BedBlock.PART, BedPart.FOOT));
            level.setBlockAndUpdate(bed.south(), bedding.setValue(BedBlock.PART, BedPart.HEAD));

            var cycle = level.getGameRules().getRule(GameRules.RULE_DAYLIGHT);
            boolean cycled = cycle.get();
            long time = level.getDayTime();
            cycle.set(true, level.getServer());
            level.setDayTime(NOON);

            colony = Colonies.mint(level.getServer());
            colony.hold(LivingContent.BED, new Claimed.Block(WorldPos.of(level, bed))).orElseThrow();
            body = join(start.offset(1, 0, 1));
            var path = ColonyFront.of(colony).addPath(level, CartsPlugin.LINE, List.of(start, start.east(LENGTH)),
                ColonySettings.empty()
                    .with(CartsPlugin.CART.key(), new ColonySettings.Value.Choice(Line.Kind.HAND.entity()))
                    .with(CartsPlugin.ROUND.key(), new ColonySettings.Value.Choice(CartsPlugin.OPEN))).orElseThrow();
            cart = (AbstractCargoCart) BuiltInRegistries.ENTITY_TYPE.get(Line.Kind.HAND.entity()).create(level);
            cart.moveTo(start.getBottomCenter());
            level.addFreshEntity(cart);
            colony.hold(CartsPlugin.OWNER, Claimed.Entity.of(cart)).orElseThrow();
            CartLines lines = colony.service(CartsPlugin.OWNER, CartLines.class).orElseThrow();
            lines.placed(path.id(), cart.getUUID());
            state = lines.state(path.id()).orElseThrow();
            cart.setItem(0, new ItemStack(Items.COBBLESTONE, LOAD));
            var sent = new LineState.Consignment(UUID.randomUUID(), ItemSpec.of(Items.COBBLESTONE), LOAD, 0, 1);
            sent.loaded = true;
            state.aboard.put(sent.id, sent);

            labor = new LaborFixture(colony, level);
            helper.onEachTick(() -> {
                if (open) {
                    labor.tick();
                }
            });
            Cleanup.on(helper, () -> {
                open = false;
                labor.close();
                cart.discard();
                residents.forEach(ResidentEntity::discard);
                colony.raze();
                for (BlockPos at : BlockPos.betweenClosed(low, high)) {
                    level.setBlock(at, Blocks.AIR.defaultBlockState(), 2 | 16);
                }
                chunks.forEach(chunk -> level.getChunkSource().removeRegionTicket(TICKING, chunk, 2, ticket, true));
                level.setDayTime(time);
                cycle.set(cycled, level.getServer());
            });
        }

        /** The resident and its cart leave the world and come back, with nothing remembered but what is saved. */
        private void reload() {
            open = false;
            labor.close();
            var person = body.saveWithoutId(new CompoundTag());
            var hitched = cart.saveWithoutId(new CompoundTag());
            cart.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            body.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            residents.remove(body);
            body = PersonBody.RESIDENT.get().create(level);
            body.load(person);
            level.addFreshEntity(body);
            residents.add(body);
            cart = (AbstractCargoCart) cart.getType().create(level);
            cart.load(hitched);
            level.addFreshEntity(cart);
        }

        private void resume() {
            labor = new LaborFixture(colony, level);
            open = true;
        }

        /** Labour starts over, with no work in hand or laid out. */
        private void replan() {
            labor.close();
            resume();
        }

        private ResidentEntity join(BlockPos at) {
            ResidentEntity resident = PersonBody.RESIDENT.get().create(level);
            // Traits are drawn at random, and some change when a need interrupts work.
            var saved = resident.saveWithoutId(new CompoundTag());
            saved.put("innate_traits", new ListTag());
            resident.load(saved);
            resident.moveTo(at.getBottomCenter());
            level.addFreshEntity(resident);
            residents.add(resident);
            colony.hold(PersonContent.ID, Claimed.Entity.of(resident)).orElseThrow();
            return resident;
        }

        private boolean doing(ResourceLocation what) {
            return body.doing().filter(doing -> doing.what().equals(what)
                || doing.toward().filter(what::equals).isPresent()).isPresent();
        }

        private boolean pulled() {
            return cart.getPulling() == body && CartLinks.pulling(body).filter(cart::equals).isPresent();
        }

        private double along() {
            return cart.getX() - start.getBottomCenter().x;
        }

        /** Tired enough to go to bed at night, not so tired as to drop everything. */
        private void tire() {
            WorkExertion.performed(body, 0, 0, 1000);
        }

        private void assertHalfway() {
            helper.assertTrue(pulled() && along() > 8, "the resident draws the cart along the line" + told());
        }

        private void assertCarriedOn(int lap) {
            helper.assertTrue(state.lapNumber == lap, "the lap left halfway is carried on: " + lap + told());
            helper.assertTrue(along() > LENGTH - LineState.AT_STATION, "the cart reaches the far station" + told());
            assertLoaded();
        }

        private void assertLoaded() {
            helper.assertTrue(cart.countItem(Items.COBBLESTONE) == LOAD && state.aboard.size() == 1,
                "the goods stay aboard, and booked: " + cart.countItem(Items.COBBLESTONE) + told());
        }

        private String told() {
            return " body=" + body.position() + " doing=" + body.doing() + " balk=" + body.balk() + " cart="
                + cart.position() + " pulling=" + (cart.getPulling() != null) + " lap=" + state.lapNumber + " open="
                + state.open.size();
        }
    }
}
