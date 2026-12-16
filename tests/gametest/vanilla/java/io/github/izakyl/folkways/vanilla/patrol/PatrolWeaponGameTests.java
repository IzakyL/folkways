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
public final class PatrolWeaponGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(PatrolWeaponGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1000)
    public static void patrollerCarriesWeaponUntilUnstaffed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (int x = 0; x < 28; x++) {
            for (int z = 0; z < 16; z++) {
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

        int weapons = guard.pack().count(Items.IRON_SWORD);
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(guard.doing().filter(doing ->
                doing.what().equals(PatrolContent.PATROLLING)).isPresent(), "the guard starts its route"))
            .thenExecute(() -> {
                helper.assertTrue(guard.getMainHandItem().is(Items.IRON_SWORD), "the patroller shows its sword");
                helper.assertFalse(guard.weaponDrawn(), "patrol shows a presentation, not a drawn weapon");
                helper.assertValueEqual(guard.pack().count(Items.IRON_SWORD), weapons, "patrol keeps the real sword");
                zombie.moveTo(guard.getX(), guard.getY(), guard.getZ() + 7);
                zombie.setNoAi(true);
                zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                level.addFreshEntity(zombie);
            })
            .thenWaitUntil(() -> helper.assertTrue(guard.doing().filter(doing ->
                doing.toward().filter(PatrolContent.FIGHTING::equals).isPresent()).isPresent(), "the guard pursues the zombie"))
            .thenExecute(() -> {
                helper.assertTrue(guard.getMainHandItem().is(Items.IRON_SWORD), "the pursuing guard shows its sword");
                helper.assertFalse(guard.weaponDrawn(), "the sword is not physically drawn until an attack");
            })
            .thenWaitUntil(() -> helper.assertTrue(guard.weaponDrawn() && guard.doing().filter(doing ->
                doing.what().equals(PatrolContent.FIGHTING)).isPresent(), "the guard draws its real weapon to strike"))
            .thenExecute(() -> helper.assertTrue(guard.getMainHandItem().is(Items.IRON_SWORD),
                "the fighting guard shows its sword"))
            .thenWaitUntil(() -> helper.assertTrue(zombie.getHealth() < zombie.getMaxHealth(),
                "the guard strikes with its real sword"))
            .thenExecute(zombie::discard)
            .thenWaitUntil(() -> helper.assertTrue(guard.doing().filter(doing ->
                doing.what().equals(PatrolContent.PATROLLING)).isPresent(), "the guard returns to patrol"))
            .thenExecute(() -> {
                helper.assertTrue(guard.getMainHandItem().is(Items.IRON_SWORD), "the returning guard shows its sword");
                PatrolStaffing.of(colony).configure(level, route, Set.of(profile), 0);
            })
            .thenWaitUntil(() -> helper.assertTrue(guard.getMainHandItem().isEmpty()
                && guard.doing().filter(doing -> doing.what().equals(PatrolContent.PATROLLING)
                    || doing.what().equals(PatrolContent.FIGHTING)
                    || doing.toward().filter(PatrolContent.PATROLLING::equals).isPresent()
                    || doing.toward().filter(PatrolContent.FIGHTING::equals).isPresent()).isEmpty(),
                "the unstaffed guard puts its sword away"))
            .thenExecute(() -> helper.assertValueEqual(guard.pack().count(Items.IRON_SWORD), weapons,
                "exactly the original sword remains in the pack"))
            .thenSucceed();
    }

    private static void move(GameTestHelper helper, Mob mob, int x, int z) {
        BlockPos at = helper.absolutePos(new BlockPos(x, 1, z));
        mob.moveTo(at.getX() + .5, at.getY(), at.getZ() + .5);
    }
}
