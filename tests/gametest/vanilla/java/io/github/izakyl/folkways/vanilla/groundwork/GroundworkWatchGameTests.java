package io.github.izakyl.folkways.vanilla.groundwork;

import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class GroundworkWatchGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(GroundworkWatchGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void unchangedDropGetsNewFootingAfterBlockWrite(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 10, 2));
        for (BlockPos cell : BlockPos.betweenClosed(origin.offset(-5, -6, -5), origin.offset(5, 6, 5))) {
            level.setBlock(cell, Blocks.AIR.defaultBlockState(), 2);
        }
        ItemEntity drop = new ItemEntity(level, origin.getX() + .5, origin.getY(), origin.getZ() + .5,
            new ItemStack(Items.COBBLESTONE));
        level.addFreshEntity(drop);
        Survey.Drops cache = new Survey.Drops();
        try {
            Survey survey = new Survey(level, Set.of(origin));
            helper.assertTrue(survey.haul(cell -> WorldPos.of(level, cell), cache).isEmpty(),
                "no stance exists for a suspended drop");
            level.setBlock(origin.below(), Blocks.STONE.defaultBlockState(), 2);
            helper.assertValueEqual(survey.haul(cell -> WorldPos.of(level, cell), cache).size(), 1,
                "the unmoved drop becomes workable after a footing is installed");
            level.setBlock(origin.below(), Blocks.AIR.defaultBlockState(), 2);
            helper.assertTrue(survey.haul(cell -> WorldPos.of(level, cell), cache).isEmpty(),
                "removing a footing invalidates the positive result too");
        } finally {
            cache.geometry.close();
            drop.discard();
        }
        helper.succeed();
    }

}
