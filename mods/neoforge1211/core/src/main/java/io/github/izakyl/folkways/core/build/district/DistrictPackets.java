package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.build.district.client.ClientDistricts;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * What the view from above asks of the colony's districts, and what it is told back: the kinds there are, a paint
 * (or its preview), an action on a district, and the districts near the player. Each question carries a number its
 * answer repeats, so the client can drop answers it has stopped waiting for.
 */
public final class DistrictPackets {

    /** The longest body either way: a stroke of many cells, or the plans of the districts near the player. */
    static final int MOST_CHARACTERS = 4 * 1024 * 1024;

    private DistrictPackets() {
    }

    public static void send(Ask ask) {
        PacketDistributor.sendToServer(ask);
    }

    static void send(ServerPlayer player, Answer answer) {
        PacketDistributor.sendToPlayer(player, answer);
    }

    public record Ask(UUID colony, int request, String op, String body) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(FolkwaysCoreMod.MOD_ID, "district_ask"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Ask> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Ask::colony,
            ByteBufCodecs.VAR_INT, Ask::request,
            ByteBufCodecs.stringUtf8(64), Ask::op,
            ByteBufCodecs.stringUtf8(MOST_CHARACTERS), Ask::body,
            Ask::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Answer(int request, String op, String body) implements CustomPacketPayload {
        public static final Type<Answer> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(FolkwaysCoreMod.MOD_ID, "district_answer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Answer> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Answer::request,
            ByteBufCodecs.stringUtf8(64), Answer::op,
            ByteBufCodecs.stringUtf8(MOST_CHARACTERS), Answer::body,
            Answer::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(FolkwaysCoreMod.NETWORK_VERSION)
            .playToServer(Ask.TYPE, Ask.STREAM_CODEC, (packet, context) -> {
                if (context.player() instanceof ServerPlayer player) {
                    context.enqueueWork(() -> DistrictDesk.asked(player, packet));
                }
            })
            .playToClient(Answer.TYPE, Answer.STREAM_CODEC, (packet, context) -> {
                if (FMLEnvironment.dist == Dist.CLIENT) {
                    context.enqueueWork(() -> ClientDistricts.answered(packet));
                }
            });
    }
}
