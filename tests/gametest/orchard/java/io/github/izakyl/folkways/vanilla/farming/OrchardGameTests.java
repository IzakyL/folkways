package io.github.izakyl.folkways.vanilla.farming;

import com.crazydatavolt.kaleidoscopeorchard.block.FruitLeavesBlock;
import com.crazydatavolt.kaleidoscopeorchard.register.BlockRegister;
import com.crazydatavolt.kaleidoscopeorchard.register.ItemRegister;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.PastDay;
import io.github.izakyl.folkways.core.front.api.Settings;
import io.github.izakyl.folkways.core.front.api.ZoneView;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.testing.TestWorker;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.internal.Commit;
import io.github.izakyl.folkways.core.work.support.Leaves;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.cookery.orchard.OrchardSupport;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class OrchardGameTests {

    @SubscribeEvent
    public static void declare(Declaring event) {
        OrchardSupport.register();
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(OrchardGameTests.class);
    }

    // An orange tree is the fruit-tree sapling grafted with an orange: both go into the ground, and neither without
    // the other.
    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aGraftedSaplingIsPlantedWithItsFruit(GameTestHelper helper) {
        try (Rig rig = new Rig(helper)) {
            Crop crop = rig.crop(BlockRegister.ORANGE_SAPLING_BLOCK.get());
            helper.assertTrue(crop.habit() instanceof Habit.Tree, "an orange sapling grows into a tree");
            helper.assertTrue(crop.seed() == ItemRegister.FRUIT_TREE_SAPLING.get(),
                "it is planted from the fruit-tree sapling");
            rig.pack.setItem(0, new ItemStack(ItemRegister.FRUIT_TREE_SAPLING.get()));
            helper.assertFalse(Commit.run(rig.level(), rig.plant(crop), rig.worker) instanceof Outcome.Done,
                "no orange, no orange tree");
            helper.assertTrue(rig.level().getBlockState(rig.ground.above()).isAir(), "nothing is planted bare");
            helper.assertValueEqual(Goods.countIn(rig.pack, ItemSpec.of(BuiltInRegistries.ITEM.getKey(
                ItemRegister.FRUIT_TREE_SAPLING.get()))), 1L, "the sapling is kept");
            rig.pack.setItem(1, new ItemStack(ItemRegister.ORANGE.get(), 2));
            helper.assertTrue(Commit.run(rig.level(), rig.plant(crop), rig.worker) instanceof Outcome.Done,
                "a sapling and an orange plant an orange tree");
            helper.assertTrue(rig.level().getBlockState(rig.ground.above()).is(BlockRegister.ORANGE_SAPLING_BLOCK.get()),
                "the grafted sapling stands");
            helper.assertValueEqual(Goods.countIn(rig.pack, ItemSpec.of(BuiltInRegistries.ITEM.getKey(
                ItemRegister.FRUIT_TREE_SAPLING.get()))), 0L, "the sapling is spent");
            helper.assertValueEqual(Goods.countIn(rig.pack, ItemSpec.of(BuiltInRegistries.ITEM.getKey(
                ItemRegister.ORANGE.get()))), 1L, "one orange is spent");
        }
        helper.succeed();
    }

    // A fruit tree is offered twice: felled whole, or picked of its ripe fruit and left to bear again.
    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void pickingTakesRipeFruitAndLeavesTheTree(GameTestHelper helper) throws ReflectiveOperationException {
        try (Rig rig = new Rig(helper)) {
            Tree tree = rig.tree(BlockRegister.ORANGE_LEAVES_BLOCK.get());
            ResourceLocation orange = BuiltInRegistries.BLOCK.getKey(BlockRegister.ORANGE_SAPLING_BLOCK.get());
            helper.assertTrue(Crop.sowable().containsAll(List.of(orange.withSuffix("/fell"), orange.withSuffix("/fruit")))
                && !Crop.sowable().contains(orange), "the orange tree is offered to fell and to pick");
            helper.assertFalse(Crop.sowable().contains(ResourceLocation.withDefaultNamespace("oak_sapling/fruit")),
                "a tree with no fruit is offered once");
            helper.assertTrue(Crop.of(rig.level(), rig.ground, ResourceLocation.withDefaultNamespace("oak_sapling/fruit"))
                .isEmpty(), "and cannot be chosen for picking");
            Crop felled = rig.crop(orange.withSuffix("/fell")).harvesting(HarvestMethods.PICK);
            helper.assertValueEqual(felled.harvestFrom(rig.level(), rig.ground), tree.logs,
                "a tree chosen to fell is felled whole");
            Crop picked = rig.crop(orange.withSuffix("/fruit")).harvesting(HarvestMethods.PICK);
            helper.assertTrue(picked.picksInPlace(), "a tree chosen to pick is picked whatever the harvest method");
            helper.assertValueEqual(Set.copyOf(picked.harvestFrom(rig.level(), rig.ground)), Set.copyOf(tree.ripe),
                "only the ripe fruit is taken");

            List<Grown> goals = rig.sweep(picked);
            helper.assertValueEqual(goals.size(), tree.ripe.size(), "each ripe leaf is its own picking");
            List<Node> picks = goals.stream().map(goal -> goal.nodes().getFirst()).toList();
            helper.assertValueEqual(picks.stream().map(Node::id).distinct().count(), (long) tree.ripe.size(),
                "each reach has a separate reservation");
            helper.assertValueEqual(Set.copyOf(picks.stream().map(node -> node.spec().focus().orElseThrow()).toList()),
                Set.copyOf(tree.ripe), "the hands reach for each fruit in turn");
            for (Node node : picks) {
                helper.assertTrue(node.planned(rig.level()).isEmpty(), "each leaf may be planned");
            }
            helper.assertValueEqual(rig.sweep(picked).size(), picks.size(), "both planned pickings survive a sweep");
            for (Node node : picks) {
                helper.assertTrue(node instanceof HarvestNode, "a picked tree is not felled");
                BlockPos leaf = node.spec().focus().orElseThrow();
                helper.assertValueEqual(node.spec().site().where(), WorldPos.of(rig.level(), rig.ground),
                    "the leaf's work still belongs to the root's plot");
                helper.assertValueEqual(node.spec().stances(), picks.getFirst().spec().stances(),
                    "every fruit is picked from the tree's own stances");
                Outcome outcome = Commit.run(rig.level(), node, rig.worker);
                helper.assertTrue(outcome instanceof Outcome.Done done && !done.made().isEmpty()
                    && done.made().stream().allMatch(stack -> stack.is(ItemRegister.ORANGE.get())),
                    "picking gives oranges, got " + outcome);
                helper.assertValueEqual(rig.level().getBlockState(leaf).getValue(FruitLeavesBlock.AGE), 0,
                    "this fruit was picked");
                node.ended(rig.level(), Ending.DONE);
            }
            helper.assertTrue(rig.made.within(WorldPos.of(rig.level(), rig.ground)::equals, 0)
                .getOrDefault(BuiltInRegistries.ITEM.getKey(ItemRegister.ORANGE.get()), 0L) >= tree.ripe.size(),
                "all the fruit is counted at the plot rather than the canopy");
            for (BlockPos leaf : tree.ripe) {
                helper.assertValueEqual(rig.level().getBlockState(leaf).getValue(FruitLeavesBlock.AGE), 0,
                    "a picked leaf buds again");
            }
            helper.assertValueEqual(rig.level().getBlockState(tree.green).getValue(FruitLeavesBlock.AGE), 3,
                "unripe fruit is left");
            for (BlockPos log : tree.logs) {
                helper.assertTrue(rig.level().getBlockState(log).is(BlockRegister.FRUIT_TREE_LOG_BLOCK.get()),
                    "the trunk stands");
            }
            helper.assertTrue(rig.sweep(picked).isEmpty(), "nothing is left to pick");
        }
        helper.succeed();
    }

    // A root drinks the soil round it to coarse dirt; residents hoe it loose so the tree goes on bearing.
    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void coarseDirtBesideARootIsHoedLoose(GameTestHelper helper) throws ReflectiveOperationException {
        try (Rig rig = new Rig(helper)) {
            rig.tree(BlockRegister.APPLE_LEAVES_BLOCK.get());
            BlockPos beside = rig.ground.east();
            BlockPos far = rig.ground.east(3);
            rig.level().setBlockAndUpdate(beside, Blocks.COARSE_DIRT.defaultBlockState());
            rig.level().setBlockAndUpdate(far, Blocks.COARSE_DIRT.defaultBlockState());
            Crop crop = rig.crop(BuiltInRegistries.BLOCK.getKey(BlockRegister.FRUIT_TREE_SAPLING_BLOCK.get())
                .withSuffix("/fruit"));
            helper.assertTrue(crop.canTill(rig.level(), beside, rig.level().getBlockState(beside), Tillage.PLAIN_HOE,
                Tillage.Clearing.ALL), "coarse dirt the root drank is loosened");
            helper.assertFalse(crop.canTill(rig.level(), far, rig.level().getBlockState(far), Tillage.PLAIN_HOE,
                Tillage.Clearing.ALL), "coarse dirt out of the root's reach is left");
            helper.assertTrue(crop.tilled(rig.level(), beside, rig.level().getBlockState(beside), Tillage.PLAIN_HOE)
                .filter(state -> state.is(Blocks.DIRT)).isPresent(), "it is hoed back to dirt");
            helper.assertFalse(crop.needsFarmland(), "the rest of the orchard is never tilled");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void blueberriesArePickedWhenFull(GameTestHelper helper) throws ReflectiveOperationException {
        try (Rig rig = new Rig(helper)) {
            Crop crop = rig.crop(BlockRegister.BLUEBERRY_BUSH_BLOCK.get());
            helper.assertTrue(crop.seed() == ItemRegister.BLUEBERRY.get(), "blueberries are sown from blueberries");
            rig.pack.setItem(0, new ItemStack(ItemRegister.BLUEBERRY.get()));
            helper.assertTrue(Commit.run(rig.level(), rig.plant(crop), rig.worker) instanceof Outcome.Done,
                "a blueberry is planted");
            BlockPos base = rig.ground.above();
            rig.level().setBlockAndUpdate(base, rig.level().getBlockState(base).setValue(SweetBerryBushBlock.AGE, 3));
            List<Grown> goals = rig.sweep(crop);
            helper.assertValueEqual(goals.size(), 1, "a full bush is ripe");
            Node picking = goals.getFirst().nodes().getFirst();
            helper.assertValueEqual(picking.spec().focus().orElseThrow(), base, "the hands reach down to the bush");
            helper.assertValueEqual(Leaves.cells(picking.spec().leaves()), 1,
                "the two or three berries need one stack, not three unknown pack cells");
            helper.assertFalse(picking.spec().stances().cells().stream().anyMatch(stance -> stance.cell().equals(base)),
                "the picker does not stand in the thorny bush");
            Outcome outcome = Commit.run(rig.level(), picking, rig.worker);
            helper.assertTrue(outcome instanceof Outcome.Done done && done.made().size() == 1
                && done.made().getFirst().is(ItemRegister.BLUEBERRY.get()), "blueberries are picked, got " + outcome);
            helper.assertValueEqual(rig.level().getBlockState(base).getValue(SweetBerryBushBlock.AGE), 1,
                "the bush stays to bear again");
        }
        helper.succeed();
    }

    private record Tree(List<BlockPos> logs, List<BlockPos> ripe, BlockPos green) {
    }

    private static final class Rig implements AutoCloseable {
        final GameTestHelper helper;
        final BlockPos ground;
        final Body body;
        final SimpleContainer pack = new SimpleContainer(8);
        final Worker worker;
        final Set<BlockPos> plot = new LinkedHashSet<>();
        private final PastDay made = new PastDay();
        private Field field;
        private long sweeps;

        Rig(GameTestHelper helper) {
            this.helper = helper;
            ground = helper.absolutePos(new BlockPos(4, 1, 4));
            for (BlockPos cell : BlockPos.betweenClosed(ground.offset(-3, 0, -3), ground.offset(3, 0, 3))) {
                level().setBlockAndUpdate(cell, Blocks.GRASS_BLOCK.defaultBlockState());
                plot.add(cell.immutable());
            }
            body = PersonBody.RESIDENT.get().create(level());
            body.mob().setPos(ground.west(2).above().getBottomCenter());
            worker = TestWorker.of(body).pack(pack);
        }

        ServerLevel level() {
            return helper.getLevel();
        }

        Crop crop(Block block) {
            return crop(BuiltInRegistries.BLOCK.getKey(block));
        }

        Crop crop(ResourceLocation id) {
            return Crop.of(level(), ground.above(), id).orElseThrow();
        }

        // A trunk of four on its root, ringed at the top by leaves: two ripe fruit, one green.
        Tree tree(Block fruit) {
            level().setBlockAndUpdate(ground, BlockRegister.FRUIT_TREE_ROOT_BLOCK.get().defaultBlockState());
            List<BlockPos> logs = new ArrayList<>();
            for (int up = 1; up <= 4; up++) {
                level().setBlockAndUpdate(ground.above(up), BlockRegister.FRUIT_TREE_LOG_BLOCK.get().defaultBlockState());
                logs.add(ground.above(up));
            }
            BlockPos top = ground.above(4);
            BlockState plain = BlockRegister.FRUIT_TREE_LEAVES_BLOCK.get().defaultBlockState()
                .setValue(LeavesBlock.DISTANCE, 1);
            // Fruit leaves default to placed ones; a grown tree's are its own.
            BlockState fruiting = fruit.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1)
                .setValue(LeavesBlock.PERSISTENT, false).setValue(LeavesBlock.WATERLOGGED, false);
            List<BlockPos> ripe = List.of(top.north(), top.east());
            BlockPos green = top.south();
            for (BlockPos leaf : ripe) level().setBlockAndUpdate(leaf, fruiting.setValue(FruitLeavesBlock.AGE, 7));
            level().setBlockAndUpdate(green, fruiting.setValue(FruitLeavesBlock.AGE, 3));
            level().setBlockAndUpdate(top.west(), plain);
            level().setBlockAndUpdate(top.above(), plain);
            return new Tree(List.copyOf(logs), ripe, green);
        }

        PlantNode plant(Crop crop) {
            Job job = new Job(WorldPos.of(level(), ground), List.of(ground), Stances.WHEREVER, ground);
            return new PlantNode(new FarmNode.Chore(UUID.randomUUID(), crop, job,
                new FieldChores("plant", PlantNode::new, () -> { }, new PastDay())));
        }

        // The harvest the field plans for its plot, as one sweep finds it.
        List<Grown> sweep(Crop crop) throws ReflectiveOperationException {
            if (field == null) {
                field = new Field(crop, Tillage.Clearing.ALL, WorldPos.of(level(), ground), () -> { }, made);
            }
            long stamp = ++sweeps;
            field.scan(level(), zone(), crop, stamp);
            field.settle(stamp);
            List<Grown> goals = new ArrayList<>();
            field.chores().getFirst().goals(level(), goals);
            return goals;
        }

        private ZoneView zone() {
            UUID id = UUID.randomUUID();
            ServerLevel level = level();
            return new ZoneView() {
                @Override
                public UUID id() {
                    return id;
                }

                @Override
                public ResourceLocation delegation() {
                    return FarmingContent.PLOT;
                }

                @Override
                public ResourceKey<Level> dimension() {
                    return level.dimension();
                }

                @Override
                public WorldPos at(BlockPos cell) {
                    return WorldPos.of(level, cell);
                }

                @Override
                public Set<BlockPos> cells() {
                    return plot;
                }

                @Override
                public Settings settings() {
                    throw new AssertionError("the field reads its crop from the sweep");
                }
            };
        }

        @Override
        public void close() {
            if (field != null) field.close();
            body.mob().discard();
        }
    }
}
