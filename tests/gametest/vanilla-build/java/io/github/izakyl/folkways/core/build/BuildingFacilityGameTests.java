package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.colony.api.Visibility;
import io.github.izakyl.folkways.core.card.net.CardStatus;
import io.github.izakyl.folkways.core.colony.api.ClaimRelease;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.facility.api.Operations;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.core.world.api.Fields;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Optional;
import java.util.Set;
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
public final class BuildingFacilityGameTests {

    private static final ResourceLocation ZONE = ResourceLocation.parse("folkways_vanilla:farm");

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(BuildingFacilityGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void hiddenChild(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        try {
            WorldPos at = WorldPos.of(level, helper.absolutePos(new BlockPos(2, 1, 2)));
            var parent = colony.hold(ZONE, new Claimed.Area(Set.of(at))).orElseThrow();
            var child = colony.hold(ZONE, new Claimed.Area(Set.of(at.at(at.cell().east())))).orElseThrow();
            colony.relate(child.id(), Visibility.HIDDEN, Optional.of(parent.id()));
            helper.assertTrue(Operations.find(colony, child.id()).isPresent(), "hidden facility is addressable");
            helper.assertTrue(Operations.shown(colony).stream().noneMatch(item -> item.id().equals(child.id())),
                "hidden facility omitted from the book list");
            helper.assertTrue(Facilities.at(level, colony, at.at(at.cell().east())).stream()
                .noneMatch(item -> item.id().equals(child.id())), "hidden facility cannot be clicked");
            var parentCard = CardStatus.of(level.getServer(), colony, Operations.find(colony, parent.id()).orElseThrow());
            helper.assertTrue(parentCard.rows().containsKey("facility_children"), "parent card lists hidden children");
            colony.release(parent.id(), ClaimRelease.LET_GO);
            helper.assertTrue(colony.claim(child.id()).isEmpty(), "releasing parent releases child");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void independentScriptFacilities(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        try {
            BlockPos anchor = helper.absolutePos(new BlockPos(2, 1, 2));
            var building = Buildings.completed(colony, new Building(java.util.UUID.randomUUID(),
                "pattern:folkways_core:test/building_facility", new CompoundTag(), "Workshop", WorldPos.of(level, anchor), Direction.NORTH,
                List.of(anchor, anchor.east()), Marks.EMPTY, level.getGameTime()), Optional.of("""
                    def on_built(b):
                        set("fields/test", {"field": "comfort", "at": b.local(0, 0, 0), "strength": 3, "radius": 8})
                        set("facilities/test", {"kind": "folkways_vanilla:farm", "dimension": b.dim,
                            "cells": [b.local(0, 0, 0)]})
                    """));
            helper.assertValueEqual(building.problems(), List.of(), "script problems");
            helper.assertValueEqual(building.ledger().size(), 2, "script ledger");
            helper.assertTrue(!Fields.published(level, colony.id()).isEmpty(), "field published");
            io.github.izakyl.folkways.core.state.internal.FacilityStateEntries.unload(colony, level.getServer());
            helper.assertTrue(Fields.published(level, colony.id()).isEmpty(), "unload withdraws field");
            io.github.izakyl.folkways.core.state.internal.FacilityStateEntries.refresh(colony, level.getServer());
            helper.assertTrue(!Fields.published(level, colony.id()).isEmpty(), "persisted field restored");
            var child = colony.claims().stream().filter(claim -> claim.owner().equals(ZONE))
                .findFirst().orElseThrow();
            helper.assertTrue(child.parent().isEmpty(), "script facility is independent");
            helper.assertTrue(Operations.find(colony, building.id()).isEmpty(), "building has no card");
            helper.assertTrue(Buildings.undo(colony, building).failed().isEmpty(), "ledger undo");
            helper.assertTrue(Fields.published(level, colony.id()).isEmpty(), "ledger field withdrawn");
            helper.assertTrue(colony.claim(child.id()).isEmpty(), "script facility removed by undo");
        } finally {
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void creativeRecordHasNoFacility(GameTestHelper helper) {
        creativeRecord(helper, true);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 200)
    public static void creativeCanDisableAutomaticMaintenance(GameTestHelper helper) {
        creativeRecord(helper, false);
    }

    private static void creativeRecord(GameTestHelper helper, boolean autoDamageControl) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var presence = colony.service(BuildContent.ID, BuildPresence.class).orElseThrow();
        BlockPos anchor = helper.absolutePos(new BlockPos(3, 1, 3));
        ResourceLocation patternId = ResourceLocation.parse("folkways_core:test/building_facility");
        Pattern pattern = Pattern.inline(patternId, """
            def draw(site):
                return [part("base", site.zone, ["minecraft:cobblestone"])]
            """);
        var chosen = Chosen.load(pattern.knobs(), new CompoundTag());
        var raised = Rounds.drawOnce(level, pattern, new Hint.Zone(anchor, anchor.east().south()), chosen,
            Direction.NORTH).thenCompose(once -> {
                var drafted = (Rounds.Once.Drafted) once;
                return BuildPackets.raised(level, presence, drafted.blueprint(), drafted.corner(),
                    "pattern:" + patternId, BuildPackets.maintenance(chosen.save(), autoDamageControl),
                    Direction.NORTH, drafted.marks(), Optional.empty());
            });
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, raised::isDone, "building raised"))
            .thenExecute(() -> {
                try {
                    helper.assertTrue(raised.join().filed(), "creative placement succeeds");
                    var building = Buildings.all(colony).getFirst();
                    WorldPos at = WorldPos.of(level, anchor);
                    helper.assertTrue(building.cells().contains(anchor), "building records the drawing cells");
                    helper.assertTrue(Facilities.at(level, colony, at).stream()
                        .noneMatch(item -> item.id().equals(building.id())), "building cannot be clicked");
                    helper.assertTrue(!Facilities.protectedAt(level, anchor), "building contributes no protection");
                    helper.assertTrue(Operations.find(colony, building.id()).isEmpty(), "building has no card");
                    helper.assertTrue(level.getBlockState(anchor).is(Blocks.COBBLESTONE), "blocks remain");
                    var regions = colony.claims(ResourceLocation.parse("folkways_vanilla:damage_control"));
                    helper.assertValueEqual(regions.size(), autoDamageControl ? 1 : 0,
                        "the construction toggle controls creation of the ordinary damage control region");
                    if (autoDamageControl) {
                        helper.assertTrue(regions.getFirst().parent().isEmpty(), "the zone is independent");
                        helper.assertTrue(regions.getFirst().what() instanceof Claimed.Area area
                            && area.covered().contains(at), "the zone covers the completed drawing");
                    }
                } finally {
                    colony.raze();
                }
            }).thenSucceed();
    }
}
