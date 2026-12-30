package io.github.izakyl.folkways.core.command.combat.group;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.ClaimRelease;
import io.github.izakyl.folkways.core.colony.api.Founding;
import io.github.izakyl.folkways.core.combat.api.ColonyDamage;
import io.github.izakyl.folkways.core.combat.api.Targets;
import io.github.izakyl.folkways.core.combat.api.WeaponAttack;
import io.github.izakyl.folkways.core.command.api.SquadOrders;
import io.github.izakyl.folkways.core.command.combat.net.SelectionOrders;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.testing.TestWorker;
import io.github.izakyl.folkways.vanilla.combat.weapon.LoadoutProfile;
import io.github.izakyl.folkways.vanilla.combat.weapon.LoadoutProfiles;
import io.github.izakyl.folkways.vanilla.combat.weapon.ResidentWeapons;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import java.util.List;
import java.util.Optional;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ColonyCombatGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ColonyCombatGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void explicitOrdersRespectColonyMembership(GameTestHelper helper) {
        var scene = new SquadScene(helper);
        var people = scene.people(2);
        var ids = people.stream().map(Body::id).toList();
        var attacker = people.getFirst().mob();
        var friend = people.getLast().mob();
        var other = Founding.found(scene.level.getServer(), "outpost", Optional.empty());
        Cleanup.on(helper, other::raze);
        var target = PersonBody.RESIDENT.get().create(scene.level);
        target.moveTo(scene.player.position());
        scene.level.addFreshEntity(target);
        scene.bodies.add(target);
        helper.assertFalse(Targets.explicitlyAttackable(target, attacker, scene.player), "unaffiliated resident");
        Founding.enroll(other, target).orElseThrow(() -> new AssertionError("cannot join outpost"));
        helper.assertFalse(SelectionOrders.attack(scene.player, scene.colony.id(), ids, friend.getUUID()),
            "cannot order friendly fire");
        helper.assertTrue(SelectionOrders.attack(scene.player, scene.colony.id(), ids, target.getUUID()),
            "the player can single out a resident of another colony");
        scene.ownership.clearContext(scene.player);
        var attack = SquadOrders.attack(scene.colony, people, target);
        helper.assertTrue(attack.active(), "an extension can issue the same attack");
        helper.assertTrue(target.hurt(scene.level.damageSources().mobAttack(attacker), 2), "foreign damage applies");
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void joiningTheAttackersColonyStopsAnAttackInProgress(GameTestHelper helper) {
        var scene = new SquadScene(helper);
        var attacker = scene.people(1).getFirst();
        scene.ownership.clearContext(scene.player);
        var other = Founding.found(scene.level.getServer(), "outpost", Optional.empty());
        Cleanup.on(helper, other::raze);
        var target = PersonBody.RESIDENT.get().create(scene.level);
        target.moveTo(attacker.mob().position().add(1, 0, 0));
        scene.level.addFreshEntity(target);
        scene.bodies.add(target);
        var claim = Founding.enroll(other, target).orElseThrow(() -> new AssertionError("cannot join outpost"));
        var profiles = LoadoutProfiles.of(scene.colony);
        var profile = profiles.add(profiles.create("Melee").id(), LoadoutProfile.Entry.weapon(ItemSpec.of(Items.IRON_SWORD)));
        profiles.assign(List.of(attacker.id()), Optional.of(profile.id()));
        attacker.pack().insert(new ItemStack(Items.IRON_SWORD));
        var worker = TestWorker.of(attacker);
        var weapon = ResidentWeapons.open(worker).orElseThrow(() -> new AssertionError("cannot draw sword"));
        try {
            helper.assertTrue(weapon.explicitTarget(target, () -> true) && weapon.fire(target),
                "the weapon accepts the foreign resident");
            other.release(claim.id(), ClaimRelease.LET_GO);
            Founding.enroll(scene.colony, target).orElseThrow(() -> new AssertionError("cannot join new colony"));
            weapon.tick();
            helper.assertTrue(weapon.state() == WeaponAttack.State.STOPPED,
                "membership is checked again even if the caller still allows the attack");
        } finally {
            weapon.stop();
            ResidentWeapons.holster(worker);
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void alliesAreProtectedEvenWhenAShotHasAnotherColonyMark(GameTestHelper helper) {
        var scene = new SquadScene(helper);
        var people = scene.people(2);
        var attacker = people.getFirst().mob();
        var friend = people.getLast().mob();
        var sources = scene.level.damageSources();
        var other = Founding.found(scene.level.getServer(), "second", Optional.of(scene.player.getUUID()));
        Cleanup.on(helper, other::raze);
        helper.assertTrue(ColonyDamage.sameColony(attacker, scene.player), "shared membership");
        helper.assertFalse(friend.hurt(sources.mobAttack(attacker), 2), "melee");
        helper.assertFalse(friend.hurt(sources.playerAttack(scene.player), 2), "player");
        var arrow = EntityType.ARROW.create(scene.level);
        arrow.setOwner(scene.player);
        ColonyDamage.mark(arrow, other.id());
        helper.assertFalse(friend.hurt(sources.arrow(arrow, scene.player), 2), "another mark cannot override membership");
        helper.assertFalse(friend.hurt(sources.explosion(arrow, attacker), 2), "blast");
        helper.assertTrue(friend.hurt(sources.generic(), 2), "unrelated damage still applies");
        helper.succeed();
    }
}
