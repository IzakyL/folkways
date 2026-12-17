package io.github.izakyl.folkways.airline;

import io.github.izakyl.folkways.core.world.api.Interests;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysAirlineMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_airline")
@PrefixGameTestTemplate(false)
public final class AirportWatchGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(AirportWatchGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", batch = "airport_watch_accessory",
        timeoutTicks = 1200)
    public static void sameMaterialAccessoryCanStillBlockSight(GameTestHelper helper) {
        var site = new TowerTestSite(helper);
        Map<TagKey<Block>, List<Holder<Block>>> tags = new LinkedHashMap<>();
        BuiltInRegistries.BLOCK.getTags().forEach(pair ->
            tags.put(pair.getFirst(), pair.getSecond().stream().toList()));
        var changed = new LinkedHashMap<>(tags);
        changed.put(AirportSurface.Tags.RUNWAY_ACCESSORIES, List.of(Blocks.STONE_SLAB.builtInRegistryHolder()));
        BuiltInRegistries.BLOCK.bindTags(changed);
        Interests.invalidate();
        try {
            BlockPos origin = site.pos(0, 85, 0);
            BlockPos tower = origin.offset(0, 20, 40);
            site.tower(tower, Direction.NORTH, null, "Accessory sight");
            site.runway(origin, Direction.EAST, 48, 5);
            BlockPos obstruction = TowerCoverage.ray(tower, origin.north(2)).get(15);
            var slab = Blocks.STONE_SLAB.defaultBlockState();
            var full = slab.setValue(SlabBlock.TYPE, SlabType.DOUBLE);
            helper.assertValueEqual(AirportSurface.material(slab), AirportSurface.material(full),
                "accessory material is unchanged");
            site.set(obstruction, slab);
            helper.assertValueEqual(site.scan(tower).runways().size(), 1, "partial accessory leaves sight clear");
            Airports.cancelSurvey(site.level, tower);
            site.set(obstruction, full);
            helper.assertTrue(AirportRegistry.of(site.level).pending(tower), "same-block occlusion invalidates sight");
            helper.assertTrue(Airports.scanning(site.level, tower), "occlusion change queues a survey");
            helper.assertTrue(site.scan(tower).runways().isEmpty(), "full accessory hides the runway");
        } finally {
            BuiltInRegistries.BLOCK.bindTags(tags);
            Interests.invalidate();
        }
        helper.succeed();
    }

    // Exclusive: exercises the airline dimension-unload handler with both completed and in-flight handles.
    @GameTest(template = "empty", templateNamespace = "folkways_core", batch = "airport_watch_unload",
        timeoutTicks = 1200)
    public static void dimensionUnloadClosesDependenciesAndCancelsQueue(GameTestHelper helper) {
        var site = new TowerTestSite(helper);
        BlockPos tower = site.pos(0, 100, 0);
        site.tower(tower, Direction.NORTH, null, "Dimension lifecycle");
        site.scan(tower);
        var registry = AirportRegistry.of(site.level);
        helper.assertTrue(registry.dependency(tower) != null, "completed dependency retained");
        var active = new AirportScan(site.level, tower);
        helper.assertTrue(Airports.scanning(site.level, tower), "survey is pending");
        Airports.unload(new LevelEvent.Unload(site.level));
        helper.assertTrue(registry.dependency(tower) == null, "dependency discarded on dimension unload");
        helper.assertTrue(!Airports.scanning(site.level, tower), "queued work discarded on dimension unload");
        long visits = registry.changeVisits();
        site.set(tower, AirlineContent.AIRPORT_TOWER.get().defaultBlockState()
            .setValue(AirportTowerBlock.FACING, Direction.NORTH));
        helper.assertValueEqual(registry.changeVisits(), visits, "closed handles receive no further writes");
        helper.assertTrue(active.unchanged(), "in-flight watch is also closed");
        helper.assertTrue(!Airports.scanning(site.level, tower), "closed watches do not queue new work");
        helper.succeed();
    }
}
