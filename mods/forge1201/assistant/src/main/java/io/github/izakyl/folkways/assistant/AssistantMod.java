package io.github.izakyl.folkways.assistant;

import io.github.izakyl.folkways.assistant.tool.api.ToolRegistry;
import io.github.izakyl.folkways.assistant.tool.internal.ReadTools;
import net.minecraftforge.fml.common.Mod;

@Mod(AssistantMod.ID)
public final class AssistantMod {

    public static final String ID = "folkways_assistant";

    public AssistantMod() {
        ReadTools.registerDirect(ToolRegistry.DIRECT_READS);
    }
}
