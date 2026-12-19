package io.github.izakyl.folkways.vanilla.epicfight.client;

import io.github.izakyl.folkways.vanilla.epicfight.ResidentEpicFightPatch;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLook;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLooks;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import yesman.epicfight.api.client.forgeevent.PatchedRenderersEvent;

@OnlyIn(Dist.CLIENT)
public final class EpicFightClient {
    private EpicFightClient() {
    }

    public static void install(IEventBus modBus) {
        ResidentEpicFightPatch.renderingWhen(EpicFightClient::shouldOverride);
        modBus.addListener(EpicFightClient::registerReloadListener);
        if (ModList.get().isLoaded("geckolib")) {
            ResidentGeoEventBridge.install();
        }
        modBus.addListener((PatchedRenderersEvent.Add event) ->
            event.addPatchedEntityRenderer(PersonBody.RESIDENT.get(),
                type -> new ResidentEpicFightRenderer(event.getContext(), type)));
    }

    /** Combat always draws the armature that owns its hit frames, including a model's explicit fallback skin. */
    public static boolean shouldOverride(ResidentEntity resident) {
        ResidentEpicFightPatch patch = ResidentEpicFightPatch.of(resident);
        if (patch != null && patch.actionOwnsPose()) {
            return true;
        }
        // Existing work, leisure, fishing and riding presentations have their own authored poses.
        if (resident.swinging || !resident.leisureMotion().isEmpty() || resident.castLine().isPresent()
                || resident.isPassenger()) {
            return false;
        }
        return ResidentLooks.of(resident).appearance() instanceof ResidentLook.Skin || ResidentGeoMeshes.supports(resident);
    }

    private static void registerReloadListener(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resources -> {
            ResidentGeoMeshes.clear();
            ResidentRenderEvidence.clear();
        });
    }
}
