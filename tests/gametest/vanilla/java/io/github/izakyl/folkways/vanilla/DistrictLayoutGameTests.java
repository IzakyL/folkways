package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.DistrictLayout;
import io.github.izakyl.folkways.core.build.district.DistrictPlan;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Rect;
import io.github.izakyl.folkways.core.build.district.DistrictPlanner;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysVanillaMod.ID)
@PrefixGameTestTemplate(false)
public final class DistrictLayoutGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictLayoutGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void residentialWellsFollowLotDensity(GameTestHelper helper) {
        var kind = DistrictKinds.find(ResourceLocation.parse("folkways_vanilla:residential")).orElseThrow();
        CompoundTag knobs = new CompoundTag();
        knobs.putString("style", "timber");
        long previousWells = -1;
        for (int side : List.of(50, 100, 160)) {
            var cells = new Rect(0, 0, side, side).cells().collect(Collectors.toSet());
            var plan = DistrictPlanner.plan(cells, DistrictPlan.EMPTY, kind.lots(), 42, List.of(), rect -> true);
            var lots = DistrictLayout.assign(kind, knobs, DistrictPlan.EMPTY, plan.lots());
            long wells = lots.stream().filter(lot -> lot.role().equals("well")).count();
            helper.assertTrue(!lots.isEmpty(), "lots planned for side " + side);
            helper.assertValueEqual(wells, Math.round(lots.size() / 12.0), "well density for side " + side);
            helper.assertTrue(wells > previousWells, "more wells for side " + side);
            previousWells = wells;
        }
        helper.succeed();
    }
}
