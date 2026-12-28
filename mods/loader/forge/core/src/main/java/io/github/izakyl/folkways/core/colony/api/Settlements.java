package io.github.izakyl.folkways.core.colony.api;

import io.github.izakyl.folkways.core.colony.charter.Charter;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

// Forge's book and commands address settlements by their fixed territory in a level.
public final class Settlements {
    private static final int RADIUS = 64;
    private final ServerLevel level;

    private Settlements(ServerLevel level) {
        this.level = level;
    }

    public static Settlements get(ServerLevel level) {
        return new Settlements(level);
    }

    private String dimension() {
        return level.dimension().location().toString();
    }

    private List<ForgeSites> local() {
        return Colonies.all(level.getServer()).stream()
            .filter(colony -> dimension().equals(colony.kept(ForgeSites.SITES).getString("dimension")))
            .map(ForgeSites::new).toList();
    }

    public void publishStores() {
        local().forEach(colony -> colony.publishStores(level));
    }

    public Optional<ForgeSites> find(UUID id) {
        return Colonies.of(level.getServer(), id).filter(colony ->
            dimension().equals(colony.kept(ForgeSites.SITES).getString("dimension"))).map(ForgeSites::new);
    }

    static boolean inRange(BlockPos center, BlockPos pos) {
        return center.distSqr(pos) <= RADIUS * RADIUS;
    }

    public Optional<ForgeSites> nearest(BlockPos pos) {
        return local().stream().filter(colony -> inRange(colony.center(), pos)).findFirst();
    }

    static boolean available(List<ForgeSites> existing, BlockPos center) {
        return existing.stream().noneMatch(colony -> colony.center().distSqr(center) <= 4 * RADIUS * RADIUS);
    }

    static void settle(Colony colony, String dimension, UUID owner, BlockPos center) {
        CompoundTag data = new CompoundTag();
        data.putString("dimension", dimension);
        data.putUUID("owner", owner);
        data.putLong("center", center.asLong());
        colony.keep(ForgeSites.SITES, data);
        Charters.keep(colony, Charter.founded("", owner));
    }

    public Optional<ForgeSites> found(UUID owner, BlockPos center) {
        if (!available(local(), center)) {
            return Optional.empty();
        }
        Colony colony = Colonies.mint(level.getServer());
        settle(colony, dimension(), owner, center);
        var player = level.getServer().getPlayerList().getPlayer(owner);
        if (player != null) {
            CurrentColony.choose(player, colony);
        }
        return Optional.of(new ForgeSites(colony));
    }
}
