package io.github.izakyl.folkways.camps;

import com.mojang.brigadier.context.CommandContext;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

final class CampCommands {
    private CampCommands() {
    }

    static void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("folkways")
            .then(Commands.literal("camps").requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("list").executes(context -> list(context.getSource())))
                .then(Commands.literal("spawn").then(Commands.argument("colony", UuidArgument.uuid())
                    .executes(CampCommands::spawn)))
                .then(Commands.literal("grow").then(Commands.argument("camp", UuidArgument.uuid())
                    .executes(context -> manage(context, "grow"))))
                .then(Commands.literal("clear").then(Commands.argument("camp", UuidArgument.uuid())
                    .executes(context -> manage(context, "clear"))))
                .then(Commands.literal("status").then(Commands.argument("camp", UuidArgument.uuid())
                    .executes(context -> manage(context, "status"))))));
    }

    private static int list(CommandSourceStack source) {
        CampsData data = CampsData.of(source.getServer());
        source.sendSuccess(() -> Component.translatable("folkways.camps.list", data.camps.size()), false);
        data.camps.values().forEach(camp -> status(source, camp));
        return data.camps.size();
    }

    private static int spawn(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        UUID id = UuidArgument.getUuid(context, "colony");
        var colony = Colonies.of(source.getServer(), id).filter(found -> !Colonies.razed(source.getServer(), id));
        if (colony.isEmpty()) {
            source.sendFailure(Component.translatable("folkways.camps.unknown_colony", id));
            return 0;
        }
        var camp = CampDirector.of(source.getServer()).spawn(colony.get(), source.getLevel(), true);
        if (camp.isEmpty()) {
            source.sendFailure(Component.translatable("folkways.camps.spawn_failed"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("folkways.camps.spawned", camp.get().id), true);
        status(source, camp.get());
        return 1;
    }

    private static int manage(CommandContext<CommandSourceStack> context, String action) {
        CommandSourceStack source = context.getSource();
        UUID id = UuidArgument.getUuid(context, "camp");
        CampsData.Camp camp = CampsData.of(source.getServer()).camps.get(id);
        if (camp == null) {
            source.sendFailure(Component.translatable("folkways.camps.unknown_camp", id));
            return 0;
        }
        CampDirector director = CampDirector.of(source.getServer());
        if (action.equals("status")) {
            status(source, camp);
            return 1;
        }
        boolean changed = action.equals("grow") ? director.grow(camp) : director.clear(camp);
        if (!changed) {
            source.sendFailure(Component.translatable("folkways.camps.unchanged", id));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("folkways.camps." + action, id), true);
        status(source, camp);
        return 1;
    }

    private static void status(CommandSourceStack source, CampsData.Camp camp) {
        source.sendSuccess(() -> Component.translatable("folkways.camps.status", camp.id,
            Component.translatableWithFallback("folkways.camps.style." + camp.definition.getNamespace() + "."
                + camp.definition.getPath(), camp.definition.toString()),
            camp.colony, camp.dimension.location().toString(), camp.core.toShortString(), camp.stage,
            Component.translatable("folkways.camps.state." + camp.status.name().toLowerCase(Locale.ROOT)),
            camp.growth, camp.modules.size(), camp.pending.size(), camp.spawners.size(), camp.chests.size(),
            camp.created, camp.cleared), false);
    }
}
