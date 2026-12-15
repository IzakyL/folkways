package io.github.izakyl.folkways.core.build;

import static io.github.izakyl.folkways.core.build.ShipModuleGameTests.attach;
import static io.github.izakyl.folkways.core.build.ShipModuleGameTests.room;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.build.ship.ShipAssemblies;
import io.github.izakyl.folkways.core.build.ship.ShipAssembly;
import io.github.izakyl.folkways.core.build.ship.ShipStyles;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysCoreMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ShipRoomAssemblyGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(ShipRoomAssemblyGameTests.class);
    }

    private static ShipAssembly.Room corridor() {
        var base = room("corridor");
        var knobs = base.knobs();
        knobs.putInt("length", 12);
        return new ShipAssembly.Room(base.id(), base.pattern(), knobs, base.origin(), base.rotation());
    }

    @GameTest(template = "empty", templateNamespace = "folkways_core")
    public static void shipRoomsFitAlongTheMainPassage(GameTestHelper helper) {
        var logic = new ShipAssemblies();
        var cockpit = room("cockpit");
        var forward = corridor();
        var midship = corridor();
        var aft = corridor();
        var assembly = attach(logic, new ShipAssembly(List.of(cockpit), List.of()), cockpit, "door", forward, "back");
        assembly = attach(logic, assembly, forward, "front", midship, "back");
        assembly = attach(logic, assembly, midship, "front", aft, "back");
        assembly = attach(logic, assembly, aft, "front", room("power"), "door");
        assembly = attach(logic, assembly, forward, "left", room("lookout"), "door");
        assembly = attach(logic, assembly, forward, "right", room("medbay"), "door");
        assembly = attach(logic, assembly, midship, "left", room("cargo_hold"), "door");
        assembly = attach(logic, assembly, midship, "right", room("bomb_bay"), "door");
        assembly = attach(logic, assembly, aft, "left", room("winch"), "door");
        assembly = attach(logic, assembly, aft, "right", room("droppod"), "door");

        var check = logic.check(assembly, ShipStyles.of(cockpit.pattern()).orElseThrow(), ModList.get()::isLoaded);
        helper.assertTrue(check.problems().isEmpty(), "ship assembly rejected: " + check.problems());
        helper.assertTrue(check.routing().isEmpty(), "power routing failed: " + check.routing());
        helper.succeed();
    }
}
