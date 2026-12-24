package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SortieGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(SortieGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void sortieDefinesItsOwnSetpoints(GameTestHelper helper) {
        String source;
        try (var input = SortieGameTests.class.getResourceAsStream("/sortie/helm.star")) {
            source = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        var script = FacilityScripts.compile(new FacilityScripts.Source(source, "step"));
        var here = Value.of(.5, 100, .5);
        var pose = DefinitionCodec.object(Map.of("position", here, "yaw", Value.of(30),
            "destination", Value.of(12, 105, 4)));
        var expected = Map.of(
            "fly", Map.of("position", Value.of(10.5, 100, .5), "yaw", Value.of(30)),
            "hold", Map.of("position", here, "yaw", Value.of(30)),
            "climb", Map.of("position", Value.of(12, 110, 4), "yaw", Value.of(30)),
            "descend", Map.of("position", Value.of(12, 100, 4), "yaw", Value.of(30)),
            "face", Map.of("position", here, "yaw", Value.of(-90)),
            "cruise", Map.of("velocity", Value.of(4, 0, 0), "yaw", Value.of(-90)),
            "fast", Map.of("velocity", Value.of(8, 0, 0), "yaw", Value.of(-90)),
            "stop", Map.<String, Value>of());
        expected.forEach((order, target) -> {
            var step = script.step(null, Map.of("servo.pose", pose),
                Map.of("order", new Value.Text(order), "target", Value.of(10, 64, 0)), null, Map.of(), null);
            helper.assertValueEqual(step.actions().getFirst(),
                new FacilityScripts.Write("servo", DefinitionCodec.object(target)), order);
        });
        helper.succeed();
    }
}
