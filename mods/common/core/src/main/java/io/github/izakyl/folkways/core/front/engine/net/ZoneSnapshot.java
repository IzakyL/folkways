package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.front.api.ZoneRing;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyZone;
import io.github.izakyl.folkways.core.front.engine.colony.Zone;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public record ZoneSnapshot(
    UUID id,
    ResourceLocation delegation,
    BlockPos min,
    BlockPos max,
    List<ZoneRing> rings
) {
    private static final PacketCodec<FriendlyByteBuf, ZoneRing> RING = PacketCodec.composite(
        PacketFields.BLOCK_POS, ZoneRing::centre,
        PacketFields.DOUBLE, ZoneRing::radius,
        ZoneRing::new);

    static final PacketCodec<FriendlyByteBuf, ZoneSnapshot> STREAM_CODEC = PacketCodec.composite(
        PacketFields.UUID_CODEC, ZoneSnapshot::id,
        PacketFields.RESOURCE_LOCATION, ZoneSnapshot::delegation,
        PacketFields.BLOCK_POS, ZoneSnapshot::min,
        PacketFields.BLOCK_POS, ZoneSnapshot::max,
        SyncCodecs.capped(RING, 64), ZoneSnapshot::rings,
        ZoneSnapshot::new);

    public static ZoneSnapshot of(ColonyZone zone, List<ZoneRing> rings) {
        Zone box = Zone.over(zone);
        return new ZoneSnapshot(zone.id(), zone.delegation(), box.min(), box.max(), List.copyOf(rings));
    }
}
