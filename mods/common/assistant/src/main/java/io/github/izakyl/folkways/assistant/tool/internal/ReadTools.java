package io.github.izakyl.folkways.assistant.tool.internal;

import io.github.izakyl.folkways.assistant.tool.api.ToolRegistry;
import io.github.izakyl.folkways.core.state.internal.DraftTools;
import java.util.concurrent.CompletableFuture;

public final class ReadTools {

    private ReadTools() {
    }

    public static ToolRegistry create() {
        ToolRegistry registry = new ToolRegistry();
        io.github.izakyl.folkways.core.state.internal.ReadTools.register(registry);
        return registry;
    }

    public static void registerDirect(ToolRegistry.DirectReads registry) {
        registry.register(DraftTools.spec(), DraftTools::draft);
        registry.register(MechanicsReads.spec(), (player, args) ->
                CompletableFuture.completedFuture(MechanicsReads.read(player, args)));
        MechanismReads.register(registry);
        for (var function : WorldReads.functions()) {
            registry.register(function.spec(), (player, args) -> CompletableFuture.completedFuture(
                    WorldReads.read(player, function.target(), args).capped(player.level().registryAccess())));
        }
    }

}
