package io.github.izakyl.folkways.vanilla.groundwork;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.build.BlueprintBuildOrder;
import io.github.izakyl.folkways.core.build.BuildContent;
import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.build.DistrictGrowth;
import io.github.izakyl.folkways.core.build.FiledOrderRig;
import io.github.izakyl.folkways.core.build.district.District;
import io.github.izakyl.folkways.core.build.district.DistrictGroundwork;
import io.github.izakyl.folkways.core.build.district.DistrictGroundwork.Stage;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.build.district.GroundReadiness.Flaw;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.api.operation.Commissioning;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.core.testing.TestWorker;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Ground that is not ready to build on refuses residential paint until a groundwork district has felled, cleared,
 * filled and graded it; then the groundwork goes and the residential paint can be laid.
 */
@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysVanillaMod.ID)
@PrefixGameTestTemplate(false)
public final class DistrictGroundworkGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictGroundworkGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void unreadyGroundTellsWhy(GameTestHelper helper) {
        Fixture f = new Fixture(helper, 20, 12, 60);
        try {
            BlockPos tree = f.origin.offset(2, 0, 2);
            f.tree(tree);
            f.place(f.origin.offset(6, 0, 2), Blocks.COBBLESTONE);
            f.place(f.origin.offset(10, -1, 2), Blocks.WATER);
            f.place(f.origin.offset(14, 0, 6), Blocks.DIRT);
            for (int y = 0; y < 3; y++) {
                f.place(f.origin.offset(6, y, 8), Blocks.DIRT);
            }
            Map<Cell, Flaw> flaws = DistrictGroundwork.flaws(f.level, f.rect(0, 0, 20, 12));
            helper.assertValueEqual(flaws.get(f.cell(2, 2)), Flaw.TREE, "a trunk stands on the ground");
            helper.assertValueEqual(flaws.get(f.cell(6, 2)), Flaw.DEBRIS, "a stone lies on the ground");
            helper.assertValueEqual(flaws.get(f.cell(10, 2)), Flaw.WATER, "a puddle");
            helper.assertValueEqual(flaws.get(f.cell(14, 6)), Flaw.UNEVEN, "a lone bump");
            helper.assertValueEqual(flaws.get(f.cell(6, 8)), Flaw.STEEP, "a pillar steps three blocks");
            helper.assertValueEqual(flaws.get(f.cell(5, 8)), Flaw.STEEP, "beside the pillar is a cliff");
            helper.assertTrue(!flaws.containsKey(f.cell(17, 10)), "open grass is ready");
            helper.assertTrue(!flaws.containsKey(f.cell(13, 6)), "beside a one-block bump is ready");
        } finally {
            f.close();
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 3000)
    public static void groundworkLetsResidentialBuild(GameTestHelper helper) {
        Fixture f = new Fixture(helper, 20, 19, 90);
        f.paint("road", f.rect(0, 0, 20, 1), "print");
        f.tree(f.origin.offset(5, 0, 6));
        for (int y = 0; y < 3; y++) {
            f.place(f.origin.offset(11, y, 11), Blocks.DIRT);
        }
        Set<Cell> lotGround = f.rect(0, 1, 17, 17);
        var refused = f.attempt("residential", lotGround, "");
        helper.assertTrue(!refused.applied(), "unready paint is refused");
        helper.assertValueEqual(refused.reason(), "ground_not_ready", "the reason tells the player to clear first");
        helper.assertTrue(refused.conflicts().contains(f.cell(5, 6)), "the tree is marked");
        helper.assertTrue(Districts.all(f.colony).stream().noneMatch(d -> d.kind().getPath().equals("residential")),
            "no part of the refused stroke is kept");
        District groundwork = f.paint("groundwork", lotGround, "");
        UUID fell = DistrictGroundwork.zone(groundwork.id(), Stage.FELL);
        helper.startSequence()
            .thenExecuteAfter(5, () -> helper.assertTrue(!f.hasOrder("timber/"), "nothing is built on unready ground"))
            .thenExecute(() -> {
                f.sweep();
                helper.assertTrue(f.front.zone(fell).isPresent(), "felling comes first");
                helper.assertTrue(f.front.zone(fell).orElseThrow().settings().flag(GroundworkContent.FELL),
                    "the zone fells");
                // Stands in for the felling residents do: the tree comes down whole.
                f.fellByHand(lotGround);
            })
            // Each tick a sweep moves the groundwork on and the orders it filed are built out as builders would.
            .thenWaitUntil(AsyncWait.until(helper, () -> {
                f.sweep();
                f.buildOpenOrders();
                return Districts.all(f.colony).stream().noneMatch(d -> d.id().equals(groundwork.id()));
            }, "groundwork goes once its work is done"))
            .thenExecute(() -> {
                for (Stage stage : Stage.values()) {
                    helper.assertTrue(f.front.zone(DistrictGroundwork.zone(groundwork.id(), stage)).isEmpty(),
                        "no zone of it is left: " + stage);
                }
                helper.assertTrue(DistrictGroundwork.flaws(f.level, lotGround).isEmpty(),
                    "the ground is ready: " + DistrictGroundwork.flaws(f.level, lotGround));
            })
            .thenExecute(() -> {
                District residential = f.paint("residential", lotGround, "");
                helper.assertValueEqual(residential.plan().lots().size(), 1, "one lot after clearing");
            })
            .thenWaitUntil(AsyncWait.until(helper, () -> f.hasOrder("timber/"), "the lot is filed after paint"))
            .thenExecute(f::close).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 3000)
    public static void printedGroundworkFinishesAtOnce(GameTestHelper helper) {
        Fixture f = new Fixture(helper, 20, 19, 130);
        f.paint("road", f.rect(0, 0, 20, 1), "print");
        f.tree(f.origin.offset(5, 0, 6));
        for (int y = 0; y < 3; y++) {
            f.place(f.origin.offset(11, y, 11), Blocks.DIRT);
        }
        f.place(f.origin.offset(3, -1, 14), Blocks.WATER);
        Set<Cell> lotGround = f.rect(0, 1, 17, 17);
        helper.assertValueEqual(f.attempt("residential", lotGround, "print").reason(), "ground_not_ready",
            "creative residential paint also requires clearing");
        District groundwork = f.paint("groundwork", lotGround, "print");
        helper.assertTrue(Districts.all(f.colony).stream().noneMatch(d -> d.id().equals(groundwork.id())),
            "printed groundwork is gone at once");
        helper.assertTrue(DistrictGroundwork.flaws(f.level, lotGround).isEmpty(),
            "the ground is ready at once: " + DistrictGroundwork.flaws(f.level, lotGround));
        helper.assertTrue(f.blocks(lotGround, 12).stream().noneMatch(at -> f.level.getBlockState(at).is(BlockTags.LOGS)
            || f.level.getBlockState(at).is(BlockTags.LEAVES)), "the tree is felled whole");
        District residential = f.paint("residential", lotGround, "print");
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> !DistrictGrowth.generating(f.colony,
                residential.id()) && Buildings.all(f.colony).stream()
                    .anyMatch(building -> building.source().contains("timber/")), "the house is printed"))
            .thenExecute(f::close).thenSucceed();
    }

    /**
     * A groundwork's brush over a tree and a step wraps their sides as well as the ground; the floor of it alone
     * paints the same groundwork, so the tool may keep only that while a stroke is dragged and count it against the
     * most a stroke may lay.
     */
    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void groundworkBrushKeepsOnlyTheFloor(GameTestHelper helper) {
        Fixture f = new Fixture(helper, 20, 20, 170);
        Colony other = Colonies.mint(f.level.getServer());
        try {
            f.tree(f.origin.offset(6, 0, 6));
            for (int x = 13; x < 20; x++) {
                for (int z = 0; z < 20; z++) {
                    f.place(f.origin.offset(x, 0, z), Blocks.DIRT);
                }
            }
            Set<SurfaceCell> brush = new SurfaceCell(f.origin.offset(10, -1, 10), Direction.UP).roundBrush(f.level, 17);
            Set<SurfaceCell> floor = brush.stream().filter(SurfaceCell::floor).collect(Collectors.toSet());
            helper.assertTrue(floor.size() < brush.size(), "the brush wraps the tree and the step: " + brush.size());
            District whole = f.paint(f.colony, "groundwork", brush);
            District kept = f.paint(other, "groundwork", floor);
            helper.assertValueEqual(kept.cells(), whole.cells(), "the floor alone paints the same groundwork");
        } finally {
            f.close();
            ColonyFront.forget(other.id());
            other.raze();
        }
        helper.succeed();
    }

    /**
     * The district tool's click strikes the ground under grass and water, not the plant or the water: a face of
     * theirs is no surface, and a line clicked onto one could not find its way to the next click.
     */
    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void aClickStrikesTheGroundUnderGrassAndWater(GameTestHelper helper) {
        Fixture f = new Fixture(helper, 12, 6, 190);
        try {
            BlockPos meadow = f.origin.offset(2, -1, 2);
            f.place(meadow.above(), Blocks.SHORT_GRASS);
            BlockPos pool = f.origin.offset(8, -2, 2);
            f.place(pool.above(), Blocks.WATER);
            for (BlockPos ground : List.of(meadow, pool)) {
                Vec3 eye = Vec3.atCenterOf(ground).add(0, 20, 0);
                SurfaceCell cell = SurfaceCell.struck(f.level, eye, eye.add(0, -40, 0), null).orElseThrow();
                helper.assertValueEqual(cell, new SurfaceCell(ground, Direction.UP), "the click lands on the ground");
                helper.assertTrue(cell.exposed(f.level), "the ground clicked is a surface: " + cell);
            }
        } finally {
            f.close();
        }
        helper.succeed();
    }

    private static final class Fixture {
        final GameTestHelper helper;
        final ServerLevel level;
        final Colony colony;
        final ColonyFront front;
        final GroundPresence ground;
        final BlockPos origin;
        final int width;
        final int depth;

        // Each test stands at a height of its own: their grounds are wider than the template and would overlap.
        Fixture(GameTestHelper helper, int width, int depth, int height) {
            this.helper = helper;
            this.width = width;
            this.depth = depth;
            level = helper.getLevel();
            colony = Colonies.mint(level.getServer());
            front = ColonyFront.of(colony);
            ground = colony.service(GroundworkContent.ID, GroundPresence.class).orElseThrow();
            origin = helper.absolutePos(new BlockPos(0, 1, 0)).atY(height);
            for (int x = -2; x <= width + 1; x++) {
                for (int z = -2; z <= depth + 1; z++) {
                    BlockPos at = origin.offset(x, 0, z);
                    level.getChunkAt(at);
                    for (int y = -3; y < 0; y++) {
                        level.setBlockAndUpdate(at.above(y), Blocks.DIRT.defaultBlockState());
                    }
                    level.setBlockAndUpdate(at.below(), Blocks.GRASS_BLOCK.defaultBlockState());
                    // Up to the sky: what neighbouring tests left overhead would read as the ground.
                    for (BlockPos up = at; up.getY() < level.getMaxBuildHeight(); up = up.above()) {
                        if (!level.getBlockState(up).isAir()) {
                            level.setBlock(up, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }
        }

        Cell cell(int x, int z) {
            return new Cell(origin.getX() + x, origin.getZ() + z);
        }

        Set<Cell> rect(int x, int z, int w, int d) {
            Set<Cell> cells = new HashSet<>();
            for (int a = x; a < x + w; a++) {
                for (int b = z; b < z + d; b++) {
                    cells.add(cell(a, b));
                }
            }
            return cells;
        }

        void place(BlockPos at, Block block) {
            level.setBlock(at, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }

        void tree(BlockPos foot) {
            for (int y = 0; y < 5; y++) {
                place(foot.above(y), Blocks.OAK_LOG);
            }
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    for (int y = 3; y < 6; y++) {
                        BlockPos at = foot.offset(dx, y, dz);
                        if (level.getBlockState(at).isAir()) {
                            level.setBlock(at, Blocks.OAK_LEAVES.defaultBlockState()
                                .setValue(LeavesBlock.DISTANCE, 1), Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }
        }

        List<BlockPos> blocks(Set<Cell> cells, int height) {
            return cells.stream().flatMap(cell -> java.util.stream.IntStream.range(-2, height)
                .mapToObj(y -> new BlockPos(cell.x(), origin.getY() + y, cell.z()))).toList();
        }

        void fellByHand(Set<Cell> cells) {
            for (BlockPos at : blocks(cells, 12)) {
                if (level.getBlockState(at).is(BlockTags.LOGS) || level.getBlockState(at).is(BlockTags.LEAVES)) {
                    level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }

        Districts.Paint attempt(String kind, Set<Cell> cells, String realize) {
            return Districts.paintSurfaces(level, colony, UUID.randomUUID(),
                DistrictKinds.find(ResourceLocation.fromNamespaceAndPath(FolkwaysVanillaMod.ID, kind)).orElseThrow(),
                new CompoundTag(), 11, cells.stream().map(cell -> new SurfaceCell(
                    new BlockPos(cell.x(), origin.getY() - 1, cell.z()), Direction.UP)).collect(Collectors.toSet()),
                false, false, false, realize);
        }

        District paint(String kind, Set<Cell> cells, String realize) {
            return paint(colony, kind, cells.stream().map(cell -> new SurfaceCell(
                new BlockPos(cell.x(), origin.getY() - 1, cell.z()), Direction.UP)).collect(Collectors.toSet()), realize);
        }

        District paint(Colony colony, String kind, Set<SurfaceCell> surfaces) {
            return paint(colony, kind, surfaces, "");
        }

        private District paint(Colony colony, String kind, Set<SurfaceCell> surfaces, String realize) {
            UUID id = UUID.randomUUID();
            var result = Districts.paintSurfaces(level, colony, id,
                DistrictKinds.find(ResourceLocation.fromNamespaceAndPath(FolkwaysVanillaMod.ID, kind)).orElseThrow(),
                new CompoundTag(), 11, surfaces, false, false, false, realize);
            helper.assertTrue(result.applied(), "paint " + kind + ": " + result.reason());
            return result.districts().stream().filter(district -> district.id().equals(id)).findFirst()
                .orElseThrow();
        }

        void sweep() {
            ground.refresh(level.getServer());
        }

        /** Builds every groundwork order out, with a worker carrying the soil it fills with. */
        void buildOpenOrders() {
            CompoundTag book = colony.kept(BuildContent.ID).getCompound("book");
            for (Reader entry : Reader.of(book).children("buildOrders")) {
                BlueprintBuildOrder order = BlueprintBuildOrder.load(entry, level.registryAccess()).orElseThrow();
                if (!order.source().startsWith("blueprint:")) {
                    continue;
                }
                if (!FiledOrderRig.ready(colony, level, order.id())) {
                    continue;
                }
                Worker worker = worker(order.anchor().block(level).above(2));
                try {
                    FiledOrderRig.work(helper, colony, order.id(), worker);
                } finally {
                    worker.body().discard();
                }
            }
        }

        private Worker worker(BlockPos feet) {
            Mob body = EntityType.PIG.create(level);
            body.setPos(Vec3.atBottomCenterOf(feet));
            SimpleContainer pack = new SimpleContainer(new ItemStack(Items.DIRT, 64), new ItemStack(Items.DIRT, 64));
            return TestWorker.of(body, new Resident(body.getUUID(), ResourceLocation.withDefaultNamespace("pig")),
                pack).spill(stack -> { });
        }

        boolean hasOrder(String pattern) {
            return Commissioning.source().orElseThrow().orders(colony).stream()
                .anyMatch(order -> order.pattern().contains(pattern));
        }

        void close() {
            ColonyFront.forget(colony.id());
            colony.raze();
        }
    }
}
