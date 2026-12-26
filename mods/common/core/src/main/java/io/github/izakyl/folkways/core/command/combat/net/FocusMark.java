package io.github.izakyl.folkways.core.command.combat.net;

import io.github.izakyl.folkways.core.base.Packets;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.net.PacketCodec;
import io.github.izakyl.folkways.core.base.net.PlayPayload;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.combat.api.Combatant;
import io.github.izakyl.folkways.core.combat.api.FireControl;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/** Confirmation of an accepted hostile attack, for its commander's RTS overlay. */
record FocusMark(UUID colony, UUID target) implements PlayPayload {
    static final Type<FocusMark> TYPE =
        new Type<>(PlatformIds.of("folkways_core", "focus_mark"));
    static final PacketCodec<FriendlyByteBuf, FocusMark> STREAM_CODEC = PacketCodec.of(
        (buffer, mark) -> {
            buffer.writeUUID(mark.colony());
            buffer.writeUUID(mark.target());
        },
        buffer -> new FocusMark(buffer.readUUID(), buffer.readUUID()));

    static void attack(ServerPlayer player, Colony colony, Entity target, LivingEntity observer) {
        if (target instanceof Mob mob && Combatant.get().hostile(mob, observer)) {
            long now = player.serverLevel().getServer().overworld().getGameTime();
            FireControl.of(colony).mark(FireControl.contact(mob, now), now + FireControl.FOCUS_TICKS);
            if (player.serverLevel().getServer().getPlayerList().getPlayer(player.getUUID()) == player) {
                Packets.sendToPlayer(player, new FocusMark(colony.id(), mob.getUUID()));
            }
        }
    }

    @Override
    public Type<FocusMark> type() {
        return TYPE;
    }
}
