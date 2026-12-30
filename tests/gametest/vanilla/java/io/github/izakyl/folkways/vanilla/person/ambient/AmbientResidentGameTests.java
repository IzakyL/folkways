package io.github.izakyl.folkways.vanilla.person.ambient;

import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.Founding;
import io.github.izakyl.folkways.core.resident.api.WorkGesture;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import io.github.izakyl.folkways.vanilla.person.ResidentMotion;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class AmbientResidentGameTests {
    private static final AmbientLife IDLE = resident -> Optional.empty();

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(AmbientResidentGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = AsyncWait.TIMEOUT_TICKS)
    public static void goesFromSceneToScene(GameTestHelper helper) {
        floor(helper);
        BlockPos bench = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos field = helper.absolutePos(new BlockPos(7, 1, 7));
        BlockPos bed = helper.absolutePos(new BlockPos(1, 1, 6));
        helper.getLevel().setBlock(bed, Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH)
            .setValue(BedBlock.PART, BedPart.FOOT), 2);
        helper.getLevel().setBlock(bed.north(), Blocks.RED_BED.defaultBlockState()
            .setValue(BedBlock.FACING, Direction.NORTH).setValue(BedBlock.PART, BedPart.HEAD), 2);
        var scenes = new ArrayDeque<>(List.of(
            AmbientScene.of(bench, 40, id("crafting")).facing(bench.west()).gesture(WorkGesture.SWING),
            AmbientScene.of(field, 40, id("tilling")).holding(new ItemStack(Items.IRON_HOE)),
            AmbientScene.of(bench, 40, ResourceLocation.parse("folkways_core:stowing")).carrying(new ItemStack(Items.BARREL)),
            AmbientScene.of(bed.south(), 20, id("sleeping")).facing(bed).gesture(WorkGesture.LIE),
            AmbientScene.of(bed.south(), 20, id("sleeping")).facing(bed).gesture(WorkGesture.LIE)));
        ResidentEntity resident = put(helper, new BlockPos(4, 1, 4), body -> Optional.ofNullable(scenes.poll()));
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, () -> resident.workMotion() == ResidentMotion.CRAFTING
                && resident.blockPosition().equals(bench), "work at the bench"))
            .thenWaitUntil(AsyncWait.until(helper, () -> resident.workMotion() == ResidentMotion.HOEING
                && resident.blockPosition().equals(field), "work in the field"))
            .thenExecute(() -> helper.assertTrue(resident.getMainHandItem().is(Items.IRON_HOE), "the hoe shows"))
            .thenWaitUntil(AsyncWait.until(helper, () -> resident.workMotion() == ResidentMotion.SERVING
                && resident.getMainHandItem().is(Items.BARREL), "a barrel carried in both arms"))
            .thenWaitUntil(AsyncWait.until(helper, resident::isSleeping, "going to bed"))
            .thenIdle(25)
            .thenExecute(() -> helper.assertTrue(resident.isSleeping(), "sleep goes on into the same scene"))
            .thenWaitUntil(AsyncWait.until(helper, () -> !resident.isSleeping(), "getting up when it is over"))
            .thenExecute(() -> {
                helper.assertTrue(resident.getMainHandItem().isEmpty() && resident.pack().isEmpty(),
                    "nothing shown was ever there");
                helper.assertTrue(drops(helper).isEmpty(), "nothing is left lying about");
            })
            .thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = AsyncWait.TIMEOUT_TICKS)
    public static void distinguishesFinishedScenesDeathAndDiscard(GameTestHelper helper) {
        floor(helper);
        BlockPos at = new BlockPos(4, 1, 4);
        BlockPos bench = helper.absolutePos(at);
        AmbientScene work = AmbientScene.of(bench, 5, id("crafting"));
        AmbientScene unreachable = AmbientScene.of(bench.above(10), 5, id("crafting"));
        AmbientScene last = AmbientScene.of(bench, 200, id("tilling"));
        ObservedLife life = new ObservedLife(work, unreachable, last);
        ResidentEntity resident = put(helper, at, life);
        ObservedLife passing = new ObservedLife();
        put(helper, new BlockPos(6, 1, 6), passing).discard();
        helper.assertTrue(passing.deaths == 0 && passing.removals.equals(List.of(RemovalReason.DISCARDED)),
            "discarding an idle resident only reports its removal");
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, () -> resident.workMotion() == ResidentMotion.HOEING,
                "returning from an unreachable scene"))
            .thenExecute(() -> {
                helper.assertTrue(life.results.equals(List.of(new Result(work, AmbientLife.Outcome.COMPLETED),
                    new Result(unreachable, AmbientLife.Outcome.UNREACHABLE))), "each scene reports its own result");
                resident.kill();
            })
            .thenWaitUntil(AsyncWait.until(helper, resident::isRemoved, "the body leaving the level"))
            .thenExecute(() -> {
                helper.assertTrue(life.results.size() == 3
                    && life.results.get(2).equals(new Result(last, AmbientLife.Outcome.INTERRUPTED)),
                    "the last scene was interrupted exactly once");
                helper.assertTrue(life.deaths == 1 && life.removals.equals(List.of(RemovalReason.KILLED)),
                    "death and removal are reported separately");
            })
            .thenSucceed();
    }

    private record Result(AmbientScene scene, AmbientLife.Outcome outcome) {
    }

    private static final class ObservedLife implements AmbientLife {
        private final ArrayDeque<AmbientScene> scenes;
        private final List<Result> results = new ArrayList<>();
        private final List<RemovalReason> removals = new ArrayList<>();
        private int deaths;

        ObservedLife(AmbientScene... scenes) {
            this.scenes = new ArrayDeque<>(List.of(scenes));
        }

        @Override
        public Optional<AmbientScene> next(ResidentEntity resident) {
            return Optional.ofNullable(scenes.poll());
        }

        @Override
        public void finished(ResidentEntity resident, AmbientScene scene, Outcome outcome) {
            results.add(new Result(scene, outcome));
        }

        @Override
        public void died(ResidentEntity resident, DamageSource cause) {
            deaths++;
        }

        @Override
        public void removed(ResidentEntity resident, RemovalReason reason) {
            removals.add(reason);
        }
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void belongsToNobodyAndIsNeverSaved(GameTestHelper helper) {
        floor(helper);
        ResidentEntity resident = put(helper, new BlockPos(4, 1, 4), IDLE);
        Colony colony = Founding.found(helper.getLevel().getServer(), "Neighbours", Optional.empty());
        Cleanup.on(helper, colony::raze);
        helper.assertTrue(Founding.enroll(colony, resident).isEmpty(), "an add-on cannot enroll it");
        helper.assertTrue(colony.hold(PersonContent.ID, Claimed.Entity.of(resident)).isEmpty(), "nor can the book");
        helper.assertTrue(colony.residents().isEmpty() && resident.colonyId().isEmpty(), "nobody joined");
        helper.assertFalse(resident.shouldBeSaved(), "saved with its chunk");
        helper.assertTrue(AmbientResidents.spawn(helper.getLevel(), resident.position(), resident.getUUID(), IDLE)
            .isEmpty(), "the same one is not put out twice");
        ResidentEntity ordinary = helper.spawn(io.github.izakyl.folkways.vanilla.person.PersonBody.RESIDENT.get(), 6, 1, 6);
        helper.assertTrue(ordinary.shouldBeSaved() && Founding.enroll(colony, ordinary).isPresent(),
            "other residents are as before");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = AsyncWait.TIMEOUT_TICKS)
    public static void defendsItselfAndLeavesNothingBehind(GameTestHelper helper) {
        floor(helper);
        BlockPos bench = helper.absolutePos(new BlockPos(1, 1, 1));
        ResidentEntity resident = put(helper, new BlockPos(1, 1, 1),
            body -> Optional.of(AmbientScene.of(bench, 40, id("crafting")).holding(new ItemStack(Items.STICK))));
        resident.pack().setItem(0, new ItemStack(Items.IRON_SWORD));
        Husk husk = helper.spawn(EntityType.HUSK, 7, 1, 7);
        husk.setHealth(6);
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, () -> husk.getTarget() == resident || !husk.isAlive(),
                "the husk to come for it"))
            .thenWaitUntil(AsyncWait.until(helper, () -> !husk.isAlive(), "it to win"))
            .thenWaitUntil(AsyncWait.until(helper, () -> resident.workMotion() == ResidentMotion.CRAFTING
                && resident.blockPosition().equals(bench) && resident.getMainHandItem().is(Items.STICK),
                "it to go back to work"))
            .thenExecute(() -> {
                helper.assertTrue(resident.pack().getItem(0).is(Items.IRON_SWORD), "the sword is put away");
                drops(helper).forEach(ItemEntity::discard);
                resident.kill();
            })
            .thenIdle(25)
            .thenExecute(() -> helper.assertTrue(resident.isRemoved() && drops(helper).isEmpty(), "it leaves nothing"))
            .thenSucceed();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("folkways_vanilla", path);
    }

    private static ResidentEntity put(GameTestHelper helper, BlockPos at, AmbientLife life) {
        ResidentEntity resident = AmbientResidents.spawn(helper.getLevel(),
            Vec3.atBottomCenterOf(helper.absolutePos(at)), UUID.randomUUID(), life).orElseThrow();
        Cleanup.on(helper, resident::discard);
        return resident;
    }

    private static List<ItemEntity> drops(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class,
            new AABB(helper.absolutePos(new BlockPos(4, 1, 4))).inflate(8));
    }

    private static void floor(GameTestHelper helper) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                helper.setBlock(x, 0, z, Blocks.STONE);
                if (x == 0 || z == 0 || x == 8 || z == 8) {
                    helper.setBlock(x, 1, z, Blocks.STONE);
                    helper.setBlock(x, 2, z, Blocks.STONE);
                }
            }
        }
    }
}
