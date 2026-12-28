package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;

public record LookLines(int entityId, List<Line> lines) {
    /** A card over a head: name, health, the extensions' few lines, then what the resident is doing. */
    public static final int MAX_LINES = 16;
    public static final int MAX_RESIDENTS = 16;
    static final PacketCodec<FriendlyByteBuf, LookLines> STREAM_CODEC = PacketCodec.composite(
        PacketFields.VAR_INT, LookLines::entityId,
        SyncCodecs.lines(MAX_LINES), LookLines::lines,
        LookLines::new);
}
