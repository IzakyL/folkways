package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

public record LookAtSnapshotPacket(List<LookLines> residents, Optional<BlockPos> cell, List<Line> building, List<Sample> field, int fieldIndex, int step) implements PlayPayload {
    public record Sample(BlockPos at, float value) {
        static final PacketCodec<FriendlyByteBuf, Sample> CODEC = PacketCodec.composite(
            PacketFields.BLOCK_POS, Sample::at, PacketFields.FLOAT, Sample::value, Sample::new);
    }

    /** A field's samples at most: a square of 25 by 25, its step growing with the ground it covers. */
    public static final int MAX_SAMPLES = 625;

    public static final Type<LookAtSnapshotPacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "look_at_snapshot")
    );
    public static final PacketCodec<FriendlyByteBuf, LookAtSnapshotPacket> STREAM_CODEC = PacketCodec.composite(
        SyncCodecs.capped(LookLines.STREAM_CODEC, LookLines.MAX_RESIDENTS), LookAtSnapshotPacket::residents,
        PacketFields.optional(PacketFields.BLOCK_POS), LookAtSnapshotPacket::cell,
        SyncCodecs.lines(4), LookAtSnapshotPacket::building,
        SyncCodecs.capped(Sample.CODEC, MAX_SAMPLES), LookAtSnapshotPacket::field,
        PacketFields.VAR_INT, LookAtSnapshotPacket::fieldIndex,
        PacketFields.VAR_INT, LookAtSnapshotPacket::step,
        LookAtSnapshotPacket::new);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}
