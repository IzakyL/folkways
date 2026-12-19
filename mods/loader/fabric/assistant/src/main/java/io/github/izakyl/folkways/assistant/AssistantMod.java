package io.github.izakyl.folkways.assistant;

import io.github.izakyl.folkways.assistant.net.ToolNetwork;
import io.github.izakyl.folkways.assistant.tool.api.ToolRegistry;
import io.github.izakyl.folkways.assistant.tool.internal.ReadTools;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import net.fabricmc.api.ModInitializer;

public final class AssistantMod implements ModInitializer {
    public static final String ID = "folkways_assistant";

    @Override
    public void onInitialize() {
        PlayChannel.listen(ToolNetwork::version, ToolNetwork::register);
        ReadTools.registerDirect(ToolRegistry.DIRECT_READS);
    }
}
