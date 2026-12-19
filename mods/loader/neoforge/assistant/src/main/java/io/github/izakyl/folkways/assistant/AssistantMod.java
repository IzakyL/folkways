package io.github.izakyl.folkways.assistant;

import io.github.izakyl.folkways.assistant.net.ToolNetwork;
import io.github.izakyl.folkways.assistant.tool.api.ToolRegistry;
import io.github.izakyl.folkways.assistant.tool.internal.ReadTools;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod(AssistantMod.ID)
public final class AssistantMod {

    public static final String ID = "folkways_assistant";

    public AssistantMod(IEventBus bus) {
        PlayChannel.listen(bus, ToolNetwork::version, ToolNetwork::register);
        ReadTools.registerDirect(ToolRegistry.DIRECT_READS);
    }
}
