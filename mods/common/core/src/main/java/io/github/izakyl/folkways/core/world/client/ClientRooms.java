package io.github.izakyl.folkways.core.world.client;

import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.front.api.ui.Dock;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.client.ColonyHighlightState;
import io.github.izakyl.folkways.core.front.client.Lens;
import io.github.izakyl.folkways.core.front.client.Overhead;
import io.github.izakyl.folkways.core.front.engine.net.RequestRoomsPacket;
import io.github.izakyl.folkways.core.front.engine.net.RoomsPacket;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The client's copy of the colony's rooms about where the view from above looks, kept while the Rooms lens is shown:
 * asked again every second, and each room laid out as the cells of its floor and the top of the column over each,
 * where its fill is drawn so a roof does not hide it.
 */
public final class ClientRooms {
    static final ResourceLocation ID = PlatformIds.of("folkways_core", "rooms");
    private static final int REFRESH_TICKS = 20;
    /** A roof higher over the floor than this is not where the room is drawn; its floor is, through what is above. */
    static final int ROOF_REACH = 14;

    /**
     * A room as drawn: its cells, for each cell the height its fill lies at, and the height its label stands over,
     * which for an open space sunk below the ground about it (a mine's pit) is that ground, so the rim does not hide it.
     */
    record Shown(RoomsPacket.Room room, Set<Long> cells, Map<Long, Double> tops, double floor, double label) {
        Vec3 labelPoint() {
            if (tops.isEmpty()) {
                return Vec3.atCenterOf(room.anchor()).add(0, 1, 0);
            }
            double x = 0;
            double z = 0;
            for (long cell : tops.keySet()) {
                BlockPos at = BlockPos.of(cell);
                x += at.getX() + 0.5;
                z += at.getZ() + 0.5;
            }
            return new Vec3(x / tops.size(), Math.max(floor, label) + 0.6, z / tops.size());
        }

        boolean holds(BlockPos at) {
            if (!room.region().equals("enclosed")) {
                return tops.containsKey(at.asLong()) || tops.containsKey(at.above().asLong());
            }
            Double top = tops.get(BlockPos.asLong(at.getX(), (int) floor, at.getZ()));
            return top != null && at.getY() >= floor - 1 && at.getY() <= floor + ROOF_REACH;
        }
    }

    private static List<Shown> shown = List.of();
    private static int refreshIn;
    private static long told;

    private ClientRooms() {
    }

    static void install() {
        OverheadTools.registerLens(new OverheadTools.Lens(ID, "folkways.overhead.lens.rooms",
            "folkways.overhead.lens.rooms.tip", OverheadTools.Lens.ROOMS));
        // A click from above on a room or open space, or the roof over it, opens its card, even where the
        // colony holds a zone or facility; the General lens opens that one's card.
        Dock.claim(hit -> ClientRooms.showing() ? RoomCard.at(hit.getBlockPos()) : Optional.empty());
    }

    static boolean showing() {
        return Overhead.activeScreen() && Lens.shows(ID);
    }

    static List<Shown> shown() {
        return showing() ? shown : List.of();
    }

    /** Changes whenever the rooms are told again. */
    static long told() {
        return told;
    }

    static Optional<Shown> room(BlockPos anchor) {
        return shown.stream().filter(room -> room.room().anchor().equals(anchor)).findFirst();
    }

    /** The room under that spot: the one whose floor, or the roof over it, the spot is. */
    static Optional<Shown> at(BlockPos spot) {
        return shown().stream().filter(room -> room.holds(spot)).findFirst();
    }

    public static void heard(RoomsPacket packet) {
        Level level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        shown = packet.rooms().stream().map(room -> lay(level, room)).toList();
        told++;
    }

    private static Shown lay(Level level, RoomsPacket.Room room) {
        Set<Long> cells = new HashSet<>();
        Map<Long, Double> tops = new HashMap<>();
        int floor = room.anchor().getY();
        for (long packed : room.cells()) {
            BlockPos at = BlockPos.of(packed);
            floor = at.getY();
            cells.add(packed);
            tops.put(packed, !room.region().equals("enclosed") ? (double) at.getY() : top(level, at));
        }
        double label = tops.values().stream().mapToDouble(Double::doubleValue).max().orElse(floor);
        if (!room.region().equals("enclosed")) {
            for (long packed : cells) {
                BlockPos at = BlockPos.of(packed);
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    BlockPos beside = at.relative(side);
                    if (!cells.contains(beside.asLong())) {
                        label = Math.max(label, top(level, beside));
                    }
                }
            }
        }
        return new Shown(room, Set.copyOf(cells), Map.copyOf(tops), floor, label);
    }

    /** The top of what stands over a cell, if it is the roof over the room; else the floor itself. */
    static double top(Level level, BlockPos at) {
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ());
        return top > at.getY() && top - at.getY() <= ROOF_REACH ? top : at.getY();
    }

    static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.getConnection() == null) {
            reset();
            return;
        }
        if (!showing()) {
            refreshIn = 0;
            return;
        }
        UUID colony = ColonyHighlightState.shownColonyId(minecraft.player);
        Optional<Vec3> looked = Overhead.looksAt(minecraft);
        if (colony == null || looked.isEmpty() || --refreshIn > 0) {
            return;
        }
        refreshIn = REFRESH_TICKS;
        double distance = minecraft.gameRenderer.getMainCamera().getPosition().distanceTo(looked.get());
        int reach = (int) Math.ceil(Overhead.span(minecraft, distance)
            * Math.max(1.0D, minecraft.getWindow().getScreenWidth()
                / (double) Math.max(1, minecraft.getWindow().getScreenHeight())));
        Packets.sendToServer(new RequestRoomsPacket(colony, BlockPos.containing(looked.get()), reach));
    }

    static void reset() {
        shown = List.of();
        refreshIn = 0;
        told++;
    }
}
