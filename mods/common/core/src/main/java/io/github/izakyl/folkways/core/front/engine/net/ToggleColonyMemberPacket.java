package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PacketFields;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

public record ToggleColonyMemberPacket(UUID colonyId, BlockPos pos) implements PlayPayload {
    public static final Type<ToggleColonyMemberPacket> TYPE = new Type<>(
        PlatformIds.of(FolkwaysCoreMod.MOD_ID, "toggle_colony_member")
    );
    public static final PacketCodec<FriendlyByteBuf, ToggleColonyMemberPacket> STREAM_CODEC = PacketCodec.composite(
        PacketFields.UUID_CODEC, ToggleColonyMemberPacket::colonyId,
        PacketFields.BLOCK_POS, ToggleColonyMemberPacket::pos,
        ToggleColonyMemberPacket::new);

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}
