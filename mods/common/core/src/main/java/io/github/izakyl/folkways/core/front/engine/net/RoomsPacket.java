package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.NativeFields;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

/**
 * The colony's surveyed rooms about where the view from above looks: each room's floor cells, its door, its grade and
 * what it is for, and the words of its card, kept as components so they reach the player in their own language.
 */
public record RoomsPacket(List<Room> rooms) implements PlayPayload {
    /** At most this many rooms, and this many floor cells among them all. */
    public static final int MAX_ROOMS = 48;
    public static final int MAX_CELLS = 12_000;

    /** {@code tier} is the grade's, 0 for not a room up to 4; {@code cells} are packed block positions. */
    public record Room(BlockPos anchor, int tier, List<String> uses, long[] cells, Optional<BlockPos> door,
            Component title, Component use, Component grade, Component scores, Component advice, int completeness,
            int spaciousness, int comfort, Map<String, Integer> criteria, String useId, String region) {
        private static final PacketCodec<FriendlyByteBuf, List<String>> USES =
            SyncCodecs.capped(PacketFields.stringUtf8(64), 8);
        private static final PacketCodec<FriendlyByteBuf, long[]> CELLS = PacketFields.longArray(MAX_CELLS);
        static final PacketCodec<FriendlyByteBuf, Room> CODEC = PacketCodec.of((buffer, room) -> {
            PacketFields.BLOCK_POS.encode(buffer, room.anchor());
            buffer.writeVarInt(room.tier());
            USES.encode(buffer, room.uses());
            CELLS.encode(buffer, room.cells());
            PacketFields.optional(PacketFields.BLOCK_POS).encode(buffer, room.door());
            NativeFields.TRUSTED_COMPONENT.encode(buffer, room.title());
            NativeFields.TRUSTED_COMPONENT.encode(buffer, room.use());
            NativeFields.TRUSTED_COMPONENT.encode(buffer, room.grade());
            NativeFields.TRUSTED_COMPONENT.encode(buffer, room.scores());
            NativeFields.TRUSTED_COMPONENT.encode(buffer, room.advice());
            buffer.writeByte(room.completeness());
            buffer.writeByte(room.spaciousness());
            buffer.writeByte(room.comfort());
            buffer.writeVarInt(room.criteria().size());
            room.criteria().forEach((key, value) -> {
                buffer.writeUtf(key);
                buffer.writeByte(value);
            });
            buffer.writeUtf(room.useId());
            buffer.writeUtf(room.region());
        }, buffer -> new Room(PacketFields.BLOCK_POS.decode(buffer), buffer.readVarInt(), USES.decode(buffer),
            CELLS.decode(buffer), PacketFields.optional(PacketFields.BLOCK_POS).decode(buffer),
            NativeFields.TRUSTED_COMPONENT.decode(buffer),
            NativeFields.TRUSTED_COMPONENT.decode(buffer),
            NativeFields.TRUSTED_COMPONENT.decode(buffer),
            NativeFields.TRUSTED_COMPONENT.decode(buffer),
            NativeFields.TRUSTED_COMPONENT.decode(buffer),
            buffer.readByte(), buffer.readByte(), buffer.readByte(), readCriteria(buffer), buffer.readUtf(), buffer.readUtf()));

        private static Map<String, Integer> readCriteria(FriendlyByteBuf buffer) {
            Map<String, Integer> criteria = new LinkedHashMap<>();
            int size = buffer.readVarInt();
            if (size < 0 || size > 32) {
                throw new IllegalArgumentException("Invalid number of space criteria");
            }
            for (int i = 0; i < size; i++) {
                criteria.put(buffer.readUtf(), (int) buffer.readByte());
            }
            return criteria;
        }

        private static Component scores(HousingRooms.Cached cached) {
            if (cached.region().equals("enclosed")) {
                return cached.room().scores();
            }
            var text = Component.empty();
            cached.criteria().forEach((criterion, score) -> {
                if (!text.getSiblings().isEmpty()) {
                    text.append(" · ");
                }
                text.append(Component.translatable("folkways.room.card." + criterion)).append(" " + score + "/4");
            });
            return text;
        }

        static Room of(HousingRooms.Cached cached) {
            var room = cached.room();
            return new Room(cached.anchor(), Math.max(0, room.grade().tier), cached.uses().stream().sorted().toList(),
                cached.cells().stream().mapToLong(BlockPos::asLong).sorted().toArray(), Optional.ofNullable(cached.door()),
                room.title(), room.use(), room.grade().title(), scores(cached), room.advice(), room.completeness(),
                room.spaciousness(), room.comfort(), cached.criteria(), cached.useId(), cached.region());
        }
    }

    public static final Type<RoomsPacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "rooms"));
    public static final PacketCodec<FriendlyByteBuf, RoomsPacket> STREAM_CODEC =
        SyncCodecs.capped(Room.CODEC, MAX_ROOMS).map(RoomsPacket::new, RoomsPacket::rooms);

    /** The rooms nearest first, as many as the packet carries. */
    public static RoomsPacket of(List<HousingRooms.Cached> nearest) {
        List<Room> rooms = new ArrayList<>();
        int cells = 0;
        for (HousingRooms.Cached cached : nearest) {
            if (rooms.size() >= MAX_ROOMS) {
                break;
            }
            if (cells + cached.cells().size() > MAX_CELLS) {
                continue;
            }
            cells += cached.cells().size();
            rooms.add(Room.of(cached));
        }
        return new RoomsPacket(List.copyOf(rooms));
    }

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}
