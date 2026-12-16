package io.github.izakyl.folkways.core.front.client;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class JechSearchGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(JechSearchGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void brokenPinyinProviderIsDisabledAfterOneFailure(GameTestHelper helper) {
        var calls = new AtomicInteger();
        var matcher = JechSearch.guarded(new DefaultArtifactVersion("5.0.1"), (text, query) -> {
            calls.incrementAndGet();
            throw new NoClassDefFoundError("me/towdium/pinin/PinIn$Ticket");
        });
        helper.assertFalse(matcher.test("铁锭", "td"), "Missing classes must not abort search");
        helper.assertFalse(matcher.test("石头", "st"), "The failed provider stays disabled");
        helper.assertTrue(calls.get() == 1, "Subsequent searches must not retry a broken provider");
        helper.succeed();
    }
}
