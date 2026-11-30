package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.build.api.BuildingCompletion;
import io.github.izakyl.folkways.core.card.net.CardStatus;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.front.engine.colony.HeldFacilities;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class BedFacilityGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(BedFacilityGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void aDestroyedBedRecoversUntilItsCardExplicitlyReleasesIt(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var foot = helper.absolutePos(new BlockPos(1, 2, 1));
        var head = foot.south();
        var bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
        Runnable restore = () -> {
            level.setBlockAndUpdate(foot, bed.setValue(BedBlock.PART, BedPart.FOOT));
            level.setBlockAndUpdate(head, bed.setValue(BedBlock.PART, BedPart.HEAD));
        };
        restore.run();
        var site = WorldPos.of(level, foot);
        var claim = colony.hold(LivingContent.BED, new Claimed.Block(site)).orElseThrow();
        helper.assertValueEqual(BuildingCompletion.publish(colony, level, foot, new Vec3i(1, 1, 2)),
            BuildingCompletion.Result.CREATED, "the bed is in an automatic repair baseline");
        var resident = PersonBody.RESIDENT.get().create(level);
        resident.setNoAi(true);
        resident.moveTo(foot.east().getCenter());
        level.addFreshEntity(resident);
        colony.hold(PersonBody.ID, Claimed.Entity.of(resident)).orElseThrow();
        Cleanup.on(helper, () -> {
            resident.discard();
            colony.raze();
        });
        var living = colony.service(LivingContent.ID, LivingPresence.class).orElseThrow();
        living.reconcileBeds(level.getServer());
        helper.assertTrue(living.bedFor(resident.getUUID()).filter(site::equals).isPresent(),
            "the resident has the registered bed before damage");
        level.destroyBlock(foot, false);
        level.destroyBlock(head, false);
        helper.runAfterDelay(2, () -> {
            living.reconcileBeds(level.getServer());
            var held = HeldFacilities.find(colony, claim.id()).orElseThrow();
            helper.assertTrue(held.invalidReason(level).isPresent() && colony.claimAt(site).isPresent(),
                "damage retains the original card, but marks the bed inactive");
            helper.assertTrue(living.bedFor(resident.getUUID()).isEmpty(), "a destroyed bed is not assigned");
            level.setBlockAndUpdate(foot, Blocks.STONE.defaultBlockState());
            helper.runAfterDelay(2, () -> {
                var status = CardStatus.of(level.getServer(), colony, held);
                helper.assertTrue(!status.lines().isEmpty() && held.invalidReason(level).isPresent(),
                    "replacement by a different block is inactive and the card reports why");
                restore.run();
                helper.runAfterDelay(2, () -> {
                    living.reconcileBeds(level.getServer());
                    helper.assertTrue(held.invalidReason(level).isEmpty()
                        && colony.claimAt(site).filter(claim::equals).isPresent(),
                        "restoring the bed revives the same facility without registering it");
                    helper.assertTrue(living.bedFor(resident.getUUID()).filter(site::equals).isPresent(),
                        "the resident can use the recovered bed");
                    var sleep = new SleepAction(living, level, foot, 20);
                    sleep.spec().gesture().progress(resident, 0, 20, foot);
                    helper.assertTrue(resident.isSleeping(), "the actual sleep gesture uses the recovered bed");
                    sleep.spec().gesture().release(resident);
                    helper.assertTrue(held.run(null, HeldFacilities.RELEASE, Map.of()).isEmpty()
                        && colony.claim(claim.id()).isEmpty(), "the card's delete operation explicitly removes the bed");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void anExplosionReleasesAnUnprotectedBedClaim(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        Cleanup.on(helper, colony::raze);
        var foot = helper.absolutePos(new BlockPos(1, 2, 1));
        var head = foot.south();
        var bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
        level.setBlockAndUpdate(foot, bed.setValue(BedBlock.PART, BedPart.FOOT));
        level.setBlockAndUpdate(head, bed.setValue(BedBlock.PART, BedPart.HEAD));
        var site = WorldPos.of(level, foot);
        var claim = colony.hold(LivingContent.BED, new Claimed.Block(site)).orElseThrow();
        level.explode(null, foot.getX() + .5, foot.getY() + .5, foot.getZ() + .5,
            2, Level.ExplosionInteraction.TNT);
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(!Housing.isBed(level.getBlockState(foot)), "the explosion destroys the registered bed");
            helper.assertTrue(colony.claim(claim.id()).isEmpty(),
                "explosion damage releases the unprotected bed");
            level.setBlockAndUpdate(foot, bed.setValue(BedBlock.PART, BedPart.FOOT));
            level.setBlockAndUpdate(head, bed.setValue(BedBlock.PART, BedPart.HEAD));
            helper.runAfterDelay(2, () -> {
                helper.assertTrue(colony.claim(claim.id()).isEmpty(),
                    "restoring the exploded bed does not inherit the registration");
                helper.succeed();
            });
        });
    }

}
