package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.shell.golems.domain.GolemContent;
import io.github.izakyl.folkways.core.shell.golems.resident.GolemKinds;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.combat.weapon.LoadoutProfile;
import io.github.izakyl.folkways.vanilla.combat.weapon.LoadoutProfiles;
import io.github.izakyl.folkways.vanilla.patrol.PatrolContent;
import io.github.izakyl.folkways.vanilla.patrol.PatrolStaffing;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Mob;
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
        Mob mob = (Mob) BuiltInRegistries.ENTITY_TYPE.get(GolemKinds.METAL_GOLEM.id()).create(scene.level);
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
}
