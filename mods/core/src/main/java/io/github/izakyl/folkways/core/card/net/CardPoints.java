package io.github.izakyl.folkways.core.card.net;

import io.github.izakyl.folkways.core.facility.api.Operating;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.Vec3;

/** A complete sample of one watched facility's world points. An empty sample retires its tracks. */
public record CardPoints(UUID colony, UUID facility, long tick, Map<String, Vec3> points)
    implements CustomPacketPayload {
    public static final Type<CardPoints> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath("folkways_core", "card_points"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CardPoints> STREAM_CODEC =
        StreamCodec.ofMember(CardPoints::encode, CardPoints::decode);

    static Map<String, Vec3> sample(MinecraftServer server, Operating operating) {
        Map<String, Vec3> points = new LinkedHashMap<>();
        operating.loaded(server).ifPresent(level -> operating.readings(level).forEach((name, reading) -> {
            if (reading.isWorldPoint() && points.size() < CardStatus.MAX) {
                reading.read(level).flatMap(CardPoints::point).ifPresent(point -> points.put(name, point));
            }
        }));
        return points;
    }

    static Optional<Vec3> point(Value value) {
        if (value instanceof Value.Vector(List<Double> xyz) && xyz.size() == 3) {
            return Optional.of(new Vec3(xyz.get(0), xyz.get(1), xyz.get(2)));
        }
        return Optional.empty();
    }

    @Override
    public Type<CardPoints> type() {
        return TYPE;
    }

    private void encode(RegistryFriendlyByteBuf b) {
        b.writeUUID(colony);
        b.writeUUID(facility);
        b.writeVarLong(tick);
        b.writeVarInt(points.size());
        points.forEach((name, point) -> {
            b.writeUtf(name);
            b.writeVec3(point);
        });
    }

    private static CardPoints decode(RegistryFriendlyByteBuf b) {
        UUID colony = b.readUUID();
        UUID facility = b.readUUID();
        long tick = b.readVarLong();
        Map<String, Vec3> points = new LinkedHashMap<>();
        for (int n = CardStatus.count(b); n > 0; n--) {
            points.put(b.readUtf(), b.readVec3());
        }
        return new CardPoints(colony, facility, tick, points);
    }
}
