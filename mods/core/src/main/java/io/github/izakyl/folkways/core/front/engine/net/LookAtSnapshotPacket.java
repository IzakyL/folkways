package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record LookAtSnapshotPacket(List<LookLines> residents, Optional<BlockPos> cell, List<Line> building, List<Sample> field, int fieldIndex, int step) implements CustomPacketPayload {
    public record Sample(BlockPos at, float value) {
        static final StreamCodec<RegistryFriendlyByteBuf, Sample> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, Sample::at, ByteBufCodecs.FLOAT, Sample::value, Sample::new);
    }

    /** A field's samples at most: a square of 25 by 25, its step growing with the ground it covers. */
    public static final int MAX_SAMPLES = 625;

    public static final Type<LookAtSnapshotPacket> TYPE = new Type<>(
        ResourceLocation.fromNamespaceAndPath(FolkwaysCoreMod.MOD_ID, "look_at_snapshot")
    );
    public static final StreamCodec<RegistryFriendlyByteBuf, LookAtSnapshotPacket> STREAM_CODEC = StreamCodec.composite(
        SyncCodecs.capped(LookLines.STREAM_CODEC, LookLines.MAX_RESIDENTS), LookAtSnapshotPacket::residents,
        ByteBufCodecs.optional(BlockPos.STREAM_CODEC), LookAtSnapshotPacket::cell,
        SyncCodecs.lines(4), LookAtSnapshotPacket::building,
        SyncCodecs.capped(Sample.CODEC, MAX_SAMPLES), LookAtSnapshotPacket::field,
        ByteBufCodecs.VAR_INT, LookAtSnapshotPacket::fieldIndex,
        ByteBufCodecs.VAR_INT, LookAtSnapshotPacket::step,
        LookAtSnapshotPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
