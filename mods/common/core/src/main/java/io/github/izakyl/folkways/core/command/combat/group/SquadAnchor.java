package io.github.izakyl.folkways.core.command.combat.group;

import io.github.izakyl.folkways.core.combat.api.GroupRoute;
import io.github.izakyl.folkways.core.command.combat.command.ResidentCommands;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/** An entity a squad keeps around, and the places beside it. The entity is looked up anew each time it is asked for. */
record SquadAnchor(UUID target, Optional<UUID> commander) {
    // Members leave the anchor itself this much room.
    private static final int CLEARANCE = 2;
    private static final int DROP = 16;
    private static final int SHORE = 4;

    /** The anchor while a squad can keep to it: alive, loaded and, for a player, online and taking part. */
    Optional<Entity> entity(MinecraftServer server) {
        ServerPlayer player = server.getPlayerList().getPlayer(target);
        if (player != null) {
            return Optional.<Entity>of(player).filter(found -> usable(found) && !found.isSpectator());
        }
        for (var level : server.getAllLevels()) {
            Entity found = level.getEntity(target);
            if (found != null && !(found instanceof ServerPlayer)) {
                return Optional.of(found).filter(SquadAnchor::usable);
            }
        }
        return Optional.empty();
    }

    private static boolean usable(Entity entity) {
        return entity.isAlive() && !entity.isRemoved();
    }

    /** Dry ground under an entity, or the nearest shore of the water it is in. Empty high in the air or far out. */
    static Optional<WorldPos> ground(Body body, Entity entity) {
        WorldPos at = WorldSpaces.at(entity);
        for (int down = -1; down <= DROP; down++) {
            WorldPos below = at.at(at.cell().below(down));
            if (GroupRoute.safe(body, below)) {
                return Optional.of(below);
            }
        }
        List<WorldPos> shore = new ArrayList<>();
        for (int x = -SHORE; x <= SHORE; x++) {
            for (int z = -SHORE; z <= SHORE; z++) {
                for (int y = -2; y <= 2; y++) {
                    shore.add(at.at(at.cell().offset(x, y, z)));
                }
            }
        }
        return shore.stream().filter(cell -> GroupRoute.safe(body, cell))
            .min(Comparator.comparingDouble(cell -> cell.cell().distSqr(at.cell())));
    }

    /** The places around the ground for a squad of this size, clear of the anchor itself. */
    static Set<WorldPos> around(Body body, WorldPos ground, int members, double spacing) {
        int radius = Math.max(3, (int) Math.ceil(spacing * Math.sqrt(members) / 2) + CLEARANCE);
        Set<WorldPos> cells = GroupRoute.connected(body, ground, radius);
        cells.removeIf(cell -> cell.cell().distSqr(ground.cell()) < CLEARANCE * CLEARANCE);
        return cells;
    }

    /** The nearest free place to the resident at the squad's spacing, or closer together where there is no room. */
    static Optional<WorldPos> slot(ResidentCommands commands, Body body, Set<WorldPos> cells, Collection<WorldPos> taken,
            double spacing) {
        var from = WorldSpaces.at(body.mob()).cell();
        List<WorldPos> near = cells.stream()
            .sorted(Comparator.comparingDouble(cell -> cell.cell().distSqr(from))).toList();
        for (double apart : new double[] {spacing, 1}) {
            for (WorldPos cell : near) {
                if (taken.stream().allMatch(other -> other.cell().distSqr(cell.cell()) >= apart * apart)
                    && reachable(commands, body, cell)) {
                    return Optional.of(cell);
                }
            }
        }
        return Optional.empty();
    }

    private static boolean reachable(ResidentCommands commands, Body body, WorldPos cell) {
        if (!GroupRoute.safe(body, cell)) {
            return false;
        }
        try {
            commands.validate(body, cell);
            return true;
        } catch (IllegalArgumentException tooFar) {
            return false;
        }
    }
}
