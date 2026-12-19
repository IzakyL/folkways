package io.github.izakyl.folkways.core.colony.charter;

import io.github.izakyl.folkways.core.base.GameRuntime;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

// Bind the public API only when FTB Teams is installed. Some targets have no FTB Teams artifact.
public final class FtbTeams implements Teams.Source {

    public static final String MOD_ID = "ftbteams";

    private final Method api;
    private final Method managerLoaded;
    private final Method manager;
    private final Method teamForPlayer;
    private final Method teamById;
    private final Method valid;
    private final Method party;
    private final Method members;
    private final Method rank;
    private final Method memberOrBetter;
    private final Method id;
    private final Method name;
    private final Method owner;

    public FtbTeams() {
        try {
            Class<?> teams = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI");
            api = teams.getMethod("api");
            managerLoaded = api.getReturnType().getMethod("isManagerLoaded");
            manager = api.getReturnType().getMethod("getManager");
            teamForPlayer = manager.getReturnType().getMethod("getTeamForPlayer", ServerPlayer.class);
            teamById = manager.getReturnType().getMethod("getTeamByID", UUID.class);

            Class<?> team = Class.forName("dev.ftb.mods.ftbteams.api.Team");
            valid = team.getMethod("isValid");
            party = team.getMethod("isPartyTeam");
            members = team.getMethod("getMembers");
            rank = team.getMethod("getRankForPlayer", UUID.class);
            memberOrBetter = rank.getReturnType().getMethod("isMemberOrBetter");
            id = team.getMethod("getId");
            name = team.getMethod("getName");
            owner = team.getMethod("getOwner");

            // A change of membership or ownership can change who keeps a colony.
            Class<?> events = Class.forName("dev.ftb.mods.ftbteams.api.event.TeamEvent");
            Consumer<Object> refresh = event -> settle();
            for (String change : List.of("PLAYER_JOINED_PARTY", "PLAYER_LEFT_PARTY", "OWNERSHIP_TRANSFERRED", "DELETED")) {
                var event = events.getField(change);
                event.getType().getMethod("register", Object.class).invoke(event.get(null), refresh);
            }
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Incompatible FTB Teams API", failure);
        }
    }

    private static void settle() {
        MinecraftServer server = GameRuntime.currentServer();
        if (server != null) {
            server.execute(() -> CurrentColony.refreshAll(server));
        }
    }

    @Override
    public Optional<Teams.Heard> partyOf(ServerPlayer player) {
        return lookup(teamForPlayer, player)
            .filter(team -> (boolean) call(party, team))
            .map(this::heard);
    }

    @Override
    public Optional<Teams.Heard> team(MinecraftServer server, UUID id) {
        return lookup(teamById, id)
            .filter(team -> (boolean) call(valid, team))
            .filter(team -> (boolean) call(party, team))
            .map(this::heard);
    }

    private Optional<?> lookup(Method query, Object key) {
        Object current = call(api, null);
        if (!(boolean) call(managerLoaded, current)) {
            return Optional.empty();
        }
        return (Optional<?>) call(query, call(manager, current), key);
    }

    private Teams.Heard heard(Object team) {
        Set<?> players = (Set<?>) call(members, team);
        List<UUID> keepers = players.stream()
            .map(UUID.class::cast)
            .filter(player -> (boolean) call(memberOrBetter, call(rank, team, player)))
            .sorted()
            .toList();
        return new Teams.Heard((UUID) call(id, team), (Component) call(name, team), (UUID) call(owner, team), keepers);
    }

    private static Object call(Method method, Object receiver, Object... arguments) {
        try {
            return method.invoke(receiver, arguments);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot call " + method, failure);
        }
    }
}
