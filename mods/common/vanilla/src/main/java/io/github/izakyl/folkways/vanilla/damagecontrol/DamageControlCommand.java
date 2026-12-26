package io.github.izakyl.folkways.vanilla.damagecontrol;

import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.engine.authority.ColonyAuthority;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

/** Asks for what damage control has marked in the colony's protected areas, while the book is bound to it. */
public record DamageControlCommand(UUID colony) implements PlayPayload {
    /** The area of a mark that stands in none: a worker away fetching what a repair or a refill needs. */
    public static final UUID NONE = new UUID(0, 0);
    public static final Type<DamageControlCommand> TYPE = new Type<>(
        PlatformIds.of("folkways_vanilla", "damage_control_command"));
    public static final PacketCodec<FriendlyByteBuf, DamageControlCommand> CODEC = PacketCodec.of(
        (buffer, packet) -> buffer.writeUUID(packet.colony()), buffer -> new DamageControlCommand(buffer.readUUID()));

    void answer(ServerPlayer player) {
        ColonyAuthority.forColony(player, colony).ifPresent(authority -> {
            Colony selected = authority.colony();
            selected.service(DamageControlContent.ID, DamageControlPresence.class).ifPresent(presence ->
                Packets.sendToPlayer(player, presence.state(selected.view(player.serverLevel()))));
        });
    }

    @Override
    public Type<? extends PlayPayload> type() {
        return TYPE;
    }
}
