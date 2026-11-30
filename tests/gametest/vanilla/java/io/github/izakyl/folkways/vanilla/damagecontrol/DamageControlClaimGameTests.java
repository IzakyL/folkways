package io.github.izakyl.folkways.vanilla.damagecontrol;

import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.ChangeCauses;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.wares.WaresContent;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class DamageControlClaimGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DamageControlClaimGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aRecordedClaimSuspendsRecoversAndReleasesWhenItsAreaIsDeleted(GameTestHelper helper) {
        exercise(helper, "delete");
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void turningOffRepairsReleasesASuspendedClaim(GameTestHelper helper) {
        exercise(helper, "disable");
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void resettingTheBaselineReleasesASuspendedClaim(GameTestHelper helper) {
        exercise(helper, "reset");
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void acceptingPlayerChangesReleasesASuspendedClaim(GameTestHelper helper) {
        exercise(helper, "player");
    }

    private static void exercise(GameTestHelper helper, String end) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        var pos = helper.absolutePos(new BlockPos(2, 1, 2));
        var at = WorldPos.of(level, pos);
        level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
        var claim = colony.hold(WaresContent.STORE, new Claimed.Block(at)).orElseThrow();
        var front = ColonyFront.of(colony);
        var settings = ColonySettings.empty().with("repair", new ColonySettings.Value.Flag(true));
        var zone = front.addZone(level, DamageControlContent.ID, Set.of(pos), settings).orElseThrow();
        var presence = colony.service(DamageControlContent.ID, DamageControlPresence.class).orElseThrow();
        helper.assertFalse(presence.record(zone.id(), colony.view(level)).refused(), "records the claimed chest");
        ChangeCauses.environmental(level, pos);
        level.removeBlock(pos, false);
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(colony.claim(claim.id()).isPresent() && colony.view(level).suspended(claim.id()),
                "damage within the repair baseline suspends the original claim");
            helper.assertFalse(colony.view(level).blocks(WaresContent.STORE).contains(pos)
                || colony.storesIn(level.dimension()).contains(at), "the suspended store is not available");
            level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
            helper.runAfterDelay(2, () -> {
                helper.assertTrue(colony.claim(claim.id()).isPresent() && !colony.view(level).suspended(claim.id()),
                    "the same block reactivates the original claim");
                helper.assertTrue(colony.storesIn(level.dimension()).contains(at), "the restored store is offered");
                ChangeCauses.environmental(level, pos);
                level.removeBlock(pos, false);
                helper.runAfterDelay(2, () -> {
                    helper.assertTrue(colony.view(level).suspended(claim.id()), "the second loss suspends again");
                    switch (end) {
                        case "delete" -> front.erase(zone.id());
                        case "disable" -> front.setDrawn(zone.id(),
                            settings.with("repair", new ColonySettings.Value.Flag(false)));
                        case "reset" -> presence.record(zone.id(), colony.view(level));
                        case "player" -> {
                            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
                            var player = helper.makeMockPlayer(GameType.CREATIVE);
                            NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(
                                level, pos, level.getBlockState(pos), player));
                            level.removeBlock(pos, false);
                        }
                        default -> throw new IllegalArgumentException(end);
                    }
                    helper.runAfterDelay(2, () -> {
                        helper.assertTrue(colony.claim(claim.id()).isEmpty(),
                            "ending restoration releases the suspended registration");
                        helper.succeed();
                    });
                });
            });
        });
    }
}
