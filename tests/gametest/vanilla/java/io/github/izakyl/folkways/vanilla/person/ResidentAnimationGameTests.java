package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaMod;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLook;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLooks;
import java.util.Map;
import java.util.Optional;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class ResidentAnimationGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ResidentAnimationGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 40)
    public static void interpolatedWalkingDoesNotRequireClientVelocity(GameTestHelper helper) {
        var resident = PersonBody.RESIDENT.get().create(helper.getLevel());
        var resource = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "test");
        var model = new ResidentLook.Model(resource, resource, resource, "idle", "walk", Optional.empty(), Optional.empty(),
            ResidentLooks.FALLBACK.appearance().skin(), 1.0F);
        resident.setDeltaMovement(0, 0, 0);
        resident.walkAnimation.update(0.4F, 1.0F);
        helper.assertValueEqual(ResidentAnimation.loop(resident, model, false), "walk",
            "interpolated displacement drives walking even when GeckoLib's velocity test is false");
        resident.walkAnimation.update(0, 1.0F);
        helper.assertValueEqual(ResidentAnimation.loop(resident, model, false), "idle", "stopping restores idle");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 40)
    public static void realBoardingOverridesWalkingAndDismountRestoresIt(GameTestHelper helper) {
        var resident = PersonBody.RESIDENT.get().create(helper.getLevel());
        var boat = EntityType.BOAT.create(helper.getLevel());
        var resource = ResourceLocation.fromNamespaceAndPath("folkways_vanilla", "test");
        var model = new ResidentLook.Model(resource, resource, resource, "idle", "walk",
            Optional.of("work"), Optional.of("ride"), ResidentLooks.FALLBACK.appearance().skin(), 1.0F);
        helper.assertValueEqual(ResidentAnimation.loop(resident, model, true), "walk", "walk before boarding");
        helper.assertTrue(resident.startRiding(boat, true), "the resident must really board the boat");
        helper.assertTrue(ResidentAnimation.seated(resident), "a real seated passenger must select the rider pose");
        helper.assertValueEqual(ResidentAnimation.loop(resident, model, true), "ride",
            "vehicle motion must never select walk for the seated passenger");
        helper.assertValueEqual(ResidentAnimation.loop(resident, model, false), "ride",
            "a stationary seat must keep the same rider pose");
        var unposed = new ResidentLook.Model(resource, resource, resource, "idle", "walk", Optional.empty(), Optional.empty(),
            ResidentLooks.FALLBACK.appearance().skin(), 1.0F);
        helper.assertValueEqual(ResidentAnimation.loop(resident, unposed, true), "idle",
            "models without a seated animation keep their idle upper body while the renderer applies humanoid seated legs");
        var dining = new ResidentLook.Model(resource, resource, resource, "idle", "walk",
            Optional.of("work"), Optional.of("ride"), ResidentLooks.FALLBACK.appearance().skin(), 1.0F,
            Map.of("dining_seated", "table_meal"));
        resident.leisureMotion("dining");
        // The dedicated server does not bake model animations. Supply the authored clip to the selection
        // predicate, and also verify that the ordinary loop falls back when the clip is unavailable.
        helper.assertValueEqual(ResidentAnimation.leisure(resident, dining, "table_meal"::equals),
            Optional.of("table_meal"), "a seated table meal uses the model's authored dining animation");
        helper.assertValueEqual(ResidentAnimation.loop(resident, dining, false), "ride",
            "an unavailable clip falls back to the seated pose");
        helper.assertValueEqual(ResidentAnimation.loop(resident, model, false), "ride",
            "models without a dining clip retain seated legs for the renderer's eating gesture");
        var seatedMeal = new ResidentLook.Model(resource, resource, resource, "idle", "walk",
            Optional.empty(), Optional.of("ride"), ResidentLooks.FALLBACK.appearance().skin(), 1.0F,
            Map.of("dining", "standing_meal", "dining_seated", "seated_meal"));
        helper.assertValueEqual(ResidentAnimation.leisure(resident, seatedMeal, name -> true),
            Optional.of("seated_meal"),
            "seated meals select the composed chair and item-use clip");
        resident.leisureMotion("");
        helper.assertValueEqual(ResidentAnimation.loop(resident, dining, false), "ride",
            "finishing the meal restores the ordinary seated pose");
        resident.stopRiding();
        helper.assertTrue(!ResidentAnimation.seated(resident), "the rider pose must end on dismount");
        helper.assertValueEqual(ResidentAnimation.loop(resident, model, true), "walk", "resume walking on dismount");
        helper.assertValueEqual(ResidentAnimation.loop(resident, model, false), "idle", "and idle when stopped");
        helper.succeed();
    }
}
