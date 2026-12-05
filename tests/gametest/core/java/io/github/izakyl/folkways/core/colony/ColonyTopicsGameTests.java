package io.github.izakyl.folkways.core.colony;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.ColonyTopics;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.fixture.facility.FacilityGateFixture;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ColonyTopicsGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ColonyTopicsGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void nearestRecentAndCoalescing(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var colony = Colonies.mint(server);
        try {
            var place = WorldPos.of(helper.getLevel(), helper.absolutePos(new BlockPos(2, 2, 2)));
            var first = UUID.randomUUID();
            var second = UUID.randomUUID();
            long now = 60_000;
            var harvest = ResourceLocation.parse("test:harvest");
            var wheat = new ColonyTopics.Content(ColonyTopics.ContentType.ITEM, ResourceLocation.parse("minecraft:wheat"), 5);
            var fish = new ColonyTopics.Content(ColonyTopics.ContentType.ITEM, ResourceLocation.parse("minecraft:cod"), 1);
            for (int i = 0; i < 2; i++) {
                ColonyTopics.record(colony, new ColonyTopics.Topic(harvest, wheat, place.at(place.cell().east(i)),
                    Optional.empty(), Optional.empty(), now - 1000 + i, Set.of(first), 1));
            }
            ColonyTopics.record(colony, new ColonyTopics.Topic(ResourceLocation.parse("test:catch"), fish,
                place.at(place.cell().east(50)), Optional.empty(), Optional.empty(), now, Set.of(), 1));
            ColonyTopics.record(colony, new ColonyTopics.Topic(ResourceLocation.parse("test:old"), fish,
                place, Optional.empty(), Optional.empty(), now - 48_001, Set.of(), 1));
            var selected = ColonyTopics.select(colony, now, place, place, first, second, Set.of());
            helper.assertValueEqual(selected.size(), 2, "expired topic excluded and harvest merged");
            helper.assertValueEqual(selected.getFirst().kind(), harvest, "nearby harvest wins");
            helper.assertValueEqual(selected.getFirst().content().count(), 10L, "merged count");
            helper.assertTrue(selected.getFirst().participated(), "speaker took part");
            helper.assertTrue(ColonyTopics.recent(colony, now + 48_000).isEmpty(), "all topics expire");
            helper.succeed();
        } finally {
            Colonies.razed(server, colony.id());
        }
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void recurringEventsCannotMergeAcrossDays(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var colony = Colonies.mint(server);
        try {
            var at = WorldPos.of(helper.getLevel(), helper.absolutePos(new BlockPos(2, 2, 2)));
            var kind = ResourceLocation.parse("test:harvest");
            var content = new ColonyTopics.Content(ColonyTopics.ContentType.ITEM, ResourceLocation.parse("minecraft:wheat"), 1);
            UUID first = UUID.randomUUID();
            for (int i = 0; i <= 50; i++) {
                ColonyTopics.record(colony, new ColonyTopics.Topic(kind, content, at,
                    Optional.empty(), Optional.empty(), i * 1000L, Set.of(i == 0 ? first : UUID.randomUUID()), 1));
            }
            var recent = ColonyTopics.recent(colony, 50_000);
            helper.assertTrue(recent.stream().noneMatch(topic -> topic.participants().contains(first)),
                "the first participant has expired despite continuous harvesting");
            helper.assertTrue(recent.stream().allMatch(topic -> topic.content().count() <= 2),
                "each aggregation has a bounded time span");
            helper.succeed();
        } finally {
            Colonies.razed(server, colony.id());
        }
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void namesFacilityAndDistrict(GameTestHelper helper) {
        try (var fixture = new FacilityGateFixture(helper)) {
            fixture.install();
            var facility = DefinedFacilities.of(fixture.colony).orElseThrow().facilities().getFirst();
            var kind = ResourceLocation.parse("test:work");
            var content = new ColonyTopics.Content(ColonyTopics.ContentType.ITEM, ResourceLocation.parse("minecraft:wheat"), 1);
            ColonyTopics.record(fixture.colony, fixture.level, kind, content, fixture.door, Set.of());
            var topic = ColonyTopics.recent(fixture.colony, fixture.level.getGameTime()).getFirst();
            helper.assertValueEqual(topic.area(), Optional.of(facility.id()), "facility area");
            helper.assertValueEqual(topic.place().orElseThrow().getString(), "Test gate", "facility name");

            var at = fixture.door.cell().east(3);
            var road = DistrictKinds.find(ResourceLocation.parse("folkways_core:testing_road")).orElseThrow();
            var districtId = UUID.randomUUID();
            helper.assertTrue(Districts.paint(fixture.level, fixture.colony, districtId, road, new CompoundTag(),
                1, Set.of(new Cell(at.getX(), at.getZ()), new Cell(at.getX(), at.getZ() + 1)),
                false, false).applied(), "district painted");
            var district = Districts.all(fixture.colony).stream().filter(record -> record.id().equals(districtId))
                .findFirst().orElseThrow();
            var surface = district.cells().iterator().next();
            var roadPlace = WorldPos.of(fixture.level, surface.block().above());
            ColonyTopics.record(fixture.colony, fixture.level, kind, content, roadPlace, Set.of());
            var districtTopic = ColonyTopics.recent(fixture.colony, fixture.level.getGameTime()).getLast();
            helper.assertValueEqual(districtTopic.area(), Optional.of(districtId), "district area");
            helper.assertValueEqual(districtTopic.place().orElseThrow(), Component.translatableWithFallback(
                "folkways.district.kind.folkways_core.testing_road", "testing_road"), "district name");
            helper.succeed();
        }
    }
}
