package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.build.api.BuildingCompletion.Result;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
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
public final class DistrictOrderLifecycleGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictOrderLifecycleGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void missingDraftDoesNotBreakOrderPositions(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        try {
            var presence = colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
            UUID district = UUID.randomUUID();
            var origin = helper.absolutePos(new BlockPos(3, 2, 3));
            var blueprint = new Blueprint(UUID.randomUUID(), "Missing draft", List.of(
                new BlueprintBlock(BlockPos.ZERO, Blocks.STONE.defaultBlockState())), List.of(), List.of(),
                BlueprintVolume.of(1, 1, 1).orElseThrow(), level.getGameTime(), true);
            helper.assertTrue(presence.fileOnce(level, blueprint, origin, "district:" + district).isPresent(),
                "order without drafting recipe exists");
            helper.assertTrue(presence.districtOrders(district).isEmpty(), "missing draft has no ground cells");
            helper.assertTrue(presence.districtOrderPositions(level).isEmpty(), "missing draft has no positions");
            helper.succeed();
        } finally {
            colony.raze();
        }
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void deletingAndErasingClearDeferredGrowthAndMaintenance(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        try {
            var kind = DistrictKinds.find(ResourceLocation.parse("folkways_vanilla:road")).orElseThrow();
            var origin = helper.absolutePos(new BlockPos(3, 2, 3));
            level.setBlockAndUpdate(origin.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(origin.above(), Blocks.STONE.defaultBlockState());
            helper.assertTrue(BuildOrders.demolish(colony, level, Set.of(origin.above()), UUID.randomUUID()),
                "demolition order exists");
            for (boolean erase : List.of(false, true)) {
                UUID district = UUID.randomUUID();
                var surfaces = Set.of(new SurfaceCell(origin.below(), Direction.UP));
                helper.assertTrue(Districts.paintSurfaces(level, colony, district, kind, new CompoundTag(), 1,
                    surfaces, false, true, false, "build", false, Districts.Overlap.BLOCKED,
                    reason -> {}).applied(), "district painted");
                helper.assertTrue(BuildPresence.deferForDemolition(colony, level, district, false),
                    "generation deferred");
                AutomaticMaintenance.record(colony, new AutomaticMaintenance.Status(UUID.randomUUID(), "Pending",
                    WorldPos.of(level, origin), new Vec3i(1, 1, 1), Optional.of(district), Result.UNLOADED, false));
                helper.assertTrue(Reader.of(colony.kept(BuildContent.ID)).children("deferredGrowth").stream()
                    .anyMatch(entry -> entry.uuid("id").filter(district::equals).isPresent()), "deferred entry saved");
                if (erase) {
                    helper.assertTrue(Districts.paintSurfaces(level, colony, district, kind, new CompoundTag(), 1,
                        surfaces, true, true, false, "build", false, Districts.Overlap.BLOCKED,
                        reason -> {}).applied(), "district erased");
                } else {
                    Districts.delete(colony, district);
                }
                helper.assertTrue(Reader.of(colony.kept(BuildContent.ID)).children("deferredGrowth").stream()
                    .noneMatch(entry -> entry.uuid("id").filter(district::equals).isPresent()),
                    "removed district has no deferred growth");
                helper.assertTrue(AutomaticMaintenance.forDistrict(colony, district).isEmpty(),
                    "removed district has no pending maintenance");
            }
            helper.succeed();
        } finally {
            colony.raze();
        }
    }
}
