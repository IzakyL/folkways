package io.github.izakyl.folkways.core.build.ship;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Rotation;

/** Room layout and routed nets, with coordinates relative to the assembly origin (not its bounding box). */
public record ShipAssembly(List<Room> rooms, List<Join> joins, List<Net> nets) {

    public ShipAssembly {
        rooms = List.copyOf(rooms);
        joins = List.copyOf(joins);
        nets = List.copyOf(nets);
        var ids = new HashSet<UUID>();
        for (Room room : rooms) {
            if (!ids.add(room.id())) {
                throw new IllegalArgumentException("Duplicate room " + room.id());
            }
        }
    }

    public ShipAssembly(List<Room> rooms, List<Join> joins) {
        this(rooms, joins, List.of());
    }

    /** A pre-routed, potentially multi-terminal connection in assembly coordinates. */
    public record Net(UUID id, String type, List<End> ends, List<RouteCell> cells) {
        public Net {
            if (!RoomPort.TYPES.contains(type)) {
                throw new IllegalArgumentException("Invalid net type " + type);
            }
            ends = List.copyOf(ends);
            cells = List.copyOf(cells);
        }

        CompoundTag save() {
            return Writer.of().uuid("id", id).string("type", type).children("ends", ends, End::save)
                .children("cells", cells, RouteCell::save).tag();
        }

        static Net load(Reader read) {
            return new Net(read.uuid("id").orElseThrow(), read.string("type").orElseThrow(),
                read.requiredChildren("ends").stream().map(End::load).toList(),
                read.requiredChildren("cells").stream().map(RouteCell::load).toList());
        }

        Net rotated(Rotation rotation) {
            return new Net(id, type, ends, cells.stream()
                .map(cell -> new RouteCell(cell.at().rotate(rotation), cell.state().rotate(rotation))).toList());
        }
    }

    public record RouteCell(BlockPos at, BlockState state) {
        public RouteCell {
            at = at.immutable();
        }

        CompoundTag save() {
            return Writer.of().blockPos("at", at).blob("state", NbtUtils.writeBlockState(state)).tag();
        }

        static RouteCell load(Reader read) {
            return new RouteCell(read.blockPos("at").orElseThrow(),
                NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), read.blob("state").orElseThrow()));
        }
    }

    public record Room(UUID id, ResourceLocation pattern, CompoundTag knobs, BlockPos origin, Rotation rotation) {
        public Room {
            knobs = knobs.copy();
            origin = origin.immutable();
        }

        @Override
        public CompoundTag knobs() {
            return knobs.copy();
        }

        public CompoundTag save() {
            return Writer.of().uuid("id", id).id("pattern", pattern).blob("knobs", knobs)
                .blockPos("origin", origin).string("rotation", rotation.name()).tag();
        }

        static Room load(Reader read) {
            return new Room(read.uuid("id").orElseThrow(), read.id("pattern").orElseThrow(),
                read.blob("knobs").orElseThrow(), read.blockPos("origin").orElseThrow(),
                Rotation.valueOf(read.string("rotation").orElseThrow()));
        }
    }

    public record End(UUID room, String port) {
        CompoundTag save() {
            return Writer.of().uuid("room", room).string("port", port).tag();
        }

        static End load(Reader read) {
            return new End(read.uuid("room").orElseThrow(), read.string("port").orElseThrow());
        }
    }

    public record Join(End first, End second) {
        CompoundTag save() {
            return Writer.of().blob("first", first.save()).blob("second", second.save()).tag();
        }

        static Join load(Reader read) {
            return new Join(End.load(read.child("first").orElseThrow()), End.load(read.child("second").orElseThrow()));
        }
    }

    public CompoundTag save() {
        return Writer.of().children("rooms", rooms, Room::save).children("joins", joins, Join::save).children("nets", nets, Net::save).tag();
    }

    public static ShipAssembly load(CompoundTag saved) {
        Reader read = Reader.of(saved);
        return new ShipAssembly(read.requiredChildren("rooms").stream().map(Room::load).toList(),
            read.requiredChildren("joins").stream().map(Join::load).toList(),
            read.requiredChildren("nets").stream().map(Net::load).toList());
    }
}
