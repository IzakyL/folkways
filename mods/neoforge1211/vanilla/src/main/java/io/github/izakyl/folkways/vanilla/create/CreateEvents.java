package io.github.izakyl.folkways.vanilla.create;

import io.github.izakyl.folkways.core.effect.perk.PerkPool;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.client.OverlayFrame;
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
import java.util.function.Consumer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class CreateEvents {
    private CreateEvents() {
    }

    public static void install(IEventBus modBus) {
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(CreateBuildPlugin::install));
        }

        RailPlugin.install();
        modBus.addListener(Declaring.class, RailContent::declare);
        modBus.addListener(Registering.class, RailContent::enroll);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(Client::installRail));
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(RailScene::declare));
        }

        ElevatorPlugin.install();
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(ElevatorScene::declare));
            Client.outlines(ElevatorOutlines::render);
        }
        modBus.addListener(Declaring.class, ElevatorPlugin::declare);
        modBus.addListener(Registering.class, ElevatorPlugin::enroll);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> ElevatorDispatch.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> ElevatorDispatch.forget(event.getServer()));

        DispatchPlugin.install();
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> DispatchPlugin.stopped());
        modBus.addListener((ModConfigEvent.Loading event) -> regrant(event));
        modBus.addListener((ModConfigEvent.Reloading event) -> regrant(event));
        modBus.addListener(Declaring.class, DispatchContent::declare);
        modBus.addListener(Registering.class, DispatchContent::enroll);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(DispatchScene::declare));
        }
    }

    private static void regrant(ModConfigEvent event) {
        if (event.getConfig().getSpec() == VanillaCreateConfig.SPEC) {
            PerkPool.regrant();
        }
    }

    private static final class Client {
        static void installRail() {
            NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> RailHighlight.tick());
            outlines(RailHighlight::render);
        }

        static void outlines(Consumer<OverlayFrame> draw) {
            NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> {
                if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
                    draw.accept(new OverlayFrame(event.getPoseStack(), event.getCamera().getPosition(),
                        event.getPartialTick().getGameTimeDeltaPartialTick(false)));
                }
            });
        }
    }
}
