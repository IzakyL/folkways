package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.build.api.BuildingCompletion.Result;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.core.work.api.BlockData;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_core", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class DistrictMaintenanceGameTests {

    private static final ResourceLocation DAMAGE_CONTROL = ResourceLocation.parse("folkways_vanilla:damage_control");

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictMaintenanceGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 500)
    public static void districtReportsAndRetriesAutomaticDamageControl(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var districtId = UUID.randomUUID();
        var origin = helper.absolutePos(new BlockPos(3, 2, 3));
        level.setBlockAndUpdate(origin.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(origin, Blocks.STONE.defaultBlockState());
        var kind = DistrictKinds.find(ResourceLocation.parse("folkways_vanilla:road")).orElseThrow();
        helper.assertTrue(Districts.paintSurfaces(level, colony, districtId, kind, new CompoundTag(), 1,
            Set.of(new SurfaceCell(origin.below(), Direction.UP)), false, false, false, "build").applied(),
            "district created");
        var oversized = building(level, districtId, origin, "Oversized building");
        Buildings.completed(colony, oversized);
        Buildings.maintain(colony, level, blueprint(level, 65), origin, oversized);
        var remote = origin.offset(512, 0, 512);
        helper.assertTrue(!level.hasChunkAt(remote), "remote building chunk is initially unloaded");
        var pending = building(level, districtId, remote, "Waiting building");
        Buildings.completed(colony, pending);
        Buildings.maintain(colony, level, blueprint(level, 1), remote, pending);
        var statuses = AutomaticMaintenance.forDistrict(colony, districtId);
        helper.assertValueEqual(AutomaticMaintenance.find(colony, oversized.id()).orElseThrow().reason(), Result.TOO_LARGE,
            "oversized region is reported by building");
        helper.assertValueEqual(AutomaticMaintenance.find(colony, pending.id()).orElseThrow().reason(), Result.UNLOADED,
            "unloaded region is reported by building");
        helper.assertValueEqual(statuses.stream().map(status -> AutomaticMaintenance.Status.load(Reader.of(status.save()))).toList(), statuses,
            "maintenance statuses and pending volume survive serialization");
        helper.assertValueEqual(colony.claims(DAMAGE_CONTROL).size(), 0, "neither region was created yet");
        level.getChunkAt(remote);
        level.setBlockAndUpdate(remote, Blocks.STONE.defaultBlockState());
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            Buildings.retryMaintenance(colony, level.getServer());
            return colony.claims(DAMAGE_CONTROL).size() == 1;
        }, "loaded chunk receives damage control")).thenExecute(() -> {
            var remaining = AutomaticMaintenance.forDistrict(colony, districtId);
            helper.assertValueEqual(remaining.stream().map(AutomaticMaintenance.Status::id).toList(), List.of(oversized.id()), "only permanent warning remains");
            Buildings.retryMaintenance(colony, level.getServer());
            helper.assertValueEqual(colony.claims(DAMAGE_CONTROL).size(), 1, "pending region is created only once");
            Buildings.delete(colony, oversized);
            helper.assertTrue(AutomaticMaintenance.forDistrict(colony, districtId).isEmpty(),
                "deleting the building also deletes its status");
            var another = Buildings.completed(colony, building(level, districtId, origin, "Another oversized"));
            Buildings.maintain(colony, level, blueprint(level, 65), origin, another);
            Districts.delete(colony, districtId);
            helper.assertTrue(AutomaticMaintenance.all(colony).isEmpty(),
                "deleting the district also deletes its statuses");
            colony.raze();
        }).thenSucceed();
    }

    private static Building building(ServerLevel level, UUID district, BlockPos anchor, String name) {
        CompoundTag settings = new CompoundTag();
        settings.putString("district:id", district.toString());
        return new Building(UUID.randomUUID(), "test", settings, name, WorldPos.of(level, anchor), Direction.NORTH,
            List.of(anchor), Marks.EMPTY, level.getGameTime());
    }

    private static Blueprint blueprint(ServerLevel level, int edge) {
        return new Blueprint(UUID.randomUUID(), "Test building", List.of(
            new BlueprintBlock(BlockPos.ZERO, Blocks.STONE.defaultBlockState(), BlockData.EMPTY)),
            BlueprintVolume.of(edge, edge, edge).orElseThrow(), level.getGameTime());
    }
}
