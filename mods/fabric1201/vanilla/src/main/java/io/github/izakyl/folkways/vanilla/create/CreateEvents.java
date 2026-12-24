package io.github.izakyl.folkways.vanilla.create;

import io.github.izakyl.folkways.core.base.ModBootstrap;
import io.github.izakyl.folkways.core.base.PlatformModEvent;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.client.OverlayFrame;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.core.shell.create.elevator.ElevatorOutlines;
import io.github.izakyl.folkways.vanilla.create.build.CreateBuildPlugin;
import io.github.izakyl.folkways.vanilla.create.dispatch.DispatchContent;
import io.github.izakyl.folkways.vanilla.create.dispatch.DispatchPlugin;
import io.github.izakyl.folkways.vanilla.create.dispatch.DispatchScene;
import io.github.izakyl.folkways.vanilla.create.elevator.ElevatorDispatch;
import io.github.izakyl.folkways.vanilla.create.elevator.ElevatorPlugin;
import io.github.izakyl.folkways.vanilla.create.elevator.ElevatorScene;
import io.github.izakyl.folkways.vanilla.create.rail.RailPlugin;
import io.github.izakyl.folkways.vanilla.create.rail.RailScene;
import io.github.izakyl.folkways.vanilla.create.rail.domain.RailContent;
import io.github.izakyl.folkways.vanilla.create.rail.domain.RailHighlight;
import io.github.izakyl.folkways.vanilla.create.rail.domain.RailPackets;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

public final class CreateEvents implements ModInitializer {
    @Override
    public void onInitialize() {
        if (!OptionalIntegrations.CREATE.enabled()) {
            return;
        }
        PlayChannel.listen(RailPackets::register);
        VaultReadings.install();
        RailPlugin.install();
        PlatformModEvent.listen(Declaring.class, RailContent::declare);
        PlatformModEvent.listen(Registering.class, RailContent::enroll);
        ElevatorPlugin.install();
        PlatformModEvent.listen(Declaring.class, ElevatorPlugin::declare);
        PlatformModEvent.listen(Registering.class, ElevatorPlugin::enroll);
        ServerTickEvents.END_SERVER_TICK.register(ElevatorDispatch::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(ElevatorDispatch::forget);
        DispatchPlugin.install();
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> DispatchPlugin.stopped());
        PlatformModEvent.listen(Declaring.class, DispatchContent::declare);
        PlatformModEvent.listen(Registering.class, DispatchContent::enroll);
        if (ModBootstrap.client()) {
            Client.install();
        }
    }

    private static final class Client {
        static void install() {
            CreateBuildPlugin.install();
            RailScene.declare();
            ElevatorScene.declare();
            DispatchScene.declare();
            ClientTickEvents.END_CLIENT_TICK.register(client -> RailHighlight.tick());
            WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> {
                var frame = new OverlayFrame(context.matrixStack(), context.camera().getPosition(), context.tickDelta());
                RailHighlight.render(frame);
                ElevatorOutlines.render(frame);
            });
        }
    }
}
