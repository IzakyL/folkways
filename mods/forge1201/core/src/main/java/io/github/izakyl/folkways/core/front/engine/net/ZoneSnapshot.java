package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.front.api.ZoneRing;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyZone;
import io.github.izakyl.folkways.core.front.engine.colony.Zone;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import io.github.izakyl.folkways.core.forge.net.ByteBufCodecs;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import net.minecraft.resources.ResourceLocation;

public record ZoneSnapshot(
    UUID id,
    ResourceLocation delegation,
    BlockPos min,
    BlockPos max,
    List<ZoneRing> rings
) {
    private static final StreamCodec<net.minecraft.network.FriendlyByteBuf, ZoneRing> RING = StreamCodec.composite(
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.BLOCK_POS, ZoneRing::centre,
        ByteBufCodecs.DOUBLE, ZoneRing::radius,
        ZoneRing::new);

    static final StreamCodec<net.minecraft.network.FriendlyByteBuf, ZoneSnapshot> STREAM_CODEC = StreamCodec.composite(
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC, ZoneSnapshot::id,
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.RESOURCE_LOCATION, ZoneSnapshot::delegation,
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.BLOCK_POS, ZoneSnapshot::min,
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.BLOCK_POS, ZoneSnapshot::max,
        SyncCodecs.capped(RING, 64), ZoneSnapshot::rings,
        ZoneSnapshot::new);

    public static ZoneSnapshot of(ColonyZone zone, List<ZoneRing> rings) {
        Zone box = Zone.over(zone);
        return new ZoneSnapshot(zone.id(), zone.delegation(), box.min(), box.max(), List.copyOf(rings));
    }
}
