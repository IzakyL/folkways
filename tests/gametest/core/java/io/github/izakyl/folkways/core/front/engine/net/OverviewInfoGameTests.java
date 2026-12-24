package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.vanilla.fixture.facility.ScriptedFacilityFixture;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverviewInfoGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(OverviewInfoGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void overviewIncludesOnlyEachSidesInfo(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        try {
            var service = DefinedFacilities.of(colony).orElseThrow();
            var at = helper.absolutePos(new BlockPos(1, 2, 1));
            var other = at.east();
            level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(other, Blocks.STONE.defaultBlockState());
            var number = Map.of("number", "p", "min", 0, "max", 4, "step", 1, "default", 1);
            var button = Map.of("button", "b");
            var probe = Map.of("probe", "folkways_core:powered", "offset", List.of(0, 0, 0));
            var data = ScriptedFacilityFixture.definition(level, "With info", at, at, Map.of(),
                Map.of("source", "def step(s, r, a): return s, [done]", "with", Map.of()),
                Map.of("b", Map.of("kind", "manual", "routine", "b")));
            data.put("routines", Map.of("b", Map.of("source", "def step(s, r, a): return s, [done]",
                "with", Map.of())));
            data.put("readings", Map.of("r", probe, "lever", probe));
            data.put("ui", Map.of("card", Map.of(
                "build", List.of(Map.of("readout", "r", "as", "text"), number),
                "control", List.of(button, Map.of("readout", "lever", "as", "light", "label", "Lever")))));
            var problems = service.apply(service.preview("With info", Optional.of(data)));
            helper.assertTrue(problems.isEmpty(), "info facility is valid: " + problems);

            var empty = ScriptedFacilityFixture.definition(level, "No info", other, other, Map.of(),
                Map.of("source", "def step(s, r, a): return s, [done]", "with", Map.of()),
                Map.of("b", Map.of("kind", "manual", "routine", "b")));
            empty.put("routines", data.get("routines"));
            empty.put("ui", Map.of("card", Map.of("build", List.of(number), "control", List.of(button))));
            problems = service.apply(service.preview("No info", Optional.of(empty)));
            helper.assertTrue(problems.isEmpty(), "control-only facility is valid: " + problems);

            var overview = FolkwaysUiNetworkEvents.buildOverview(level, colony);
            var infoId = service.facilities().stream().filter(facility -> facility.name().equals("With info"))
                .findFirst().orElseThrow().id();
            var emptyId = service.facilities().stream().filter(facility -> facility.name().equals("No info"))
                .findFirst().orElseThrow().id();
            var note = overview.notes().stream().filter(each -> each.id().equals(infoId)).findFirst().orElseThrow();
            var title = Line.text(Component.literal("With info"));
            var off = Component.translatable("folkways.rts.facility.value.off");
            helper.assertTrue(note.build().equals(List.of(title, Line.text(Component.translatable(
                "folkways.card.info.readout", Component.literal("r"), off)))), "build info is title and text readout");
            helper.assertTrue(note.control().equals(List.of(title, Line.text(Component.translatable(
                "folkways.card.info.readout", Component.literal("Lever"), off.copy().withStyle(ChatFormatting.GRAY))))),
                "control info is title and labelled light readout");
            helper.assertTrue(!note.warns(), "a valid facility does not warn");
            var mark = overview.notes().stream().filter(each -> each.id().equals(emptyId)).findFirst().orElseThrow();
            helper.assertTrue(mark.build().isEmpty(), "settings alone add no build info");
            helper.assertTrue(mark.control().equals(List.of(Line.text(Component.literal("No info")))),
                "a facility with controls but no readings shows only its name on the control mark");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }
}
