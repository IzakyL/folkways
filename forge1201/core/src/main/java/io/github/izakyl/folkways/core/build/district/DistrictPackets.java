package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.build.district.DistrictMessages.Part;
import io.github.izakyl.folkways.core.build.district.DistrictMessages.Pending;
import io.github.izakyl.folkways.core.build.district.client.ClientDistricts;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.simple.SimpleChannel;

/** Forge 1.20.1 has a 32 KiB serverbound payload limit. Split large district JSON in both directions. */
public final class DistrictPackets {
    private static final Map<Connection, Pending> REQUESTS = new WeakHashMap<>();
    private static final Map<Connection, Pending> ANSWERS = new WeakHashMap<>();

    private DistrictPackets() {
    }

    public record Ask(UUID colony, int request, String op, String body) {
    }

    public record Answer(int request, String op, String body) {
    }

    public static void register(SimpleChannel channel) {
        channel.messageBuilder(RequestPart.class, 0, NetworkDirection.PLAY_TO_SERVER)
            .encoder((packet, buffer) -> {
                buffer.writeUUID(packet.colony());
                packet.part().encode(buffer);
            })
            .decoder(buffer -> new RequestPart(buffer.readUUID(), Part.decode(buffer)))
            .consumerMainThread((packet, supplier) -> {
                var context = supplier.get();
                ServerPlayer player = context.getSender();
                if (player != null) {
                    Part part = packet.part();
                    DistrictMessages.accept(REQUESTS, context.getNetworkManager(), packet.colony(), part, body ->
                        DistrictDesk.asked(player, new Ask(packet.colony(), part.request(), part.op(), body)));
                }
            }).add();
        channel.messageBuilder(Part.class, 1, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(Part::encode)
            .decoder(Part::decode)
            .consumerMainThread((part, supplier) ->
                DistrictMessages.accept(ANSWERS, supplier.get().getNetworkManager(), null, part, body ->
                    ClientDistricts.answered(new Answer(part.request(), part.op(), body))))
            .add();
    }

    public static void send(Ask ask, Consumer<Object> sender) {
        DistrictMessages.split(ask.request(), ask.op(), ask.body(), part -> sender.accept(new RequestPart(ask.colony(), part)));
    }

    public static void send(Answer answer, Consumer<Object> sender) {
        DistrictMessages.split(answer.request(), answer.op(), answer.body(), sender::accept);
    }

    private record RequestPart(UUID colony, Part part) {
    }
}
