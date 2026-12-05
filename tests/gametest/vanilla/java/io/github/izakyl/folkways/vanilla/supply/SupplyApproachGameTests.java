package io.github.izakyl.folkways.vanilla.supply;

import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.plan.api.Produce;
import io.github.izakyl.folkways.core.world.api.WorldPos;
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
public final class SupplyApproachGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(SupplyApproachGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void supplyWorkshopReusesThenRefreshesGeometry(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos cell = helper.absolutePos(new BlockPos(5, 1, 5));
        BlockPos feet = cell.east();
        level.setBlockAndUpdate(cell, SupplyContent.BLOCK.get().defaultBlockState());
        level.setBlockAndUpdate(feet.below(), Blocks.STONE.defaultBlockState());
        WorldPos at = WorldPos.of(level, cell);
        WorldPos stance = WorldPos.of(level, feet);
        var colony = Colonies.mint(level.getServer());
        try {
            var held = colony.hold(SupplyContent.SOURCE, new Claimed.Block(at)).orElseThrow();
            var presence = colony.service(SupplyContent.ID, SupplyPresence.class).orElseThrow();
            var works = ColonyData.find(level.getServer(), colony.id()).orElseThrow().works();
            java.util.function.Supplier<io.github.izakyl.folkways.core.plan.api.Workshop> observe = () -> {
                presence.held(held);
                presence.tick(level.getServer());
                return works.workshopsIn(level.dimension()).stream()
                    .filter(shop -> shop.id().equals(SupplyContent.ID)).findFirst().orElseThrow();
            };
            var first = observe.get();
            helper.assertTrue(first == observe.get(), "unchanged source reuses its workshop");
            java.util.function.Function<io.github.izakyl.folkways.core.plan.api.Workshop, Set<WorldPos>> stances = shop -> {
                var wanted = Produce.of(SupplyContent.ID, shop.site(), ItemSpec.of(Items.STICK), 1, Produce.UNBOUNDED);
                return shop.options(wanted, Grown.of(wanted)).getFirst().replacement().nodes().getFirst()
                    .spec().stances().cells();
            };
            helper.assertTrue(stances.apply(first).contains(stance), "the box offers the open cell");
            level.setBlockAndUpdate(feet, Blocks.STONE.defaultBlockState());
            helper.assertFalse(stances.apply(observe.get()).contains(stance), "the box withdraws the blocked cell");
            level.removeBlock(feet, false);
            helper.assertTrue(stances.apply(observe.get()).contains(stance), "the box restores the open cell");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }
}
