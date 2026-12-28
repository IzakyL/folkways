package io.github.izakyl.folkways.core.card.net;

import io.github.izakyl.folkways.core.card.api.notice.Notice;
import io.github.izakyl.folkways.core.card.client.ClientGroups;
import io.github.izakyl.folkways.core.facility.api.Operations;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import io.github.izakyl.folkways.core.front.engine.operation.SettingsDraft;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;

public final class CardPackets {
    private static final Map<ServerPlayer, Long> PRESSES = new WeakHashMap<>();
    private static final Map<ServerPlayer, Long> GROUP_PRESSES = new WeakHashMap<>();

    private CardPackets() {
    }

    static GroupReply press(ServerPlayer player, GroupPress packet) {
        var colony = CurrentColony.of(player).filter(held -> held.id().equals(packet.colony())).orElse(null);
        if (colony == null) {
            return new GroupReply(packet.request(), packet.scope(), false, new ListTag(), new CompoundTag());
        }
        Optional<SettingsDraft> draft = packet.draft() ? Optional.of(SettingsDraft.of(player, colony)) : Optional.empty();
        boolean ok = false;
        if (packet.request() > GROUP_PRESSES.getOrDefault(player, -1L)) {
            GROUP_PRESSES.put(player, packet.request());
            ok = packet.apply(colony, player.server, draft);
        }
        Colony shown = packet.draft() ? SettingsDraft.view(player, colony) : colony;
        // What is asked for is told first, as saving empties the draft the groups are read from.
        CompoundTag detail = ok ? packet.detail(shown, player.server, draft) : new CompoundTag();
        return new GroupReply(packet.request(), packet.scope(), ok, GroupReply.groups(shown, packet.scope()), detail);
    }

    static CardReply press(ServerPlayer player, CardPress packet) {
        long last = PRESSES.getOrDefault(player, -1L);
        if (packet.request() <= last) {
            return new CardReply(packet.request(), packet.facility(), Optional.of(new Notice("stale", List.of())));
        }
        PRESSES.put(player, packet.request());
        var colony = CurrentColony.of(player).filter(held -> held.id().equals(packet.colony())).orElse(null);
        if (colony == null) {
            return new CardReply(packet.request(), packet.facility(), Optional.of(new Notice("missing", List.of())));
        }
        var operating = Operations.find(colony, packet.facility()).orElse(null);
        if (operating == null) {
            return new CardReply(packet.request(), packet.facility(), Optional.of(new Notice("missing", List.of())));
        }
        return new CardReply(packet.request(), packet.facility(), CardOrders.apply(player, operating, packet.press()));
    }
}
