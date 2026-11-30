package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.build.DistrictGrowth;
import io.github.izakyl.folkways.core.build.district.District;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Lot;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.build.district.SiteGround;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.travel.internal.ColonyWays;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.core.testing.Cleanup;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysVanillaMod.ID)
@PrefixGameTestTemplate(false)
public final class DistrictGradingGameTests {

    private static final int WIDTH = 44;
    private static final int DEPTH = 34;
    private static final int RUN = 3;
    private static final Set<Block> EARTHWORK = Set.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.STONE,
        Blocks.ANDESITE, Blocks.TUFF);

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictGradingGameTests.class);
    }

    /** A house on a hillside lot sits on graded ground that meets its neighbours, not on a pedestal. */
    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 8000)
    public static void hillsideHouseHasNoPlinth(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(0, 1, 0)).atY(170);
        Colony colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        // The hill climbs one cell in every RUN going south, from the street along its foot.
        for (int x = -2; x <= WIDTH + 1; x++) {
            for (int z = -2; z <= DEPTH + 1; z++) {
                BlockPos column = origin.offset(x, 0, z);
                level.getChunkAt(column);
                int top = height(origin, z);
                for (int y = origin.getY() - 4; y < top + 24; y++) {
                    BlockPos at = column.atY(y);
                    level.setBlock(at, y < top - 1 ? Blocks.DIRT.defaultBlockState()
                        : y == top - 1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState(),
                        Block.UPDATE_CLIENTS);
                }
            }
        }
        Set<SurfaceCell> street = new HashSet<>();
        Set<SurfaceCell> houses = new HashSet<>();
        for (int x = 0; x < WIDTH; x++) {
            level.setBlock(origin.offset(x, -1, 0), Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_CLIENTS);
            street.add(new SurfaceCell(origin.offset(x, -1, 0), Direction.UP));
            for (int z = 1; z < DEPTH; z++) {
                houses.add(new SurfaceCell(origin.offset(x, height(origin, z) - origin.getY() - 1, z), Direction.UP));
            }
        }
        paint(level, colony, UUID.randomUUID(), "road", street, "");
        UUID id = UUID.randomUUID();
        District district = paint(level, colony, id, "residential", houses, "print");
        helper.assertTrue(district.plan().lots().stream().anyMatch(lot -> !lot.role().isEmpty()),
            "hillside district has assigned lots");
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            ColonyWays.advance(ColonyData.find(level.getServer(), colony.id()).orElseThrow(), level);
            return !DistrictGrowth.generating(colony, id);
        }, "hillside district printed")).thenExecute(() -> {
            District printed = Districts.all(colony).stream().filter(one -> one.id().equals(id)).findFirst()
                .orElseThrow();
            Set<Cell> lotCells = new HashSet<>();
            printed.plan().lots().forEach(lot -> lot.rect().cells().forEach(lotCells::add));
            long graded = 0;
            for (Lot lot : printed.plan().lots()) {
                if (lot.role().isEmpty()) {
                    continue;
                }
                boolean terraced = printed.filed().keySet().stream().anyMatch(key -> key.endsWith(":terrace")
                    && key.contains(":" + lot.seed() + ":"));
                String state = DistrictGrowth.lotState(level, colony, printed, lot);
                if (terraced) {
                    helper.assertValueEqual(state, "built", "graded lot " + lot.rect() + " gets its building");
                    graded++;
                } else if (!state.equals("built")) {
                    continue;
                }
                lot.rect().cells().forEach(cell -> {
                    BlockPos top = surface(level, cell);
                    helper.assertTrue(!level.getBlockState(top).is(Blocks.DIRT),
                        "graded ground wears its surface, not bare dirt, at " + top);
                    for (Direction side : Direction.Plane.HORIZONTAL) {
                        Cell beyond = cell.move(side);
                        if (lotCells.contains(beyond)) {
                            continue;
                        }
                        BlockPos outside = surface(level, beyond);
                        if (!EARTHWORK.contains(level.getBlockState(top).getBlock())
                                || !EARTHWORK.contains(level.getBlockState(outside).getBlock())) {
                            continue;
                        }
                        int exposed = top.getY() - outside.getY();
                        helper.assertTrue(exposed <= 3, "lot edge " + top + " stands " + exposed
                            + " over the ground beside it");
                    }
                });
            }
            helper.assertTrue(graded > 0, "at least one hillside house was built on a graded lot");
        }).thenSucceed();
    }

    private static int height(BlockPos origin, int z) {
        return origin.getY() + Math.max(0, z) / RUN;
    }

    private static BlockPos surface(ServerLevel level, Cell cell) {
        return new BlockPos(cell.x(), SiteGround.groundY(level, cell.x(), cell.z()) - 1, cell.z());
    }

    private static District paint(ServerLevel level, Colony colony, UUID id, String kind, Set<SurfaceCell> surfaces,
            String realize) {
        var result = Districts.paintSurfaces(level, colony, id,
            DistrictKinds.find(ResourceLocation.fromNamespaceAndPath(FolkwaysVanillaMod.ID, kind)).orElseThrow(),
            new CompoundTag(), 11, surfaces, false, false, false, realize);
        if (!result.applied()) {
            throw new IllegalStateException("paint " + kind + ": " + result.reason());
        }
        return Districts.all(colony).stream().filter(district -> district.id().equals(id)).findFirst().orElseThrow();
    }
}
