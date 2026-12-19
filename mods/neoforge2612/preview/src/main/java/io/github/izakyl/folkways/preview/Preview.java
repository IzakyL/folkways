package io.github.izakyl.folkways.preview;

import net.minecraft.commands.Commands;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@Mod("folkways_preview")
public final class Preview {
    public Preview() {
        NeoForge.EVENT_BUS.addListener(Preview::register);
    }

    private static void register(RegisterCommandsEvent event) {
        var root = Commands.literal("folkways").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));
        StorageCommands.register(root, event.getBuildContext(),
            level -> level.getDataStorage().computeIfAbsent(StockOrders.TYPE),
            (item, count) -> item.createItemStack(count));
        event.getDispatcher().register(root);
    }
}
