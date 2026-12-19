package io.github.izakyl.folkways.assistant;

import io.github.izakyl.folkways.assistant.net.ToolNetwork;
import io.github.izakyl.folkways.assistant.tool.api.ToolRegistry;
import io.github.izakyl.folkways.assistant.tool.internal.ReadTools;
import io.github.izakyl.folkways.core.base.net.PlayChannel;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(AssistantMod.ID)
public final class AssistantMod {

    public static final String ID = "folkways_assistant";

    public AssistantMod(FMLJavaModLoadingContext context) {
        PlayChannel.listen(context.getModEventBus(), ToolNetwork::version, ToolNetwork::register);
        ReadTools.registerDirect(ToolRegistry.DIRECT_READS);
    }
}
