package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.vanilla.DistrictGrowthGameTests.Fixture;
import java.util.UUID;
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
public final class DistrictExclusivityGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictExclusivityGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void groundworkAndRoadAreExclusive(GameTestHelper helper) {
        var fixture = new Fixture(helper, 18, 18, 64);
        var cells = fixture.rect(1, 1, 4, 4);
        var groundwork = fixture.paint("groundwork", cells);
        var road = DistrictKinds.find(ResourceLocation.parse("folkways_vanilla:road")).orElseThrow();
        UUID id = UUID.randomUUID();
        var blocked = Districts.paint(fixture.level, fixture.colony, id, road, new CompoundTag(), 11,
            cells, false, true, false, "", false, Districts.Overlap.BLOCKED, reason -> {});
        helper.assertTrue(!blocked.applied(), "road stops at groundwork");
        var overridden = Districts.paint(fixture.level, fixture.colony, id, road, new CompoundTag(), 11,
            cells, false, true, false, "", false, Districts.Overlap.OVERRIDE, reason -> {});
        helper.assertTrue(overridden.applied(), "road takes the groundwork when overriding");
        helper.assertTrue(Districts.all(fixture.colony).stream().noneMatch(d -> d.id().equals(groundwork.id())),
            "fully overwritten groundwork removed");
        fixture.close();
        helper.succeed();
    }

}
