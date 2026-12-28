package io.github.izakyl.folkways.vanilla.create;

import io.github.izakyl.folkways.core.effect.perk.PerkPool;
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
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class CreateEvents {
    private CreateEvents() {
    }

    public static void install(IEventBus modBus) {
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(CreateBuildPlugin::install));
        }

        RailPlugin.install();
        modBus.addListener(RailContent::declare);
        modBus.addListener(RailContent::enroll);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(Client::installRail));
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(RailScene::declare));
        }

        ElevatorPlugin.install();
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(ElevatorScene::declare));
            Client.outlines(ElevatorOutlines::render);
        }
        modBus.addListener(ElevatorPlugin::declare);
        modBus.addListener(ElevatorPlugin::enroll);
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) {
                ElevatorDispatch.tick(event.getServer());
            }
        });
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> ElevatorDispatch.forget(event.getServer()));

        DispatchPlugin.install();
        MinecraftForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> DispatchPlugin.stopped());
        modBus.addListener((ModConfigEvent.Loading event) -> regrant(event));
        modBus.addListener((ModConfigEvent.Reloading event) -> regrant(event));
        modBus.addListener(DispatchContent::declare);
        modBus.addListener(DispatchContent::enroll);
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
            MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> {
                if (event.phase == TickEvent.Phase.END) {
                    RailHighlight.tick();
                }
            });
            outlines(RailHighlight::render);
        }

        static void outlines(Consumer<OverlayFrame> draw) {
            MinecraftForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> {
                if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
                    draw.accept(new OverlayFrame(event.getPoseStack(), event.getCamera().getPosition(),
                        event.getPartialTick()));
                }
            });
        }
    }
}
