package io.github.izakyl.folkways.vanilla.perf;

import io.github.izakyl.folkways.core.colony.internal.IdleColonyCostFixture;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class IdleColonyCostGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(IdleColonyCostGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core", timeoutTicks = 600)
    public static void idleColonyCost(GameTestHelper helper) {
        IdleColonyCostFixture.measure(helper);
    }
}
