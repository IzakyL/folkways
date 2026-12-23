package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Where a facility's cards stand, in its level's storage coordinates, so a client can carry them with a moving
 * structure from the facility's site: what its card's {@link Card.Places} declares, or the top of its body.
 */
public final class CardPlaces {
    /** How far above the body the card it wears stands, as a zone's does above its site. */
    private static final double HEAD_ROOM = 0.6D;

    private CardPlaces() {
    }

    public static Optional<Vec3> info(ServerLevel level, Facility facility) {
        return at(level, facility, Card.Side.BUILD, Card.Face.INFO);
    }

    public static Optional<Vec3> control(ServerLevel level, Facility facility) {
        return at(level, facility, Card.Side.CONTROL, Card.Face.CONTROL);
    }

    /** An entity-only facility travels with its first loaded body, even after its original block unloads. */
    public static WorldPos site(ServerLevel level, Facility facility) {
        if (facility instanceof FacilityDefinition definition && definition.extent().firstBlock().isEmpty()) {
            for (var part : definition.extent().elements()) {
                if (part instanceof FacilityExtent.Entity body) {
                    var entity = level.getEntity(body.id());
                    if (entity != null) {
                        return WorldSpaces.at(entity);
                    }
                }
            }
        }
        return facility.site();
    }

    /** Where a declared face stands, in storage coordinates. */
    public static Optional<Vec3> at(ServerLevel level, Facility facility, Card.Side side, Card.Face face) {
        return at(level, site(level, facility), facility.extent(level), facility.card().places(), side, face);
    }

    /** The same placement from a client-side facility snapshot. */
    public static Optional<Vec3> at(Level level, WorldPos site, FacilityExtent extent, Card.Places places,
            Card.Side side, Card.Face face) {
        return place(level, site, extent, places.at(side, face));
    }

    private static Optional<Vec3> place(Level level, WorldPos site, FacilityExtent extent, Optional<Vec3> declared) {
        if (!site.in(level)) {
            return Optional.empty();
        }
        Vec3 corner = Vec3.atLowerCornerOf(site.block(level));
        if (declared.isPresent()) {
            return Optional.of(corner.add(declared.get()));
        }
        // The body's bounds in the site's own space, which is the space the site's storage is laid out in.
        return Optional.of(extent.bounds(site.realm())
            .filter(box -> site.at(box.min()).in(level))
            .map(box -> {
                BlockPos min = site.at(box.min()).block(level);
                BlockPos max = min.offset(box.max().subtract(box.min()));
                return new Vec3((min.getX() + max.getX() + 1) / 2.0D, max.getY() + 1 + HEAD_ROOM,
                    (min.getZ() + max.getZ() + 1) / 2.0D);
            })
            .orElseGet(() -> corner.add(0.5D, 1.0D + HEAD_ROOM, 0.5D)));
    }
}
