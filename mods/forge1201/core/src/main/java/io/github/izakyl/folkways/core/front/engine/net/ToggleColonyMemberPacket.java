package io.github.izakyl.folkways.core.front.engine.net;

import io.github.izakyl.folkways.core.FolkwaysCoreMod;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import io.github.izakyl.folkways.core.forge.net.StreamCodec;
import io.github.izakyl.folkways.core.forge.net.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ToggleColonyMemberPacket(UUID colonyId, BlockPos pos) implements CustomPacketPayload {
    public static final Type<ToggleColonyMemberPacket> TYPE = new Type<>(
        new ResourceLocation(FolkwaysCoreMod.MOD_ID, "toggle_colony_member")
    );
    public static final StreamCodec<FriendlyByteBuf, ToggleColonyMemberPacket> STREAM_CODEC = StreamCodec.composite(
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.UUID_CODEC, ToggleColonyMemberPacket::colonyId,
        io.github.izakyl.folkways.core.forge.net.ByteBufCodecs.BLOCK_POS, ToggleColonyMemberPacket::pos,
        ToggleColonyMemberPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
