package io.github.izakyl.folkways.vanilla.person;

import io.github.izakyl.folkways.core.base.PlatformEvent;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.PlatformModEvent;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import io.github.izakyl.folkways.core.colony.api.PackKeeps;
import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.extension.api.Relating;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.ui.RegisteringUi;
import io.github.izakyl.folkways.core.library.Shelves;
import io.github.izakyl.folkways.core.work.api.WorkExertion;
import io.github.izakyl.folkways.core.world.api.WorldEvents;
import io.github.izakyl.folkways.vanilla.person.living.LivingContent;
import io.github.izakyl.folkways.vanilla.person.living.LivingEvents;
import io.github.izakyl.folkways.vanilla.person.living.MoodParticles;
import io.github.izakyl.folkways.vanilla.person.look.LookSet;
import io.github.izakyl.folkways.vanilla.person.look.ModelLibrary;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLook;
import io.github.izakyl.folkways.vanilla.person.look.ResidentLooks;
import io.github.izakyl.folkways.vanilla.person.look.ResidentModelPackets;
import io.github.izakyl.folkways.vanilla.person.look.ResidentModels;
import io.github.izakyl.folkways.vanilla.person.name.NamePool;
import io.github.izakyl.folkways.vanilla.person.name.ResidentNames;
import io.github.izakyl.folkways.vanilla.person.trait.Trait;
import io.github.izakyl.folkways.vanilla.person.trait.Traits;
import io.github.izakyl.folkways.vanilla.person.walk.Doorways;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.registry.DynamicRegistries;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;

public final class PersonPlugin {
    private PersonPlugin() {
    }

    public static void install() {
        PersonBody.register();
        MoodParticles.register();
        LivingEvents.register();
        WorldEvents.onLeave(Doorways::onLeaveLevel);
        PlatformModEvent.listen(Declaring.class, PersonContent::declare);
        PlatformModEvent.listen(Relating.class, PersonContent::relate);
        PlatformModEvent.listen(Registering.class, PersonContent::enroll);
        PlatformModEvent.listen(RegisteringUi.class, PersonContent::editors);
        Shelves.register(ModelLibrary.SHELF, ModelLibrary.SKINS);
        DynamicRegistries.registerSynced(ResidentLooks.REGISTRY, ResidentLook.CODEC);
        DynamicRegistries.registerSynced(LookSet.REGISTRY, LookSet.CODEC);
        DynamicRegistries.registerSynced(ResidentNames.REGISTRY, NamePool.CODEC);
        DynamicRegistries.registerSynced(Traits.REGISTRY, Trait.CODEC);
        PlayChannel.listen(ResidentModelPackets::register);
        ResourceManagerHelper.get(PackType.SERVER_DATA).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override
            public ResourceLocation getFabricId() {
                return PlatformIds.of("folkways_vanilla", "resident_models");
            }

            @Override
            public void onResourceManagerReload(ResourceManager resources) {
                ResidentModels.rescan(resources);
            }
        });
        PlatformEvent.listen(WorkExertion.class, LivingContent::exerted);
        PackKeeps.add(LivingContent::rations);
        ServerPlayConnectionEvents.JOIN.register((connection, sender, server) ->
            ResidentModelPackets.offerTo(connection.player));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> ResidentModels.forgetServer());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            ResidentModels.forgetServer();
            Doorways.forgetServer();
        });
    }
}
