package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.facility.api.ResidentSettings;
import io.github.izakyl.folkways.core.facility.api.Trial;
import io.github.izakyl.folkways.core.front.engine.operation.TrialEffects;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.ResidentKind;
import io.github.izakyl.folkways.core.shell.golems.domain.GolemContent;
import io.github.izakyl.folkways.core.shell.golems.resident.GolemKinds;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.combat.weapon.LoadoutProfile;
import io.github.izakyl.folkways.vanilla.combat.weapon.LoadoutProfiles;
import io.github.izakyl.folkways.vanilla.patrol.PatrolContent;
import io.github.izakyl.folkways.vanilla.patrol.PatrolStaffing;
import io.github.izakyl.folkways.vanilla.patrol.SentryPosts;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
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
public final class GolemPatrolGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(GolemPatrolGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void aGolemStaffsItsRouteOnlyWithinTheColonysHours(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        Mob mob = (Mob) BuiltInRegistries.ENTITY_TYPE.get(GolemKinds.HUMANOID_GOLEM.id()).create(scene.level);
        Body golem = scene.join(mob, GolemContent.BODY, 3);
        LoadoutProfiles profiles = LoadoutProfiles.of(scene.colony);
        UUID guard = profiles.create("Guard").id();
        profiles.add(guard, LoadoutProfile.Entry.weapon(ItemSpec.of(Items.IRON_SWORD)));
        profiles.assign(List.of(golem.id()), Optional.of(guard));
        UUID route = scene.colony.hold(PatrolContent.BEAT, new Claimed.Line(List.of(
            WorldPos.of(scene.level, helper.absolutePos(new BlockPos(3, 1, 5))),
            WorldPos.of(scene.level, helper.absolutePos(new BlockPos(18, 1, 5)))))).orElseThrow().id();
        PatrolStaffing staffing = PatrolStaffing.of(scene.colony);
        scene.atNoon(() -> {
            staffing.configure(scene.level, route, Set.of(guard), 1);
            helper.assertValueEqual(staffing.members(route), List.of(golem.id()), "flexible hours patrol all day");
            scene.hours(GroupTree.COLONY, false);
            staffing.tick(scene.level.getServer());
            helper.assertTrue(staffing.members(route).isEmpty(), "off duty the golem leaves its route");
            scene.hours(GroupTree.COLONY, true);
            staffing.tick(scene.level.getServer());
            helper.assertValueEqual(staffing.members(route), List.of(golem.id()), "and takes it up again on duty");
        });
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1600)
    public static void aGolemWithABowMansASentryPost(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        Body golem = scene.join(mob(scene, GolemKinds.HUMANOID_GOLEM), GolemContent.BODY, 3);
        LoadoutProfiles profiles = LoadoutProfiles.of(scene.colony);
        UUID archer = profiles.create("Archer").id();
        profiles.add(archer, LoadoutProfile.Entry.weapon(ItemSpec.of(Items.BOW)));
        profiles.assign(List.of(golem.id()), Optional.of(archer));
        scene.store.setItem(0, new ItemStack(Items.BOW));
        scene.store.setItem(1, new ItemStack(Items.ARROW, 64));
        UUID post = post(helper, scene);
        PatrolStaffing staffing = PatrolStaffing.of(scene.colony);
        scene.atNoon(() -> staffing.configure(scene.level, post, Set.of(archer), 1));
        helper.assertValueEqual(staffing.positions(post).getFirst().status(), "filled", "the post accepts the golem");
        Zombie foe = EntityType.ZOMBIE.create(scene.level);
        foe.setNoAi(true);
        foe.setGlowingTag(true);
        foe.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN));
        foe.moveTo(helper.absolutePos(new BlockPos(16, 1, 2)).getBottomCenter());
        Cleanup.on(helper, foe::discard);
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(golem.pack().countItem(Items.ARROW) > 0
                && SentryPosts.of(scene.colony).status(scene.level, golem.id(),
                    SentryPosts.of(scene.colony).zone(scene.level, post).orElseThrow()).equals("watching"),
                "the armed golem stands its post: " + golem.pack().contents() + " " + golem.mob().blockPosition()
                    + scene.told()))
            .thenExecute(() -> scene.level.addFreshEntity(foe))
            .thenWaitUntil(() -> helper.assertFalse(foe.isAlive(), "and shoots what comes into sight"))
            .thenExecute(() -> helper.assertTrue(golem.mob().getX() < helper.absolutePos(new BlockPos(13, 1, 2)).getX(),
                "without leaving the post"))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void aGolemThatCannotShootIsTurnedAwayFromAPostAndSaysSo(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        Body golem = scene.join(mob(scene, GolemKinds.METAL_GOLEM), GolemContent.BODY, 3);
        LoadoutProfiles profiles = LoadoutProfiles.of(scene.colony);
        UUID archer = profiles.create("Archer").id();
        profiles.add(archer, LoadoutProfile.Entry.weapon(ItemSpec.of(Items.BOW)));
        // Its group may still give it such a profile, which others in the group can use.
        ResidentSettings.edit(scene.colony, GroupTree.COLONY, level -> level.equipment(Optional.of(Optional.of(archer))));
        UUID post = post(helper, scene);
        PatrolStaffing staffing = PatrolStaffing.of(scene.colony);
        scene.atNoon(() -> staffing.configure(scene.level, post, Set.of(archer), 1));
        helper.assertValueEqual(SentryPosts.of(scene.colony).status(scene.level, golem.id(),
            SentryPosts.of(scene.colony).zone(scene.level, post).orElseThrow()), "unsupported_kind", "why it is not posted");
        ResidentSettings.edit(scene.colony, GroupTree.COLONY, level -> level.equipment(Optional.empty()));
        helper.assertTrue(TrialEffects.misarmed(scene.colony, scene.level.getServer(), after(scene, archer)).isPresent(),
            "whoever changes the group is told who cannot use the weapon");
        helper.succeed();
    }

    private static Trial after(ShiftScene scene, UUID profile) {
        Trial trial = new Trial(scene.colony);
        ResidentSettings.edit(trial, GroupTree.COLONY, level -> level.equipment(Optional.of(Optional.of(profile))));
        return trial;
    }

    private static Mob mob(ShiftScene scene, ResidentKind kind) {
        return (Mob) BuiltInRegistries.ENTITY_TYPE.get(kind.id()).create(scene.level);
    }

    private static UUID post(GameTestHelper helper, ShiftScene scene) {
        Set<WorldPos> cells = new LinkedHashSet<>();
        for (int x = 9; x <= 10; x++) {
            for (int z = 2; z <= 3; z++) {
                cells.add(WorldPos.of(scene.level, helper.absolutePos(new BlockPos(x, 0, z))));
            }
        }
        return scene.colony.hold(SentryPosts.ZONE, new Claimed.Area(cells)).orElseThrow().id();
    }
}
