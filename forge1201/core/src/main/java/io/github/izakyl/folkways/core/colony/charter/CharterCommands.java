package io.github.izakyl.folkways.core.colony.charter;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;

public final class CharterCommands {
    private enum Action {
        INVITE, WITHDRAW, DISMISS, HANDOVER, RENAME, LEAVE, ENTRUST, RELEASE
    }

    private CharterCommands() {
    }

    public static void register(RegisterCommandsEvent event) {
        var root = Commands.literal("charter").executes(CharterCommands::list);
        root.then(Commands.literal("switch").then(Commands.argument("colony", UuidArgument.uuid())
            .executes(CharterCommands::choose)));
        for (Action action : Action.values()) {
            var branch = Commands.literal(action.name().toLowerCase(Locale.ROOT));
            switch (action) {
                case LEAVE, ENTRUST, RELEASE -> branch.executes(ctx -> change(ctx, action, ""));
                case RENAME -> branch.then(Commands.argument("name", StringArgumentType.greedyString())
                    .executes(ctx -> change(ctx, action, StringArgumentType.getString(ctx, "name"))));
                default -> branch.then(Commands.argument("player", StringArgumentType.word())
                    .executes(ctx -> change(ctx, action, StringArgumentType.getString(ctx, "player"))));
            }
            root.then(branch);
        }
        event.getDispatcher().register(Commands.literal("folkways").then(root));
    }

    private static int list(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        MinecraftServer server = context.getSource().getServer();
        var joined = Charters.joined(server, player.getUUID());
        for (Colony colony : joined) {
            Charter charter = Charters.of(server, colony);
            player.sendSystemMessage(Component.literal(CurrentColony.id(player).filter(colony.id()::equals)
                .isPresent() ? "* " : "  ").append(Charters.title(server, charter)).append(" " + colony.id()));
            for (UUID member : charter.members()) {
                player.sendSystemMessage(Component.literal((charter.founder(member) ? "  * " : "    ")
                    + Charters.nameOf(server, member)));
            }
        }
        return joined.size();
    }

    private static int choose(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        MinecraftServer server = context.getSource().getServer();
        UUID id = UuidArgument.getUuid(context, "colony");
        Optional<Colony> chosen = Colonies.of(server, id)
            .filter(colony -> Charters.member(server, colony, player.getUUID()));
        if (chosen.isEmpty()) {
            return refuse(player, CharterRefusal.NOT_MEMBER);
        }
        CurrentColony.choose(player, chosen.get());
        return list(context);
    }

    private static int change(CommandContext<CommandSourceStack> context, Action action, String value)
            throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        MinecraftServer server = context.getSource().getServer();
        UUID by = player.getUUID();
        Colony colony = CurrentColony.of(player).orElse(null);
        if (colony == null) {
            return refuse(player, CharterRefusal.NOT_MEMBER);
        }
        Optional<CharterRefusal> refused = switch (action) {
            case RENAME -> Charters.rename(server, colony, by, value);
            case INVITE -> Charters.invite(server, colony, by, value);
            case LEAVE -> Charters.leave(server, colony, by);
            case ENTRUST -> Charters.entrust(server, colony, player);
            case RELEASE -> Charters.release(server, colony, by);
            case HANDOVER, DISMISS, WITHDRAW -> {
                var target = Charters.profileNamed(server, value);
                if (target.isEmpty()) {
                    yield Optional.of(CharterRefusal.NO_SUCH_PLAYER);
                }
                UUID whom = target.get().getId();
                yield switch (action) {
                    case HANDOVER -> Charters.handOver(server, colony, by, whom);
                    case DISMISS -> Charters.dismiss(server, colony, by, whom);
                    default -> Charters.withdraw(server, colony, by, whom);
                };
            }
        };
        if (refused.isPresent()) {
            return refuse(player, refused.get());
        }
        if (action == Action.INVITE) {
            player.sendSystemMessage(Component.translatable("folkways.charter.invitation.sent", value));
        } else {
            list(context);
        }
        return 1;
    }

    private static int refuse(ServerPlayer player, CharterRefusal refusal) {
        player.sendSystemMessage(Component.translatable(refusal.translationKey()));
        return 0;
    }
}
