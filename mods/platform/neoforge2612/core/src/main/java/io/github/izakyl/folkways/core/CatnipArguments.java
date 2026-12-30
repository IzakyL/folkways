package io.github.izakyl.folkways.core;

import com.mojang.brigadier.arguments.ArgumentType;
import java.util.function.Supplier;
import net.createmod.catnip.impl.command.argument.ConfigIdArgument;
import net.createmod.catnip.impl.command.argument.ConfigPathArgument;
import net.createmod.catnip.impl.command.argument.ModIdArgument;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.minecraft.commands.synchronization.SingletonArgumentInfo;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

// Catnip 1.0.52 exposes config commands without registering their argument
// serializers. Sending the command tree to a joining player then fails.
@EventBusSubscriber(modid = FolkwaysCoreMod.CORE_ID)
final class CatnipArguments {
    private CatnipArguments() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void register(RegisterEvent event) {
        if (!event.getRegistryKey().equals(Registries.COMMAND_ARGUMENT_TYPE)) return;
        register(event, "config_path", ConfigPathArgument.class, ConfigPathArgument::new);
        register(event, "config_id", ConfigIdArgument.class, ConfigIdArgument::new);
        register(event, "mod_id", ModIdArgument.class, ModIdArgument::new);
    }

    private static <T extends ArgumentType<?>> void register(RegisterEvent event, String name,
            Class<T> type, Supplier<T> factory) {
        if (ArgumentTypeInfos.isClassRecognized(type)) return;
        event.register(Registries.COMMAND_ARGUMENT_TYPE,
            Identifier.fromNamespaceAndPath(FolkwaysCoreMod.CORE_ID, "catnip/" + name),
            () -> ArgumentTypeInfos.registerByClass(type, SingletonArgumentInfo.contextFree(factory)));
    }
}
