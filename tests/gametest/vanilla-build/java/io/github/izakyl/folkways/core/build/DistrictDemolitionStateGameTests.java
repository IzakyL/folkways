package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.build.api.Demolition;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_core", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class DistrictDemolitionStateGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictDemolitionStateGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void ordinaryBuildingDemolitionLeavesChangedAndExcavatedCells(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        try {
            var origin = helper.absolutePos(new BlockPos(3, 2, 3));
            var blueprint = new Blueprint(UUID.randomUUID(), "Ordinary building", List.of(
                new BlueprintBlock(BlockPos.ZERO, Blocks.STONE.defaultBlockState()),
                new BlueprintBlock(BlockPos.ZERO.east(), Blocks.STONE.defaultBlockState()),
                new BlueprintBlock(BlockPos.ZERO.south(), Blocks.AIR.defaultBlockState())),
                List.of(), List.of(), BlueprintVolume.of(2, 1, 2).orElseThrow(), level.getGameTime(), true);
            var settings = new CompoundTag();
            settings.putBoolean("autoDamageControl", false);
            var presence = colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
            level.setBlockAndUpdate(origin, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(origin.east(), Blocks.STONE.defaultBlockState());
            presence.raised(level, blueprint, origin, "test", settings, Direction.NORTH, Marks.EMPTY, Optional.empty());
            level.setBlockAndUpdate(origin.east(), Blocks.OBSIDIAN.defaultBlockState());
            level.setBlockAndUpdate(origin.south(), Blocks.DIAMOND_BLOCK.defaultBlockState());
            var demolition = DistrictDemolition.plan(level, colony, Set.of(new SurfaceCell(origin, Direction.UP)));
            helper.assertTrue(demolition.apply(level, colony, true, UUID.randomUUID()), "demolition applies");
            helper.assertTrue(level.getBlockState(origin).isAir(), "matching block removed");
            helper.assertTrue(level.getBlockState(origin.east()).is(Blocks.OBSIDIAN), "changed block kept");
            helper.assertTrue(level.getBlockState(origin.south()).is(Blocks.DIAMOND_BLOCK), "excavated cell kept");
            helper.succeed();
        } finally {
            colony.raze();
        }
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 500)
    public static void queuedDemolitionPreservesLaterChanges(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        var origin = helper.absolutePos(new BlockPos(3, 2, 3));
        colony.hold(ResourceLocation.parse("folkways_vanilla:farm"),
            new Claimed.Area(Set.of(WorldPos.of(level, origin.below())))).orElseThrow();
        level.setBlockAndUpdate(origin, Blocks.STONE.defaultBlockState());
        var presence = colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
        var blueprint = new Blueprint(UUID.randomUUID(), "Stone", List.of(
            new BlueprintBlock(BlockPos.ZERO, Blocks.STONE.defaultBlockState())),
            List.of(), List.of(), BlueprintVolume.of(1, 1, 1).orElseThrow(), level.getGameTime(), true);
        var settings = new CompoundTag();
        settings.putBoolean("autoDamageControl", false);
        presence.raised(level, blueprint, origin, "test", settings, Direction.NORTH, Marks.EMPTY, Optional.empty());
        var id = Buildings.all(colony).getFirst().id();
        helper.assertValueEqual(Demolition.queue(colony, level, id), Demolition.Result.QUEUED, "demolition filed");
        helper.assertTrue(!Buildings.exists(colony, id) && !presence.orders().isEmpty(), "order replaces building");
        helper.assertTrue(level.getBlockState(origin).is(Blocks.STONE), "work left to residents");
        level.setBlockAndUpdate(origin, Blocks.OBSIDIAN.defaultBlockState());
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            presence.tick(level.getServer());
            return presence.orders().isEmpty();
        }, "changed demolition target retired")).thenExecute(() -> {
            helper.assertTrue(level.getBlockState(origin).is(Blocks.OBSIDIAN),
                "block replaced after filing is preserved");
        }).thenSucceed();
    }
}
