package io.github.izakyl.folkways.vanilla.create.build;

import io.github.izakyl.folkways.core.build.BlueprintHandoffPanel;
import io.github.izakyl.folkways.core.build.BuildContent;
import io.github.izakyl.folkways.core.front.api.ponder.Scenes;
import io.github.izakyl.folkways.core.shell.create.build.CreateHandoffTool;

// What Create adds to building: track laid and joined as Create lays it, and a schematic handed to the colony.
public final class CreateBuildPlugin {

    private CreateBuildPlugin() {
    }

    public static void install() {
        CreateHandoffTool.install(() -> BlueprintHandoffPanel.open(CreateBlueprintHandoff::handOff));
        Scenes.add(BuildContent.ID, Scenes.scene("folkways_vanilla", "create_handoff",
            CreateHandoffScene::program));
    }
}
