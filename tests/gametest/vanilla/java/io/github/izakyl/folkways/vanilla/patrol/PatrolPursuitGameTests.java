package io.github.izakyl.folkways.vanilla.patrol;

import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.runtime.LaborFixture;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.combat.weapon.LoadoutProfile;
import io.github.izakyl.folkways.vanilla.combat.weapon.LoadoutProfiles;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class PatrolPursuitGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(PatrolPursuitGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1000,
        batch = "patrol_pursuit")
    public static void engagedPatrollerPursuesBeyondLeashAndReturnsAfterKill(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (int x = 0; x < 28; x++) {
            for (int z = 0; z < 12; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        Colony colony = Colonies.mint(level.getServer());
        ResidentEntity guard = PersonBody.RESIDENT.get().create(level);
        Zombie zombie = EntityType.ZOMBIE.create(level);
        move(helper, guard, 3, 5);
        level.addFreshEntity(guard);
        colony.hold(PersonContent.ID, Claimed.Entity.of(guard)).orElseThrow();
        guard.joinColony(colony.id());
        // This test exercises the leash, not the changing daylight sight radius.
        guard.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 1000));
        guard.pack().insert(new ItemStack(Items.IRON_SWORD));
        LoadoutProfiles profiles = LoadoutProfiles.of(colony);
        UUID profile = profiles.create("Melee").id();
        profiles.add(profile, LoadoutProfile.Entry.weapon(ItemSpec.of(Items.IRON_SWORD)));
        profiles.assign(List.of(guard.id()), Optional.of(profile));
        UUID route = colony.hold(PatrolContent.BEAT, new Claimed.Line(List.of(
            WorldPos.of(level, helper.absolutePos(new BlockPos(3, 1, 5))),
            WorldPos.of(level, helper.absolutePos(new BlockPos(8, 1, 5)))))).orElseThrow().id();
        PatrolStaffing.of(colony).configure(level, route, Set.of(profile), 1);
        PatrolPresence patrol = colony.service(PatrolContent.ID, PatrolPresence.class).orElseThrow();
        patrol.refresh(level.getServer());
        LaborFixture simulation = new LaborFixture(colony, level);
        Cleanup.on(helper, () -> {
            simulation.close();
            zombie.discard();
            guard.discard();
            colony.raze();
        });
        helper.onEachTick(simulation::tick);

        float[] heldHealth = new float[1];
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(guard.doing().filter(doing ->
                doing.what().equals(PatrolContent.PATROLLING)).isPresent(), "the guard starts its route"))
            .thenExecute(() -> {
                move(helper, zombie, 6, 5);
                zombie.setNoAi(true);
                zombie.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 1000));
                zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                level.addFreshEntity(zombie);
            })
            .thenWaitUntil(() -> helper.assertTrue(zombie.getHealth() < zombie.getMaxHealth()
                && zombie.getLastHurtByMob() == guard,
                "a patrol sword strikes the zombie inside the leash"))
            .thenExecute(() -> {
                var worker = io.github.izakyl.folkways.core.testing.TestWorker.of(guard);
                Zombie nearby = EntityType.ZOMBIE.create(level);
                move(helper, nearby, 7, 5);
                helper.assertTrue(patrol.teams().permission(worker, nearby).getAsBoolean(),
                    "another enemy in the leash remains permitted during pursuit");
                move(helper, nearby, 23, 5);
                nearby.setTarget(guard);
                helper.assertTrue(patrol.teams().permission(worker, nearby).getAsBoolean(),
                    "a monster attacking a team member remains permitted outside the leash");
                nearby.discard();
                heldHealth[0] = zombie.getHealth();
                move(helper, zombie, 23, 5);
            })
            .thenWaitUntil(() -> helper.assertTrue(zombie.getHealth() < heldHealth[0]
                && zombie.getLastHurtByMob() == guard,
                "the guard pursues and strikes the same zombie beyond both route endpoints' leash"))
            .thenWaitUntil(() -> helper.assertFalse(zombie.isAlive(), "the guard finishes the fight"))
            .thenWaitUntil(() -> helper.assertTrue(guard.doing().filter(doing ->
                doing.what().equals(PatrolContent.PATROLLING)).isPresent()
                && guard.distanceToSqr(WorldPos.of(level, helper.absolutePos(new BlockPos(8, 1, 5)))
                    .cell().getCenter()) < 36, "the guard returns to its route after the kill"))
            .thenSucceed();
    }

    private static void move(GameTestHelper helper, Mob mob, int x, int z) {
        BlockPos at = helper.absolutePos(new BlockPos(x, 1, z));
        mob.moveTo(at.getX() + .5, at.getY(), at.getZ() + .5);
    }
}
