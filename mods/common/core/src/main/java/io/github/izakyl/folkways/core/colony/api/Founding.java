package io.github.izakyl.folkways.core.colony.api;

import io.github.izakyl.folkways.core.colony.charter.CharterRefusal;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import io.github.izakyl.folkways.core.front.engine.Enrollments;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Starts a colony from code instead of from the book, for an add-on that sets up its own opening. When, where, for
 * whom and with what is the add-on's business, as is remembering {@link Colony#id()} so that it does so only once.
 * Call on the server thread, from {@code ServerStartedEvent} on.
 */
public final class Founding {

    private Founding() {
    }

    /**
     * Founds a colony. Without a founder nobody keeps it, and it works on by itself until {@link #admit} lets the
     * first player in.
     *
     * @param name trimmed; blank leaves the colony unnamed until a member names it
     * @throws IllegalArgumentException if the name is longer than a member could give it
     */
    public static Colony found(MinecraftServer server, String name, Optional<UUID> founder) {
        Colony colony = Charters.found(server, name, founder);
        CurrentColony.refresh(server, founder.stream().toList());
        return colony;
    }

    /**
     * Makes the player, online or not, a member without an invitation; the first member of a colony without a founder
     * founds it. As when accepting an invitation, a player who keeps other colonies goes on keeping them and acting for
     * the one they chose; a player with none acts for this one at once.
     *
     * @return whether the player is a member now, so true with nothing changed if they already were; false if the
     *     colony has ended or was handed to a team, whose own list says who is in it
     */
    public static boolean admit(MinecraftServer server, Colony colony, UUID player) {
        return standing(server, colony)
            && Charters.admit(server, colony, player).filter(why -> why != CharterRefusal.ALREADY_MEMBER).isEmpty();
    }

    /**
     * Chooses which of the player's colonies they act for and tells their client, without opening the book.
     * Does not admit them. Returns false and leaves their choice alone if the colony has ended or they do not
     * keep it.
     */
    public static boolean switchTo(ServerPlayer player, UUID colony) {
        return CurrentColony.choose(player, colony);
    }

    /**
     * Takes in a resident of any kind that can join a colony, held the way its kind registered with
     * {@code Registering.admission}. Joining by hand asks more of some kinds, such as who owns a golem; this does not.
     *
     * @return empty, with nothing changed, if the entity is not such a resident, is not alive and loaded in its level
     *     (add it to the level first, in a loaded chunk), or belongs to a colony already, and if this colony has ended
     */
    public static Optional<Claim> enroll(Colony colony, Entity resident) {
        // Only an entity its level can find is bound along with the claim; for others hold() may keep a bare claim.
        if (!(resident.level() instanceof ServerLevel level) || !resident.isAlive()
                || level.getEntity(resident.getUUID()) != resident || !standing(level.getServer(), colony)) {
            return Optional.empty();
        }
        Optional<Body> body = Bodies.of(resident).filter(found -> found.colonyId().isEmpty());
        return body.flatMap(found -> Enrollments.admission(found.kind().id()))
            .flatMap(admitting -> colony.hold(admitting.owner(), Claimed.Entity.of(resident)));
    }

    private static boolean standing(MinecraftServer server, Colony colony) {
        return Colonies.of(server, colony.id()).isPresent();
    }
}
