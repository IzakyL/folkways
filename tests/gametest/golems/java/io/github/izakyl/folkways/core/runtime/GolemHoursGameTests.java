package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.colony.internal.ColonySnapshot;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.facility.api.GroupTree;
import io.github.izakyl.folkways.core.facility.api.ResidentGroups;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Participation;
import io.github.izakyl.folkways.core.resident.api.Participations;
import io.github.izakyl.folkways.core.resident.api.Stake;
import io.github.izakyl.folkways.core.shell.golems.domain.GolemContent;
import io.github.izakyl.folkways.core.shell.golems.resident.GolemKinds;
import io.github.izakyl.folkways.core.testing.TestWorker;
import io.github.izakyl.folkways.core.work.api.Urge;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Golems have no needs, but keep the same working hours as everyone else. */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GolemHoursGameTests {
    private static final ResourceLocation PATROL = ResourceLocation.fromNamespaceAndPath("folkways_core", "golem_patrol_test");
    private static final Map<UUID, List<Urge>> PATROLS = new HashMap<>();

    @SubscribeEvent
    public static void declare(Declaring event) {
        event.urges(PATROL, (colony, who, view) -> PATROLS.getOrDefault(who.resident().id(), List.of()));
        GolemKinds.ALL.forEach(kind -> Participations.register(kind.id(), Stake.urge(PATROL), Participation.ALWAYS));
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(GolemHoursGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1600)
    public static void aGolemOffDutyPutsItsGoodsAwayAndResumesWithItsShift(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        scene.store.setItem(0, new ItemStack(Items.OAK_PLANKS, ShiftScene.LOAD));
        Body golem = golem(scene);
        scene.ask();
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(planks(golem) == ShiftScene.LOAD,
                "a golem with flexible hours works" + scene.told()))
            .thenExecute(() -> scene.hours(GroupTree.COLONY, false))
            .thenWaitUntil(() -> helper.assertTrue(planks(golem) == 0
                && scene.stored(Items.OAK_PLANKS) == ShiftScene.LOAD, "it puts the goods away" + scene.told()))
            .thenIdle(100)
            .thenExecute(() -> {
                helper.assertTrue(scene.finished.isEmpty() && planks(golem) == 0, "and takes nothing up off duty");
                UUID crew = ResidentGroups.create(scene.colony, "Golems", Optional.empty(), Optional.empty())
                    .orElseThrow();
                ResidentGroups.assign(scene.colony, Set.of(golem.id()), Optional.of(crew));
                scene.hours(crew, true);
            })
            .thenWaitUntil(() -> helper.assertValueEqual(scene.finished, List.of(golem.id()),
                "its group's hours bring it back" + scene.told()))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void aGolemIsOfferedPatrolsOnlyWithinItsHours(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        Body golem = golem(scene);
        Urge patrol = new Urge(PATROL, Urge.NOW, true, () -> {
            throw new AssertionError("not executing");
        }).asWork();
        Urge order = new Urge(PATROL, Urge.NOW, true, () -> {
            throw new AssertionError("not executing");
        }, Urge.Priority.CONTROL);
        PATROLS.put(golem.id(), List.of(patrol, order));
        try {
            helper.assertTrue(offered(scene, golem).contains(patrol), "a golem on duty patrols");
            scene.hours(GroupTree.COLONY, false);
            helper.assertTrue(!offered(scene, golem).contains(patrol) && offered(scene, golem).contains(order),
                "off duty it only answers the player");
            scene.hours(golem.id(), true);
            helper.assertTrue(offered(scene, golem).contains(patrol), "its own hours come first");
        } finally {
            PATROLS.remove(golem.id());
        }
        helper.succeed();
    }

    private static List<Urge> offered(ShiftScene scene, Body golem) {
        ColonyData data = ColonyData.find(scene.level.getServer(), scene.colony.id()).orElseThrow();
        List<List<Urge>> found = new ArrayList<>();
        scene.atNoon(() -> found.add(new Urges().offered(data, ColonySnapshot.of(data, scene.level), golem,
            TestWorker.of(golem))));
        return found.getFirst();
    }

    private static Body golem(ShiftScene scene) {
        Mob mob = (Mob) BuiltInRegistries.ENTITY_TYPE.get(GolemKinds.HUMANOID_GOLEM.id()).create(scene.level);
        return scene.join(mob, GolemContent.BODY, 3);
    }

    private static int planks(Body body) {
        return body.pack().count(Items.OAK_PLANKS);
    }
}
