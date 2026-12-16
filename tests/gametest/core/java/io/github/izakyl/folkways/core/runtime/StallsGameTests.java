package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyStalls;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Stall;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Workload;
import io.github.izakyl.folkways.core.plan.internal.Diagnosis;
import io.github.izakyl.folkways.core.plan.internal.Schedule;
import io.github.izakyl.folkways.core.work.api.LaborRefusal;
import io.github.izakyl.folkways.core.work.internal.Phases;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

// What the player is told stands still: only what stays so, never a gap the next plan fills or a refusal met once.
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StallsGameTests {

    private static final ResourceLocation OWNER = ResourceLocation.fromNamespaceAndPath("folkways_test", "stalls");

    private StallsGameTests() {
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(StallsGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void diagnosticLinesKeepCountersUntilExplicitlyConsumed(GameTestHelper helper) {
        Readout readout = new Readout();
        readout.released();
        readout.broke("test");
        var phases = new Phases();
        var runners = new Runners(null, id -> {
        });
        var schedule = Schedule.EMPTY;
        var diagnosis = Diagnosis.NOTHING;
        String before = readout.line(Map.of(), phases, schedule, diagnosis, runners, 0);
        helper.assertValueEqual(readout.line(Map.of(), phases, schedule, diagnosis, runners, 0), before,
            "reading a diagnostic twice preserves counters");
        helper.assertValueEqual(
            readout.consumeLine(Map.of(), phases, schedule, diagnosis, runners, 0), before,
            "the logger consumes the accumulated counters");
        helper.assertTrue(
            readout.line(Map.of(), phases, schedule, diagnosis, runners, 0).contains("released=0"),
            "consuming starts the next logging period");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 20)
    public static void aMissingSourceNamesEachAlternative(GameTestHelper helper) {
        WorldPos at = WorldPos.of(helper.getLevel(), helper.absolutePos(BlockPos.ZERO));
        ItemSpec goods = ItemSpec.anyOf(List.of(ItemSpec.of(Items.WHEAT), ItemSpec.of(Items.WHEAT_SEEDS)));
        Stall stall = new Stall(at, LaborRefusal.NO_SOURCE, Optional.of(goods), OWNER, Optional.empty());
        TranslatableContents reason = (TranslatableContents) ColonyStalls.reason(stall).getContents();
        helper.assertValueEqual(reason.getKey(), LaborRefusal.NO_SOURCE.translationKey(), "the shortage reason");
        Component names = (Component) reason.getArgs()[0];
        helper.assertValueEqual(names.getString(),
            Items.WHEAT.getDescription().getString() + " | " + Items.WHEAT_SEEDS.getDescription().getString(),
            "the shortage names both alternatives");
        helper.assertTrue(!names.getString().contains("minecraft:"), "no raw ids in the shortage");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 20)
    public static void aPlannedStallIsToldOnlyOnceItHasStayed(GameTestHelper helper) {
        WorldPos at = WorldPos.of(helper.getLevel(), helper.absolutePos(BlockPos.ZERO));
        Stall stall = new Stall(at, LaborRefusal.NO_SOURCE,
            Optional.of(ItemSpec.of(ResourceLocation.withDefaultNamespace("bread"))), OWNER, Optional.empty());
        Stalls stalls = new Stalls();
        stalls.planned(List.of(stall), 0);
        helper.assertTrue(stalls.changed(50).isEmpty(), "a gap only just found is not told");
        helper.assertTrue(stalls.changed(100).equals(Optional.of(List.of(stall))), "a gap that stayed is told");
        helper.assertTrue(stalls.changed(150).isEmpty(), "what was told is not told again");
        stalls.planned(List.of(), 160);
        helper.assertTrue(stalls.changed(160).equals(Optional.of(List.of())), "a gap filled is no longer told");
        stalls.planned(List.of(stall), 200);
        helper.assertTrue(stalls.changed(250).isEmpty(), "a gap found again waits its while afresh");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 20)
    public static void aLastingRefusalIsToldOnceMetTwiceAndForgottenWhenWorkThereIsDone(GameTestHelper helper) {
        WorldPos at = WorldPos.of(helper.getLevel(), helper.absolutePos(BlockPos.ZERO));
        NodeSpec spec = NodeSpec.of(UUID.randomUUID(), OWNER, new WorkSite.AtBlock(at), Stances.WHEREVER,
            Workload.Once.of(1)).done();
        Stall stall = new Stall(at, LaborRefusal.NO_WAY_THERE, Optional.empty(), spec.doing(), Optional.empty());
        Stalls stalls = new Stalls();
        stalls.met(spec, LaborRefusal.GOODS_GONE, 0);
        stalls.met(spec, LaborRefusal.GOODS_GONE, 1);
        helper.assertTrue(stalls.changed(2).isEmpty(), "a refusal the next plan answers is never told");
        stalls.met(spec, LaborRefusal.NO_WAY_THERE, 10);
        helper.assertTrue(stalls.changed(11).isEmpty(), "a lasting refusal met once is not told");
        stalls.met(spec, LaborRefusal.NO_WAY_THERE, 20);
        helper.assertTrue(stalls.changed(21).equals(Optional.of(List.of(stall))), "met twice, it is told");
        stalls.done(spec);
        helper.assertTrue(stalls.changed(22).equals(Optional.of(List.of())), "work done there clears it");
        stalls.met(spec, LaborRefusal.NO_WAY_THERE, 30);
        stalls.met(spec, LaborRefusal.NO_WAY_THERE, 40);
        stalls.changed(41);
        helper.assertTrue(stalls.changed(40 + 1_200).equals(Optional.of(List.of())),
            "a refusal not met again for long enough is forgotten");
        helper.succeed();
    }
}
