package io.github.izakyl.folkways.vanilla.epicfight.client;

import io.github.izakyl.folkways.vanilla.epicfight.ResidentEpicFightPatch;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import yesman.epicfight.api.client.forgeevent.PatchedRenderersEvent;
import yesman.epicfight.client.ClientEngine;
import yesman.epicfight.client.events.engine.RenderEngine;

@OnlyIn(Dist.CLIENT)
public final class EpicFightClient {
    private EpicFightClient() {
    }

    public static void install(IEventBus modBus) {
        ResidentEpicFightPatch.renderingWhen(ResidentEpicFightRenderer::shouldOverride);
        modBus.addListener(EpicFightClient::registerReloadListener);
        if (ModList.get().isLoaded("geckolib")) {
            MinecraftForge.EVENT_BUS.addListener(ResidentGeoEventBridge.BEFORE_RENDER);
        }
        modBus.addListener((PatchedRenderersEvent.Add event) ->
            event.addPatchedEntityRenderer(PersonBody.RESIDENT.get(),
                type -> new ResidentEpicFightRenderer(event.getContext(), type)));
    }

    static RenderEngine renderEngine() {
        return ClientEngine.getInstance().renderEngine;
    }

    private static void registerReloadListener(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resources -> {
            ResidentGeoMeshes.clear();
            ResidentRenderEvidence.clear();
        });
    }
}
