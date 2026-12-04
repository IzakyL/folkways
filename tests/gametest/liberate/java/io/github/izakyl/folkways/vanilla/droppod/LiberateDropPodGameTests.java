package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.vanilla.droppod.liberate.LiberatePayload;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = "folkways_vanilla", bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder("folkways_vanilla")
@PrefixGameTestTemplate(false)
public final class LiberateDropPodGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(LiberateDropPodGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void categoriesCannotBeMixed(GameTestHelper helper) {
        ItemStack card = new ItemStack(BuiltInRegistries.ITEM.get(
            ResourceLocation.fromNamespaceAndPath("createliberate", "stratagem_gatling_sentry")));
        helper.assertTrue(!LiberatePayload.matching(card, PodBlock.Kind.EMPLACEMENT).isEmpty(), "defensive card is accepted");
        helper.assertTrue(LiberatePayload.matching(card, PodBlock.Kind.BOMBARD).isEmpty(), "defensive card is not orbital");
        helper.assertTrue(LiberatePayload.matching(card, PodBlock.Kind.ARMORY).isEmpty(), "defensive card is not equipment");
        helper.assertTrue(!DropPodContent.stack(PodBlock.Kind.EMPLACEMENT, "").isEmpty(), "optional pod registered");
        helper.succeed();
    }
}
