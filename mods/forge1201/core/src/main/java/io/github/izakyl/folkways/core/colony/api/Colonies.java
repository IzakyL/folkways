package io.github.izakyl.folkways.core.colony.api;

import io.github.izakyl.folkways.core.colony.charter.Charter;
import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;

public final class Colonies {

    public interface Source {

        Optional<Colony> of(MinecraftServer server, UUID colony);

        List<Colony> all(MinecraftServer server);

        Colony mint(MinecraftServer server);

        boolean razed(MinecraftServer server, UUID colony);
    }

    private static final Source NONE = new Source() {

        @Override
        public Optional<Colony> of(MinecraftServer server, UUID colony) {
            return Optional.empty();
        }

        @Override
        public List<Colony> all(MinecraftServer server) {
            return List.of();
        }

        @Override
        public Colony mint(MinecraftServer server) {
            throw new IllegalStateException("nothing installed a place for colonies to be kept");
        }

        @Override
        public boolean razed(MinecraftServer server, UUID colony) {
            return false;
        }
    };

    private static Source held = NONE;

    private static final int RADIUS = 64;
    private final ServerLevel level;

    private Colonies(ServerLevel level) {
        this.level = level;
    }

    public static Colonies get(ServerLevel level) {
        return new Colonies(level);
    }

    private String dimension() {
        return level.dimension().location().toString();
    }

    private List<Colony> local() {
        return all(level.getServer()).stream()
            .filter(colony -> dimension().equals(colony.kept(ForgeSites.SITES).getString("dimension")))
            .toList();
    }

    public void publishStores() {
        local().forEach(colony -> colony.publishStores(level));
    }

    public Optional<Colony> find(UUID id) {
        return of(level.getServer(), id).filter(colony ->
            dimension().equals(colony.kept(ForgeSites.SITES).getString("dimension")));
    }

    static boolean inRange(BlockPos center, BlockPos pos) {
        return center.distSqr(pos) <= RADIUS * RADIUS;
    }

    public Optional<Colony> nearest(BlockPos pos) {
        return local().stream().filter(colony -> inRange(colony.center(), pos)).findFirst();
    }

    static boolean available(List<Colony> existing, BlockPos center) {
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

    public Optional<Colony> found(UUID owner, BlockPos center) {
        if (!available(local(), center)) {
            return Optional.empty();
        }
        Colony colony = mint(level.getServer());
        settle(colony, dimension(), owner, center);
        var player = level.getServer().getPlayerList().getPlayer(owner);
        if (player != null) {
            CurrentColony.choose(player, colony);
        }
        return Optional.of(colony);
    }

    public static void install(Source source) {
        held = source;
    }

    public static Optional<Colony> of(MinecraftServer server, UUID colony) {
        return held.of(server, colony);
    }

    public static List<Colony> all(MinecraftServer server) {
        return held.all(server);
    }

    public static Colony mint(MinecraftServer server) {
        return held.mint(server);
    }

    public static boolean razed(MinecraftServer server, UUID colony) {
        return held.razed(server, colony);
    }
}
