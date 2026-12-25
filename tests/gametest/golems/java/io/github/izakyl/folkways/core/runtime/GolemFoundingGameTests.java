package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.colony.api.Founding;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.shell.golems.domain.GolemContent;
import io.github.izakyl.folkways.core.shell.golems.resident.GolemKinds;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A golem an add-on gives a colony belongs to no player, yet joins and works like one handed over by its owner. */
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GolemFoundingGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(GolemFoundingGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1600)
    public static void anEnrolledGolemIsBoundAndWorks(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        scene.store.setItem(0, new ItemStack(Items.OAK_PLANKS, ShiftScene.LOAD));
        Mob golem = golem(scene);
        scene.place(golem, 3);
        var claim = Founding.enroll(scene.colony, golem).orElseThrow();
        helper.assertValueEqual(claim.owner(), GolemContent.BODY, "whom the golem is held for");
        helper.assertValueEqual(Bodies.of(golem).orElseThrow().colonyId(), Optional.of(scene.colony.id()),
            "the golem's colony");
        scene.ask();
        helper.startSequence()
            .thenWaitUntil(() -> helper.assertValueEqual(scene.finished, List.of(golem.getUUID()),
                "the work done" + scene.told()))
            .thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void anUnloadedGolemLeavesNoClaim(GameTestHelper helper) {
        ShiftScene scene = new ShiftScene(helper);
        Mob golem = golem(scene);
        golem.moveTo(helper.absolutePos(BlockPos.ZERO).offset(100_000, 0, 0).getBottomCenter());
        scene.level.addFreshEntity(golem);
        try {
            helper.assertTrue(scene.level.getEntity(golem.getUUID()) == null, "the far chunk is not loaded");
            helper.assertTrue(Founding.enroll(scene.colony, golem).isEmpty(), "an unloaded golem is refused");
            helper.assertTrue(scene.colony.claimOf(golem.getUUID()).isEmpty()
                && Bodies.colonyOf(golem).isEmpty(), "neither side is bound");
        } finally {
            golem.discard();
        }
        helper.succeed();
    }

    private static Mob golem(ShiftScene scene) {
        return (Mob) BuiltInRegistries.ENTITY_TYPE.get(GolemKinds.HUMANOID_GOLEM.id()).create(scene.level);
    }
}
