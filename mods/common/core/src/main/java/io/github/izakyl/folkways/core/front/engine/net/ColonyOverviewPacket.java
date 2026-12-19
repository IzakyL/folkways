package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.NativeFields;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import io.github.izakyl.folkways.core.front.api.Ghost;
import io.github.izakyl.folkways.core.front.api.Placard;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

public record ColonyOverviewPacket(
    List<BlockPos> members,
    List<ZoneSnapshot> zones,
    List<Ghost> ghosts,
    List<CompoundTag> paths,
    List<Placards.Note> notes,
    List<Placard> placards,
    List<CompoundTag> recipes
) implements PlayPayload {
    public ColonyOverviewPacket(List<BlockPos> members, List<ZoneSnapshot> zones, List<Ghost> ghosts,
            List<CompoundTag> paths, List<Placards.Note> notes, List<Placard> placards) {
        this(members, zones, ghosts, paths, notes, placards, List.of());
    }

    private static final int MAX_POSITIONS = 4096;
    private static final int MAX_ZONES = 512;
    static final int MAX_GHOSTS = Ghost.MAX_PREVIEW_GHOSTS;
    public static final Type<ColonyOverviewPacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "colony_overview")
    );
    private static final PacketCodec<FriendlyByteBuf, ColonyOverviewPacket> BASE = PacketCodec.composite(
        SyncCodecs.capped(PacketFields.BLOCK_POS, MAX_POSITIONS), ColonyOverviewPacket::members,
        SyncCodecs.capped(ZoneSnapshot.STREAM_CODEC, MAX_ZONES), ColonyOverviewPacket::zones,
        SyncCodecs.capped(Ghost.STREAM_CODEC, MAX_GHOSTS), ColonyOverviewPacket::ghosts,
        SyncCodecs.capped(NativeFields.COMPOUND_TAG, MAX_ZONES), ColonyOverviewPacket::paths,
        SyncCodecs.capped(Placards.NOTE, MAX_ZONES), ColonyOverviewPacket::notes,
        SyncCodecs.capped(Placards.PLACARD, Placards.MAX_PLACARDS), ColonyOverviewPacket::placards,
        ColonyOverviewPacket::new);

    public static final PacketCodec<FriendlyByteBuf, ColonyOverviewPacket> STREAM_CODEC = PacketCodec.composite(
        BASE, packet -> packet,
        SyncCodecs.capped(NativeFields.COMPOUND_TAG, MAX_ZONES), ColonyOverviewPacket::recipes,
        (base, recipes) -> new ColonyOverviewPacket(base.members(), base.zones(), base.ghosts(), base.paths(),
            base.notes(), base.placards(), recipes));

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}
