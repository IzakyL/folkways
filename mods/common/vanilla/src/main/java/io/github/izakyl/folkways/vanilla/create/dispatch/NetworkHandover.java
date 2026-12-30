package io.github.izakyl.folkways.vanilla.create.dispatch;

import io.github.izakyl.folkways.core.card.api.notice.Attempt;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.shell.create.dispatch.PackageNetworks;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Hands a Create package network or a chain net to a colony or gives it back. Call on the server thread.
 * Repeating an operation succeeds without changing anything. A handover never takes another colony's network.
 * The caller chooses the colony. Create still decides who can administer a package network.
 */
public final class NetworkHandover {

    private NetworkHandover() {
    }

    /** Takes on a package network. Its chain nets and postboxes must be given separately. */
    public static Attempt take(Colony colony, UUID network, ServerPlayer administrator) {
        return network(colony, network, administrator, true);
    }

    /** Gives back a package network, leaving its chain nets and postboxes alone. */
    public static Attempt release(Colony colony, UUID network, ServerPlayer administrator) {
        return network(colony, network, administrator, false);
    }

    private static Attempt network(Colony colony, UUID network, ServerPlayer administrator, boolean take) {
        MinecraftServer server = administrator.serverLevel().getServer();
        DispatchPresence ours = dispatch(server, colony);
        var adapter = PackageNetworks.get();
        if (ours == null || !adapter.exists(server, network)) {
            return Attempt.refused(DispatchRefusal.NO_NETWORK);
        }
        if (!adapter.mayAdministrate(server, network, administrator)) {
            return Attempt.refused(DispatchRefusal.NOT_YOURS);
        }
        if (others(server, ours).anyMatch(other -> other.holds(network))) {
            return Attempt.refused(DispatchRefusal.ANOTHER_COLONY);
        }
        if (take) {
            ours.take(network);
        } else {
            ours.release(network);
        }
        return Attempt.went();
    }

    /** Takes on all connected conveyors reachable from the given conveyor or frogport. */
    public static Attempt takeChain(Colony colony, ServerLevel level, BlockPos at) {
        return chain(colony, level, at, true);
    }

    /** Gives back the chain net at a conveyor or frogport. */
    public static Attempt releaseChain(Colony colony, ServerLevel level, BlockPos at) {
        return chain(colony, level, at, false);
    }

    private static Attempt chain(Colony colony, ServerLevel level, BlockPos at, boolean take) {
        MinecraftServer server = level.getServer();
        DispatchPresence ours = dispatch(server, colony);
        if (ours == null) {
            return Attempt.refused(DispatchRefusal.NO_NETWORK);
        }
        var adapter = PackageNetworks.get();
        Set<BlockPos> net = adapter.chainAt(level, at).map(chain -> adapter.chainNet(level, chain)).orElse(Set.of());
        if (net.isEmpty()) {
            return Attempt.refused(DispatchRefusal.OFF_CHAIN);
        }
        if (others(server, ours).anyMatch(other -> other.holdsAny(level, net))) {
            return Attempt.refused(DispatchRefusal.CHAIN_ELSEWHERE);
        }
        ours.handOverChain(level, net, take);
        return Attempt.went();
    }

    private static DispatchPresence dispatch(MinecraftServer server, Colony colony) {
        if (!server.isSameThread()) {
            throw new IllegalStateException("Network handover must run on the server thread");
        }
        return Colonies.of(server, colony.id())
            .flatMap(current -> current.service(DispatchContent.ID, DispatchPresence.class)).orElse(null);
    }

    private static Stream<DispatchPresence> others(MinecraftServer server, DispatchPresence ours) {
        return Colonies.all(server).stream()
            .flatMap(colony -> colony.service(DispatchContent.ID, DispatchPresence.class).stream())
            .filter(dispatch -> dispatch != ours);
    }
}
