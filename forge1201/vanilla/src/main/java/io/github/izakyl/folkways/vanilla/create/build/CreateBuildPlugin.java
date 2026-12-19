package io.github.izakyl.folkways.vanilla.create.build;

import io.github.izakyl.folkways.core.front.api.ponder.Scenes;
import io.github.izakyl.folkways.core.shell.create.build.CreateHandoffTool;
import io.github.izakyl.folkways.core.build.BlueprintHandoffPanel;
import io.github.izakyl.folkways.core.build.BuildContent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

// What Create adds to building: track laid and joined as Create lays it, and a schematic handed to the colony.
public final class CreateBuildPlugin {

    private CreateBuildPlugin() {
    }

    public static void install(IEventBus modBus) {
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(() -> {
                CreateHandoffTool.install(() -> BlueprintHandoffPanel.open(CreateBlueprintHandoff::handOff));
                Scenes.add(BuildContent.ID, Scenes.scene("folkways_vanilla", "create_handoff",
                    CreateHandoffScene::program));
            }));
        }
    }
}
