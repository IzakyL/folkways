package io.github.izakyl.folkways.vanilla.create;

import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.vanilla.create.build.CreateBuildPlugin;
import io.github.izakyl.folkways.vanilla.create.dispatch.DispatchPlugin;
import io.github.izakyl.folkways.vanilla.create.elevator.ElevatorPlugin;
import io.github.izakyl.folkways.vanilla.create.rail.RailPlugin;
import io.github.izakyl.folkways.vanilla.create.rail.domain.RailPackets;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

public final class ForgeCreate {
    private ForgeCreate() {
    }

    public static void install(IEventBus bus, FMLJavaModLoadingContext context) {
        PlayChannel.listen(bus, RailPackets::register);
        VanillaCreateConfig.register(context);
        CreateBuildPlugin.install(bus);
        RailPlugin.install(bus);
        ElevatorPlugin.install(bus);
        DispatchPlugin.install(bus);
    }
}
