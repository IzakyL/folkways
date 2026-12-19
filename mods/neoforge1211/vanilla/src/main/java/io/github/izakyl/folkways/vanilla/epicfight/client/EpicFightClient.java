package io.github.izakyl.folkways.vanilla.epicfight.client;

import io.github.izakyl.folkways.vanilla.epicfight.ResidentEpicFightPatch;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.common.NeoForge;
import yesman.epicfight.api.client.event.EpicFightClientEventHooks;
import yesman.epicfight.client.events.engine.RenderEngine;

@OnlyIn(Dist.CLIENT)
public final class EpicFightClient {
    private EpicFightClient() {
    }

    public static void install(IEventBus modBus) {
        ResidentEpicFightPatch.renderingWhen(ResidentEpicFightRenderer::shouldOverride);
        modBus.addListener(EpicFightClient::registerReloadListener);
        if (ModList.get().isLoaded("geckolib")) {
            NeoForge.EVENT_BUS.addListener(ResidentGeoEventBridge.BEFORE_RENDER);
        }
        EpicFightClientEventHooks.Registry.ADD_PATCHED_ENTITY.registerEvent(event ->
            event.addPatchedEntityRenderer(PersonBody.RESIDENT.get(),
                type -> new ResidentEpicFightRenderer(event.getContext(), type)), "folkways_vanilla:resident");
    }

    static RenderEngine renderEngine() {
        return RenderEngine.getInstance();
    }

    private static void registerReloadListener(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resources -> {
            ResidentGeoMeshes.clear();
            ResidentRenderEvidence.clear();
        });
    }
}
