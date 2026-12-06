package io.github.izakyl.folkways.core.build.ship;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Rotation;

/** Editor intent, with coordinates relative to the assembly origin (not its bounding box). */
public record ShipAssembly(List<Room> rooms, List<Join> joins) {

    public ShipAssembly {
        rooms = List.copyOf(rooms);
        joins = List.copyOf(joins);
        var ids = new HashSet<UUID>();
        for (Room room : rooms) {
            if (!ids.add(room.id())) {
                throw new IllegalArgumentException("Duplicate room " + room.id());
            }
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
        return Writer.of().children("rooms", rooms, Room::save).children("joins", joins, Join::save).tag();
    }

    public static ShipAssembly load(CompoundTag saved) {
        Reader read = Reader.of(saved);
        return new ShipAssembly(read.requiredChildren("rooms").stream().map(Room::load).toList(),
            read.requiredChildren("joins").stream().map(Join::load).toList());
    }
}
