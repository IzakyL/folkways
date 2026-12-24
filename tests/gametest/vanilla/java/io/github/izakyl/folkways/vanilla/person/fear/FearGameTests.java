package io.github.izakyl.folkways.vanilla.person.fear;

import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.command.combat.command.ResidentCommands;
import io.github.izakyl.folkways.core.effect.Effects;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.testing.Levels;
import io.github.izakyl.folkways.core.testing.TestWorker;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class FearGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(FearGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void aCampfireBurnSendsTheResidentAway(GameTestHelper helper) {
        floor(helper);
        var body = PersonBody.RESIDENT.get().create(helper.getLevel());
        Colony colony = Colonies.mint(helper.getLevel().getServer());
        BlockPos at = helper.absolutePos(new BlockPos(10, 1, 10));
        body.mob().moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        body.mob().setOnGround(true);
        body.mob().getRandom().setSeed(42L);
        helper.getLevel().addFreshEntity(body.mob());
        try {
            FearPresence fear = new FearPresence();
            helper.assertTrue(fear.urges(colony, worker(body), colony.view(helper.getLevel())).isEmpty(),
                "an unhurt resident has nothing to flee");
            colony.hold(PersonContent.ID, Claimed.Entity.of(body)).orElseThrow();
            body.joinColony(colony.id());
            colony.entered(body);
            var profiles = EquipmentProfiles.of(colony);
            profiles.assign(List.of(body.id()), Optional.of(profiles.create("Guard").id()));
            body.mob().hurt(helper.getLevel().damageSources().campfire(), 1.0F);
            // Unattributed fire damage searches randomly rather than sampling an attacker direction.
            // Like the real urge poll, retry if the first search happens not to find a safe footprint.
            List<Urge> urges = List.of();
            for (int attempt = 0; attempt < 20 && urges.isEmpty(); attempt++) {
                urges = fear.urges(colony, worker(body), colony.view(helper.getLevel()));
            }
            helper.assertTrue(urges.stream().anyMatch(urge -> urge.id().equals(FearPresence.FLEE)),
                "even a defender flees a campfire burn");
        } finally {
            body.mob().discard();
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void randomSamplingCannotWithdrawAnEscapeAlreadyUnderway(GameTestHelper helper) {
        floor(helper);
        Body body = PersonBody.RESIDENT.get().create(helper.getLevel());
        Colony colony = Colonies.mint(helper.getLevel().getServer());
        BlockPos at = helper.absolutePos(new BlockPos(10, 1, 10));
        body.mob().moveTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        body.mob().setNoAi(true);
        body.mob().setOnGround(true);
        helper.getLevel().addFreshEntity(body.mob());
        try {
            body.mob().hurt(helper.getLevel().damageSources().campfire(), 1);
            FearPresence fear = new FearPresence();
            List<Urge> first = List.of();
            for (int attempt = 0; attempt < 20 && first.isEmpty(); attempt++) {
                first = fear.urges(colony, worker(body), colony.view(helper.getLevel()));
            }
            helper.assertFalse(first.isEmpty(), "a safe point is found on an open floor");
            var destination = first.getFirst().take().get().spec().site().where();
            for (int attempt = 0; attempt < 100; attempt++) {
                var next = fear.urges(colony, worker(body), colony.view(helper.getLevel()));
                helper.assertValueEqual(next.size(), 1, "a running escape is offered on every tick");
                helper.assertValueEqual(next.getFirst().take().get().spec().site().where(), destination,
                    "the escape destination stays stable while travelling");
            }
        } finally {
            body.mob().discard();
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void escapingAnAttackerChoosesUsefulSeparation(GameTestHelper helper) {
        floor(helper);
        Body body = PersonBody.RESIDENT.get().create(helper.getLevel());
        BlockPos at = helper.absolutePos(new BlockPos(10, 1, 10));
        body.mob().moveTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        body.mob().getRandom().setSeed(42L);
        var attacker = body.mob().position().add(2, 0, 0);
        Colony colony = Colonies.mint(helper.getLevel().getServer());
        body.mob().setOnGround(true);
        try {
            var to = Fleeing.awayFrom(body.mob(), Optional.of(attacker), colony, colony.view(helper.getLevel()))
                .orElseThrow();
            var point = Vec3.atBottomCenterOf(to);
            helper.assertTrue(point.distanceToSqr(attacker) > body.mob().position().distanceToSqr(attacker) + 16,
                "the escape point makes useful distance from the attacker");
        } finally {
            body.mob().discard();
            colony.raze();
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void profileResponseDeterminesFlightEvenWhenWounded(GameTestHelper helper) {
        floor(helper);
        var body = PersonBody.RESIDENT.get().create(helper.getLevel());
        var zombie = EntityType.ZOMBIE.create(helper.getLevel());
        var colony = Colonies.mint(helper.getLevel().getServer());
        BlockPos at = helper.absolutePos(new BlockPos(10, 1, 10));
        body.moveTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        zombie.moveTo(body.getX() + 2, body.getY(), body.getZ());
        body.setNoAi(true);
        body.setOnGround(true);
        zombie.setNoAi(true);
        body.getRandom().setSeed(42L);
        helper.getLevel().addFreshEntity(body);
        helper.getLevel().addFreshEntity(zombie);
        colony.hold(PersonContent.ID, Claimed.Entity.of(body)).orElseThrow();
        body.joinColony(colony.id());
        colony.entered(body);
        body.pack().insert(new ItemStack(Items.IRON_SWORD));
        body.hurt(helper.getLevel().damageSources().mobAttack(zombie), 1);
        try {
            FearPresence fear = new FearPresence();
            var who = worker(body);
            helper.assertFalse(fear.urges(colony, who, colony.view(helper.getLevel())).isEmpty(),
                "actual hostile damage retains the existing flee urge");
            var profiles = EquipmentProfiles.of(colony);
            var profile = profiles.create("Guard");
            profiles.assign(List.of(body.id()), Optional.of(profile.id()));
            body.setHealth(body.getMaxHealth() * .25F);
            helper.assertTrue(fear.urges(colony, who, colony.view(helper.getLevel())).isEmpty(),
                "assigning a profile cancels an ongoing escape even for a wounded resident");
            helper.assertTrue(fear.urges(colony, who, colony.view(helper.getLevel())).isEmpty(),
                "a defender does not start a new escape from an attack");
            Levels.engage(colony, body.id(), false);
            helper.assertFalse(fear.urges(colony, who, colony.view(helper.getLevel())).isEmpty(),
                "a resident set to flee may make an immediate escape");
            Levels.engage(colony, body.id(), true);
            helper.assertTrue(fear.urges(colony, who, colony.view(helper.getLevel())).isEmpty(),
                "switching back to engage cancels the escape");
            profiles.assign(List.of(body.id()), Optional.empty());
            helper.assertFalse(fear.urges(colony, who, colony.view(helper.getLevel())).isEmpty(),
                "a sword alone does not make a resident a defender");
            ResidentCommands.of(colony).guard(body, WorldSpaces.at(body), new Vec3(1, 0, 0));
            helper.assertTrue(fear.urges(colony, who, colony.view(helper.getLevel())).isEmpty(),
                "an explicit guard order takes priority over the default flight response");
        } finally {
            body.discard();
            zombie.discard();
            colony.raze();
        }
        helper.succeed();
    }

    private static void floor(GameTestHelper helper) {
        for (int x = 0; x < 22; x++) {
            for (int z = 0; z < 22; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static Worker worker(Body body) {
        return TestWorker.of(body).effects(Effects.NONE);
    }
}
