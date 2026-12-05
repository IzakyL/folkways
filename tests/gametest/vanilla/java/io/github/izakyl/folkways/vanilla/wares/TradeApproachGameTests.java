package io.github.izakyl.folkways.vanilla.wares;

import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.plan.api.Produce;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import java.util.List;
import java.util.ArrayList;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class TradeApproachGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(TradeApproachGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void blockTypeInterestIgnoresFurnaceLitProperty(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos cell = helper.absolutePos(new BlockPos(3, 1, 3));
        level.setBlockAndUpdate(cell, Blocks.FURNACE.defaultBlockState());
        List<BlockWatch.Change> changes = new ArrayList<>();
        try (var watch = BlockWatch.watch(level, BlockWatch.Shape.cells(List.of(cell)),
                Interests.BLOCK_TYPE, changes::addAll)) {
            level.setBlockAndUpdate(cell, Blocks.FURNACE.defaultBlockState().setValue(AbstractFurnaceBlock.LIT, true));
            BlockWatch.flush(level.getServer());
            helper.assertTrue(changes.isEmpty(), "setting lit does not dispatch a block type change");
            level.setBlockAndUpdate(cell, Blocks.SMOKER.defaultBlockState());
            BlockWatch.flush(level.getServer());
            helper.assertValueEqual(changes.size(), 1, "a different station block dispatches a type change");
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void existingNativeStationPublishesChangedStances(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos cell = helper.absolutePos(new BlockPos(5, 1, 5));
        BlockPos feet = cell.east();
        level.setBlockAndUpdate(cell, Blocks.CRAFTING_TABLE.defaultBlockState());
        level.setBlockAndUpdate(feet.below(), Blocks.STONE.defaultBlockState());
        WorldPos at = WorldPos.of(level, cell);
        WorldPos stance = WorldPos.of(level, feet);
        var colony = Colonies.mint(level.getServer());
        try {
            colony.hold(WaresContent.STATION, new Claimed.Block(at)).orElseThrow();
            var presence = colony.service(WaresContent.ID, WaresPresence.class).orElseThrow();
            var works = ColonyData.find(level.getServer(), colony.id()).orElseThrow().works();
            java.util.function.Supplier<Set<WorldPos>> offered = () -> {
                presence.refresh(level.getServer());
                var workshop = works.workshopsIn(level.dimension()).getFirst();
                var wanted = Produce.of(WaresContent.ID, workshop.site(), ItemSpec.of(Items.STICK), 4,
                    Produce.UNBOUNDED);
                return workshop.options(wanted, Grown.of(wanted)).getFirst().replacement().nodes().getFirst()
                    .spec().stances().cells();
            };
            helper.assertTrue(offered.get().contains(stance), "the new station offers the supported cell");
            Runnable remove = io.github.izakyl.folkways.core.world.api.Keepouts.install(level, new Object(),
                (world, x, y, z) -> x == feet.getX() && y == feet.getY() && z == feet.getZ());
            try {
                helper.assertFalse(offered.get().contains(stance), "a live keepout withdraws the stance");
            } finally {
                remove.run();
            }
            helper.assertTrue(offered.get().contains(stance), "removing the keepout restores the cached stance");
            level.setBlockAndUpdate(feet, Blocks.STONE.defaultBlockState());
            helper.assertFalse(offered.get().contains(stance), "the existing station withdraws the blocked stance");
            level.removeBlock(feet, false);
            helper.assertTrue(offered.get().contains(stance), "the same station restores its newly open stance");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }
}
