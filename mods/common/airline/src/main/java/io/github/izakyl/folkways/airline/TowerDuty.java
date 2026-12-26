package io.github.izakyl.folkways.airline;

import io.github.izakyl.folkways.core.base.GameRuntime;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.facility.api.Post;
import io.github.izakyl.folkways.core.facility.api.Posts;
import io.github.izakyl.folkways.core.facility.api.control.PostKey;
import io.github.izakyl.folkways.core.work.api.BlockSeats;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.resident.api.WorkGesture;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;

final class TowerDuty {
    private TowerDuty() {
    }

    static Optional<Colony> colony(ServerLevel level, BlockPos tower) {
        return Colonies.all(level.getServer()).stream()
            .filter(colony -> colony.claimAt(WorldSpaces.at(level, tower))
                .filter(holding -> holding.owner().equals(AirportColony.TOWER)).isPresent()).findFirst();
    }

    static BlockPos seat(ServerLevel level, BlockPos tower) {
        return tower.relative(level.getBlockState(tower).getValue(AirportTowerBlock.FACING));
    }

    static List<Post> posts(ServerLevel level, Colony colony) {
        return colony.claims(AirportColony.TOWER).stream()
            .flatMap(holding -> holding.what().singleCell().stream())
            .flatMap(at -> WorldSpaces.storage(level, at).stream())
            .flatMap(pos -> post(level, pos, colony.id()).stream())
            .toList();
    }

    private static PostKey key(ServerLevel level, BlockPos tower, UUID colony) {
        return new PostKey(AirportColony.ID, colony, WorldSpaces.at(level, tower).toString());
    }

    private static Optional<Post> post(ServerLevel level, BlockPos tower, UUID owner) {
        if (!Airports.validTower(level, tower)) {
            return Optional.empty();
        }
        BlockPos seat = seat(level, tower);
        if (!level.hasChunkAt(seat)) {
            return Optional.empty();
        }
        var seats = BlockSeats.at(level, seat);
        var station = new TowerSeat(tower, seat, owner, seats);
        if (seats.isEmpty() && !station.standingPost(level)) {
            return Optional.empty();
        }
        var approach = seats.isPresent() ? List.of(seat.north(), seat.east(), seat.south(), seat.west()) : List.of(seat);
        return Stances.of(level, approach).map(stance ->
            new Post(key(level, tower, owner), WorkSite.at(level, seat), stance, ref -> false,
                new Post.Demand(Post.Staffing.STANDING), station));
    }

    static boolean staffed(ServerLevel level, BlockPos tower) {
        return colony(level, tower).flatMap(owner -> post(level, tower, owner.id())
            .flatMap(place -> Posts.of(owner).map(posts -> posts.staffed(level, place)))).orElse(false);
    }

    static TowerCoverage.Tower describe(ServerLevel level, BlockPos tower) {
        return new TowerCoverage.Tower(tower, level.getBlockState(tower).getValue(AirportTowerBlock.FACING),
            colony(level, tower).map(Colony::id).orElse(null), staffed(level, tower));
    }

    static List<TowerCoverage.Tower> group(ServerLevel level, BlockPos tower) {
        var colony = colony(level, tower);
        return colony.map(value -> value.claims(AirportColony.TOWER).stream()
                .flatMap(holding -> holding.what().singleCell().stream())
                .filter(at -> at.sameRealm(WorldSpaces.at(level, tower)))
                .flatMap(at -> WorldSpaces.storage(level, at).stream())
                .filter(pos -> !level.hasChunkAt(pos) || Airports.validTower(level, pos)).sorted(BlockPos::compareTo)
                .map(pos -> Airports.validTower(level, pos) ? describe(level, pos)
                    : AirportRegistry.of(level).description(pos).orElseGet(() ->
                        new TowerCoverage.Tower(pos, Direction.NORTH, value.id(), false)))
                .toList())
            .orElseGet(() -> List.of(describe(level, tower)));
    }

    /**
     * Follows the colony that owns the tower so its registry entry and coverage refresh. The duty itself comes only
     * from the {@link Posts.Source} registered by {@code AirportColony}: Posts offers it while the post resolves and
     * withdraws it once the tower is removed, unloaded or leaves the colony.
     */
    static void reconcile(AirportTower tower, ServerLevel level) {
        BlockPos pos = tower.getBlockPos();
        var colony = colony(level, pos);
        if (!colony.map(Colony::id).equals(Optional.ofNullable(tower.dutyColony))) {
            tower.dutyColony = colony.map(Colony::id).orElse(null);
            AirportRegistry.of(level).changed(pos);
            Airports.request(level, pos);
        }
    }

    static void detach(AirportTower tower) {
        tower.dutyColony = null;
    }

    /** The duty Posts currently offers for the tower's seat, if any. */
    static Optional<UUID> duty(ServerLevel level, BlockPos tower) {
        return colony(level, tower).flatMap(owner -> Posts.of(owner)
            .flatMap(posts -> posts.offered(key(level, tower, owner.id()))));
    }

    private record TowerSeat(BlockPos tower, BlockPos seat, UUID owner,
                             Optional<BlockSeats.Adapter> seats) implements Post.Station {

        // On games without Create the tower pattern marks the controller's footing with a plate.
        private boolean standingPost(ServerLevel level) {
            return !GameRuntime.isLoaded("create") && level.getBlockState(seat).is(Blocks.STONE_PRESSURE_PLATE)
                && Footing.withFeetAt(level, seat);
        }

        private boolean seated(ServerLevel level, Mob body) {
            return seats.filter(adapter -> adapter.seated(level, seat, body)).isPresent();
        }

        @Override
        public Set<WorldPos> reachFrom(ServerLevel level, Post post) {
            return Set.of(WorldSpaces.at(level, seat));
        }

        @Override
        public boolean available(ServerLevel level, Post post) {
            return Airports.validTower(level, tower) && level.hasChunkAt(seat)
                && seats.map(adapter -> adapter.isSeat(level, seat) && !adapter.occupied(level, seat))
                    .orElseGet(() -> standingPost(level));
        }

        @Override
        public boolean take(ServerLevel level, Post post, Mob body) {
            if (!body.isPassenger() && seats.isPresent() && available(level, post)) {
                seats.get().sit(level, seat, body);
            }
            return present(level, post, body);
        }

        @Override
        public boolean present(ServerLevel level, Post post, Mob body) {
            if (!Airports.validTower(level, tower) || !seat.equals(TowerDuty.seat(level, tower))
                    || colony(level, tower).filter(value -> value.id().equals(owner)).isEmpty()) {
                return false;
            }
            if (seats.isPresent()) {
                return seated(level, body);
            }
            return !body.isPassenger() && standingPost(level)
                && WorldSpaces.at(level, seat).equals(WorldSpaces.at(body));
        }

        @Override
        public void leave(Mob body) {
            if (body.level() instanceof ServerLevel level && seated(level, body)) {
                WorkGesture.SIT.release(body);
            }
        }
    }
}
