package io.github.izakyl.folkways.core.card.net;

import io.github.izakyl.folkways.core.card.api.notice.Notice;
import io.github.izakyl.folkways.core.facility.api.Operations;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import io.github.izakyl.folkways.core.facility.api.Operators;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

public final class CardPackets {
    private static final Map<ServerPlayer, Long> PRESSES = new WeakHashMap<>();

    private CardPackets() {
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
        if (packet.press() instanceof CardOrders.Press.Set set
                && (set.name().equals("operators") || set.name().equals("resident_facilities"))) {
            boolean changed = false;
            if (set.name().equals("operators")
                    && set.value() instanceof io.github.izakyl.folkways.core.facility.api.control.Value.Data data) {
                try {
                    var selected = data.tag().getAllKeys().stream().map(UUID::fromString)
                        .collect(java.util.stream.Collectors.toSet());
                    changed = operating.operatorAssignment() && Operators.setFacility(colony, packet.facility(), selected);
                } catch (IllegalArgumentException ignored) {
                }
            } else if (set.value() instanceof io.github.izakyl.folkways.core.facility.api.control.Value.Text text) {
                String[] parts = text.value().split("/", -1);
                if (parts.length == 2 && (parts[1].equals("true") || parts[1].equals("false"))) {
                    try {
                        UUID resident = UUID.fromString(parts[0]);
                        changed = Operators.toggle(colony,
                            packet.facility(), resident, set.name().equals("operators"), Boolean.parseBoolean(parts[1]));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            return new CardReply(packet.request(), packet.facility(), changed ? Optional.empty()
                : Optional.of(new Notice("missing", List.of())));
        }
        return new CardReply(packet.request(), packet.facility(), CardOrders.apply(player, operating, packet.press()));
    }
}
